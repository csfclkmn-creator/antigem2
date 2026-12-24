package ai.antigem.data.power

import ai.antigem.domain.power.PowerOptions
import ai.antigem.domain.power.WorkPowerPolicy
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process state, shared by the main and floating windows. All mutations run on the main thread. */
internal object WorkPower {
    private lateinit var app: Context
    private val policy = WorkPowerPolicy()
    private val manual = CpuLock("AntiGem:manual")
    private val automatic = CpuLock("AntiGem:work")
    private val wifi = WifiPerformanceLock("AntiGem:work-wifi")
    private val handler = Handler(Looper.getMainLooper())
    private val expire = Runnable { refresh() }
    private val windows = mutableSetOf<Any>()
    private var work = emptySet<String>()
    private var service = false
    private val _options = MutableStateFlow(PowerOptions())
    val options = _options.asStateFlow()
    private val _display = MutableStateFlow(false)
    val display = _display.asStateFlow()
    data class Status(val manual: Boolean = false, val automatic: Boolean = false)
    private var lastPlan: WorkPowerPolicy.Plan? = null
    private val _status = MutableStateFlow(Status())
    val status = _status.asStateFlow()
    val manualHeld get() = manual.held

    private val prefs get() = app.getSharedPreferences("work_power", Context.MODE_PRIVATE)

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        val defaults = PowerOptions()
        with(prefs) {
            _options.value = PowerOptions(
                getBoolean("auto", defaults.automatic),
                getInt("auto_minutes", defaults.automaticMinutes).coerceIn(1, PowerOptions.MAX_MINUTES),
                getInt("manual_minutes", defaults.manualMinutes).coerceIn(1, PowerOptions.MAX_MINUTES),
                getBoolean("display", defaults.keepDisplay),
                getBoolean("wifi", defaults.wifi)
            )
        }
        // Screen off can precede ON_STOP, and a visible split-screen window can remain started.
        ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }, IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) },
            ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    fun save(value: PowerOptions) {
        require(value.automaticMinutes in 1..PowerOptions.MAX_MINUTES && value.manualMinutes in 1..PowerOptions.MAX_MINUTES)
        prefs.edit().putBoolean("auto", value.automatic).putInt("auto_minutes", value.automaticMinutes)
            .putInt("manual_minutes", value.manualMinutes).putBoolean("display", value.keepDisplay)
            .putBoolean("wifi", value.wifi).apply()
        _options.value = value
        refresh()
    }

    fun window(token: Any, started: Boolean) {
        if (started) windows.add(token) else windows.remove(token)
        refresh()
    }

    fun running(ids: Set<String>) {
        if (ids == work) return
        work = ids
        refresh()
    }

    fun serviceStarted(started: Boolean) {
        service = started
        if (!started) policy.stopManual()
        refresh()
    }

    fun setManual(enable: Boolean) {
        if (!enable) policy.stopManual()
        else if (!manual.held) policy.startManual(SystemClock.elapsedRealtime())
        refresh()
    }

    private fun refresh() {
        handler.removeCallbacks(expire)
        val visible = windows.isNotEmpty() && (app.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        val plan = policy.update(SystemClock.elapsedRealtime(), work, visible, options.value)
        _display.value = plan.display
        automatic.until(app, plan.automaticUntil.takeIf { service })
        manual.until(app, plan.manualUntil.takeIf { service })
        if (!manual.held) policy.stopManual()
        val locks = Status(manual.held, automatic.held)
        val backgroundWifi = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && (locks.automatic || locks.manual)
        val foregroundWifi = visible && (locks.manual || options.value.automatic && work.isNotEmpty())
        wifi.set(app, service && plan.wifi && (foregroundWifi || backgroundWifi))
        // Correlate with bridge timestamps after a suspension. Never log chat IDs, titles or audio.
        if (plan != lastPlan || locks != _status.value) {
            Log.i("WorkPower", "elapsedMs=${SystemClock.elapsedRealtime()} visible=$visible service=$service " +
                "jobs=${work.size} autoHeld=${locks.automatic} manualHeld=${locks.manual} " +
                "wifiRequested=${wifi.held} display=${plan.display} nextChangeMs=${plan.nextChange}")
            lastPlan = plan
        }
        _status.value = locks
        plan.nextChange?.let { handler.postDelayed(expire, (it - SystemClock.elapsedRealtime()).coerceAtLeast(1)) }
    }
}
