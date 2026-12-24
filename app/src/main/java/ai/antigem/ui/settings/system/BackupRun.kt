package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.daemon.IdeDaemonManager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.NonCancellable

internal class ScriptExecutionInfo(
    val title: String,
    val scriptName: String,
    val args: List<String> = emptyList(),
    /** Temporary files of this run (a picked backup copied to the cache), deleted once the script has finished. */
    val deleteAfter: List<String> = emptyList()
)

@Composable
internal fun ScriptExecutionDialog(info: ScriptExecutionInfo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val logs = remember(info) { mutableStateListOf<String>() }
    var exitCode by remember(info) { mutableStateOf<Int?>(null) }
    var durationMs by remember(info) { mutableLongStateOf(0L) }
    val isRunning = exitCode == null
    val run = remember(info) { android.os.SystemClock.elapsedRealtime() }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var stopping by remember { mutableStateOf(false) }
    ai.antigem.ui.components.KeepScreenOn(isRunning)

    LaunchedEffect(info) {
        job = coroutineContext[kotlinx.coroutines.Job]
        val secret = when (info.scriptName) {
            "restore_chats", "backup_chats" -> info.args.indexOf("--password").takeIf { it >= 0 }?.let { info.args.getOrNull(it + 1) }
            else -> null
        }
        fun append(line: String) {
            val safe = if (secret.isNullOrEmpty()) line else line.replace(secret, "••••")
            if (logs.size >= 600) logs.removeAt(0)
            logs.add(safe.takeLast(4096))
        }
        try {
            val result = LocalEnvironmentManager.executeScriptLive(context, info.scriptName, info.args, ::append)
            durationMs = result.durationMs
            exitCode = result.exitCode
            if (result.exitCode == 0 && info.scriptName == "restore_projects") runCatching { IdeDaemonManager.loadProjects() }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            append(L.settings.dialog.executionCancelledByUser)
            exitCode = 130
            throw cancel
        } catch (failure: Exception) {
            append(failure.message ?: L.common.failed)
            exitCode = 1
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { info.deleteAfter.forEach { File(it).delete() } }
        }
    }
    Dialog(onDismissRequest = { if (!isRunning) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !isRunning, dismissOnClickOutside = !isRunning)) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                SettingsStatus(when {
                    isRunning -> SettingsState.Busy
                    exitCode == 0 -> SettingsState.Ready
                    else -> SettingsState.Failed
                }, info.title, when {
                    stopping -> L.settings.dialog.executionCancelledByUser
                    isRunning -> L.settings.dialog.executingInRootfsEnvironment
                    exitCode == 0 -> L.settings.dialog.completedInValueSExit0(durationMs / 1000.0)
                    else -> L.settings.dialog.finishedWithErrorExitExitcode(exitCode) + " " + L.settings.systemPages.backupFailed
                })
                InstallationLog(logs.toList(), run, isRunning)
                if (isRunning) TextButton(enabled = !stopping && job != null, onClick = {
                    stopping = true
                    job?.cancel()
                }) { Text(L.settings.dialog.stopExecution) }
                else TextButton(onClick = onDismiss) { Text(L.common.done) }
            }
        }
    }
}
