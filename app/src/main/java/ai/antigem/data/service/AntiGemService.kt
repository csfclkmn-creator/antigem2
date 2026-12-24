package ai.antigem.data.service

import ai.antigem.data.power.WorkPower
import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalTerminalManager
import ai.antigem.ui.bubble.FloatingChatActivity
import ai.antigem.ui.components.PermissionUtils
import ai.antigem.ui.components.pet.PetFloating
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import ai.antigem.i18n.L

open class AntiGemService : Service(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private var currentSessionCount: Int = 0
    /** Run panel / IDE commands still running (they keep this service, and so the app, alive). */
    private var currentRunCount: Int = 0
    /** "Working: <chat>" while an agent chat works (changes only when chats start or stop working). */
    private var workingLine: String? = null
    /** "Teams: 2 working · 1 needs you" while Teams members work or something waits on the user (docs/teams/02-runtime.md). */
    private var teamsLine: String? = null

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    companion object {
        private const val TAG = "AntiGemService"
        private const val CHANNEL_ID = "antigem_termux_service_channel"
        private const val NOTIFICATION_ID = 1337
        private const val ACTION_RESTORE_AFTER_BOOT = "ai.antigem.service_restore_after_boot"
        private val foreground = MutableStateFlow<AntiGemService?>(null)

        const val ACTION_WAKE_LOCK = "ai.antigem.service_wake_lock"
        const val ACTION_WAKE_UNLOCK = "ai.antigem.service_wake_unlock"
        const val ACTION_STOP_SERVICE = "ai.antigem.service_stop"

        /** A visible chat needs the bridge even when the foreground service already recovered for the pet. */
        internal fun startForChatScreen(context: Context) {
            if (!PermissionUtils.hasNotificationPermission(context)) return
            start(context, fromForeground = true)
            LocalServerManager.autoStartOnAppLaunch(context.applicationContext)
        }

        /**
         * [fromForeground]: called while an AntiGem screen is up. Then a plain startService() is used: onCreate still
         * makes it a foreground service, but without startForegroundService()'s deadline (5 s on Android 8.x), which a
         * slow phone misses while the first screen is still being built (the service's onCreate waits behind it on
         * the main thread) and Android ends the app.
         */
        fun start(context: Context, fromForeground: Boolean = false) {
            val intent = Intent(context, ai.antigem.app.TermuxService::class.java)
            if (!fromForeground) {
                startInBackground(context, intent)
                return
            }
            BackgroundRecovery.onUserOpened(context)
            try {
                try {
                    context.startService(intent)
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "startService refused, using startForegroundService: ${e.message}")
                    startInBackground(context, intent)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not start the foreground service from an AntiGem screen", e)
            }
        }

        private fun startInBackground(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        internal fun restoreAfterBoot(context: Context) {
            if (foreground.value != null || BackgroundRecovery.hasExited(context) ||
                !BackgroundRecovery.wasServiceStarted(context) || !PermissionUtils.hasNotificationPermission(context)
            ) return
            val intent = Intent(context, ai.antigem.app.TermuxService::class.java).setAction(ACTION_RESTORE_AFTER_BOOT)
            try {
                startInBackground(context, intent)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not restore the foreground service after boot", e)
            }
        }

        /** Leaves the main thread free for onCreate before a home script opens its terminal. */
        suspend fun startForHomeScript(context: Context) {
            if (foreground.value != null) return
            try {
                start(context)
            } catch (e: RuntimeException) {
                // A refused request has no foreground deadline. Keep the existing best-effort script launch.
                Log.w(TAG, "Could not start the terminal service for a home script", e)
                return
            }
            withTimeout(15_000L) { foreground.first { it != null } }
        }

        fun stop(context: Context) {
            BackgroundRecovery.onUserExit(context)
            val intent = Intent(context, ai.antigem.app.TermuxService::class.java).setAction(ACTION_STOP_SERVICE)
            context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!runStartForeground()) {
            stopSelf()
            return
        }
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)

        // A restart after a Recents swipe can deliver onTaskRemoved without onStartCommand.
        serviceScope.launch { PetFloating.attach(this@AntiGemService) }
        WorkPower.serviceStarted(true)
        serviceScope.launch { WorkPower.status.collect { updateNotification() } }
        observeTerminalSessions()
        observeWorkingChats()
        observeTeams()
        ai.antigem.data.remote.AndroidLocalBridgeServer.instance.start(this)
    }

    /** Teams' line: only its text changes this notification (no sound, no new notification), and only when it differs. */
    private fun observeTeams() {
        serviceScope.launch {
            ai.antigem.data.teams.TeamCore.version
                .map { runCatching { ai.antigem.data.teams.TeamCore.statusLine() }.getOrNull() }
                .distinctUntilChanged()
                .collect { line ->
                    if (line == teamsLine) return@collect
                    teamsLine = line
                    updateNotification()
                }
        }
    }

    private fun observeWorkingChats() {
        serviceScope.launch {
            ai.antigem.data.attention.AgentNotifier.workingLine.collect { line ->
                if (line == workingLine) return@collect
                workingLine = line
                updateNotification()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val exited = BackgroundRecovery.hasExited(this)
        if (foreground.value !== this || (exited && (intent == null || action == ACTION_RESTORE_AFTER_BOOT))) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        when {
            action == ACTION_STOP_SERVICE || action?.endsWith(".service_stop") == true -> {
                Log.d(TAG, "ACTION_STOP_SERVICE intent received")
                actionStopService()
                return START_NOT_STICKY
            }
            action == ACTION_WAKE_LOCK || action?.endsWith(".service_wake_lock") == true -> {
                Log.d(TAG, "ACTION_WAKE_LOCK intent received")
                actionAcquireWakeLock()
            }
            action == ACTION_WAKE_UNLOCK || action?.endsWith(".service_wake_unlock") == true -> {
                Log.d(TAG, "ACTION_WAKE_UNLOCK intent received")
                actionReleaseWakeLock()
            }
            else -> if (!runStartForeground()) {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }

        if (exited) return START_NOT_STICKY
        BackgroundRecovery.rememberServiceStarted(this)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        if (foreground.compareAndSet(this, null)) WorkPower.serviceStarted(false)

        if (lifecycleRegistry.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        store.clear()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    private fun observeTerminalSessions() {
        serviceScope.launch {
            kotlinx.coroutines.flow.combine(
                LocalTerminalManager.sessions,
                ai.antigem.data.run.RunManager.runs
            ) { sessions, runs ->
                sessions.size to runs.count { it.status == ai.antigem.data.run.RunStatus.RUNNING }
            }.collect { (sessions, running) ->
                currentSessionCount = sessions
                currentRunCount = running
                updateNotification()
            }
        }
    }

    private fun runStartForeground(): Boolean {
        return try {
            setupNotificationChannel()
            startForeground(NOTIFICATION_ID, buildNotification())
            foreground.value = this
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not enter the foreground", e)
            false
        }
    }

    private fun setupNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = L.service.antiGemService.antigemTerminalExecutionService
            val descriptionText = L.service.antiGemService.terminalSessionsAndBackgroundExecution
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(false)
            }
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification() {
        if (foreground.value !== this) return
        try {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, buildNotification())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not update the foreground notification", e)
        }
    }

    private fun buildNotification(): Notification {
        val wakeLockHeld = WorkPower.manualHeld

        val sessionText = "$currentSessionCount " + (if (currentSessionCount == 1) "session" else "sessions") +
            (if (currentRunCount > 0) " · $currentRunCount running" else "")
        val baseText = if (wakeLockHeld) L.service.antiGemService.sessiontextWakeLockHeld(sessionText) else sessionText
        val automatic = L.settings.power.automaticActive.takeIf { WorkPower.status.value.automatic }
        val notificationText = listOfNotNull(workingLine, teamsLine, automatic, baseText).joinToString(" · ")

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Float Window Action
        val floatIntent = Intent(this, FloatingChatActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
        }
        val floatPendingIntent = PendingIntent.getActivity(
            this, 3, floatIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Exit action
        val exitIntent = Intent(this, ai.antigem.app.TermuxService::class.java).setAction(ACTION_STOP_SERVICE)
        val exitPendingIntent = PendingIntent.getService(
            this, 1, exitIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // WakeLock toggle action
        val wakeAction = if (wakeLockHeld) ACTION_WAKE_UNLOCK else ACTION_WAKE_LOCK
        val toggleWakeLockIntent = Intent(this, ai.antigem.app.TermuxService::class.java).setAction(wakeAction)
        val wakePendingIntent = PendingIntent.getService(
            this, 2, toggleWakeLockIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val wakeActionTitle = if (wakeLockHeld) L.service.antiGemService.releaseWakelock else L.service.antiGemService.acquireWakelock
        val wakeActionIcon = if (wakeLockHeld) android.R.drawable.ic_lock_idle_lock else android.R.drawable.ic_lock_lock

        val priority = if (wakeLockHeld) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("AntiGem")
            .setContentText(notificationText)
            .setSmallIcon(R.drawable.ic_notif_antigem)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(priority)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, L.service.antiGemService.exit, exitPendingIntent)
            .addAction(wakeActionIcon, wakeActionTitle, wakePendingIntent)
            .addAction(android.R.drawable.ic_menu_view, L.service.antiGemService.float, floatPendingIntent)
            .build()
    }

    private fun actionAcquireWakeLock() {
        if (WorkPower.manualHeld) return
        WorkPower.setManual(true)
        val message = if (WorkPower.manualHeld) L.settings.power.activated(WorkPower.options.value.manualMinutes)
            else L.settings.power.failed
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        updateNotification()
    }

    private fun actionReleaseWakeLock() {
        WorkPower.setManual(false)
        Toast.makeText(this, L.service.antiGemService.wakeLockReleased, Toast.LENGTH_SHORT).show()
        updateNotification()
    }

    private fun actionStopService() {
        BackgroundRecovery.onUserExit(this)
        Log.d(TAG, "actionStopService: Force-killing all background processes and stopping service")
        WorkPower.serviceStarted(false)
        try {
            LocalServerManager.forceKillAll()
        } catch (e: Exception) {
            Log.w(TAG, "Error force killing server manager: ${e.message}")
        }
        try {
            LocalTerminalManager.closeAll()
        } catch (e: Exception) {
            Log.w(TAG, "Error closing terminal sessions: ${e.message}")
        }
        // the Ubuntu chroot runs outside the app's processes: Settings → Ubuntu chroot says what happens to it now
        try {
            ai.antigem.data.local.chroot.ChrootManager.onAppExit(this)
        } catch (e: Exception) {
            Log.w(TAG, "Error applying the chroot exit setting: ${e.message}")
        }
        try {
            // An Exit from the notification can happen while an AntiGem activity is on screen.
            getSystemService(ActivityManager::class.java)?.appTasks?.forEach { it.finishAndRemoveTask() }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not finish AntiGem tasks during Exit", e)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
        android.os.Process.killProcess(android.os.Process.myPid())
        kotlin.system.exitProcess(0)
    }
}
