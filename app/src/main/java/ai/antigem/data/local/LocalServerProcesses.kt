package ai.antigem.data.local

import android.content.SharedPreferences
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.UUID

/**
 * A hub gets its own process group, so closing the bridge's terminal can leave it alive.
 * Mark only the server launch and its descendants. A saved run id also covers a new app
 * process after Android killed the old one. Never infer ownership from a command name.
 */
internal class LocalServerProcesses(private val prefs: SharedPreferences) {
    private companion object {
        const val KEY = "server_run"
        const val MARKER = "ANTIGEM_SERVER_RUN"
    }

    val hasPreviousRun: Boolean get() = prefs.contains(KEY)

    fun command(command: String): String {
        val run = UUID.randomUUID().toString()
        prefs.edit().putString(KEY, run).apply()
        // Replace the login shell. The PTY must exit with the bridge instead of returning to a prompt.
        return "export $MARKER=$run; exec $command"
    }

    private fun belongsToRun(pid: Int, marker: String): Boolean = runCatching {
        val dir = File("/proc/$pid")
        if (pid <= 1 || pid == Process.myPid() || Os.stat(dir.path).st_uid != Process.myUid()) return false
        File(dir, "environ").inputStream().bufferedReader().use { reader ->
            reader.readText().splitToSequence('\u0000').any { it == marker }
        }
    }.getOrDefault(false)

    suspend fun finishPreviousRun() {
        val run = prefs.getString(KEY, null) ?: return
        val marker = "$MARKER=$run"
        val targets = File("/proc").list().orEmpty().mapNotNull { it.toIntOrNull() }
            .filter { belongsToRun(it, marker) }
        fun signalRemaining(signal: Int) {
            for (pid in targets) {
                // Recheck immediately before each signal, including after the grace period (PID reuse).
                if (!belongsToRun(pid, marker)) continue
                try {
                    Os.kill(pid, signal)
                } catch (e: ErrnoException) {
                    // A process exiting between the check and the signal is expected.
                    if (e.errno != OsConstants.ESRCH) Log.w("LocalServerProcesses", "Could not stop PID $pid", e)
                }
            }
        }
        suspend fun awaitExit(ms: Long) = withTimeoutOrNull(ms) {
            while (targets.any { belongsToRun(it, marker) }) delay(100)
        }
        if (targets.isNotEmpty()) {
            signalRemaining(OsConstants.SIGTERM)
            if (awaitExit(1_500) == null) {
                signalRemaining(OsConstants.SIGKILL)
                check(awaitExit(1_000) != null) { ai.antigem.i18n.L.local.serverManager.stillStopping }
            }
        }
        prefs.edit().remove(KEY).apply()
    }
}
