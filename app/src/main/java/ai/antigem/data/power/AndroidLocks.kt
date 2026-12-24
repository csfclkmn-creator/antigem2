package ai.antigem.data.power

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log

/** One owner per instance. A setup, a call and a manual request can finish in any order. */
internal class CpuLock(private val tag: String) {
    private var lock: PowerManager.WakeLock? = null
    private var deadline: Long? = null
    val remainingMs get() = ((deadline ?: 0L) - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    val held: Boolean get() = lock?.isHeld == true && remainingMs > 0

    @Synchronized
    fun acquire(context: Context, durationMs: Long) {
        if (!held) until(context, SystemClock.elapsedRealtime() + durationMs)
    }

    @Synchronized
    fun until(context: Context, end: Long?) {
        if (end == null || end <= SystemClock.elapsedRealtime()) return release()
        if (end == deadline && held) return
        release()
        runCatching {
            val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
            lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag).apply {
                setReferenceCounted(false)
                acquire((end - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
            }
            deadline = end
        }.onFailure { Log.w(tag, "Could not hold CPU wake lock", it) }
    }

    @Synchronized
    fun release() {
        runCatching { lock?.takeIf { it.isHeld }?.release() }
            .onFailure { Log.w(tag, "Could not release CPU wake lock", it) }
        lock = null
        deadline = null
    }
}

/** Android 10+ low latency is effective only on connected, foreground, screen-on Wi-Fi. */
internal class WifiPerformanceLock(private val tag: String) {
    private var lock: WifiManager.WifiLock? = null
    val held: Boolean get() = lock?.isHeld == true

    @Suppress("DEPRECATION")
    fun set(context: Context, enabled: Boolean) {
        if (!enabled) {
            runCatching { lock?.takeIf { it.isHeld }?.release() }
                .onFailure { Log.w(tag, "Could not release Wi-Fi lock", it) }
            lock = null
        } else if (lock?.isHeld != true) {
            runCatching {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
                lock = wm.createWifiLock(mode, tag).apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }.onFailure { Log.w(tag, "Could not hold Wi-Fi lock", it) }
        }
    }
}
