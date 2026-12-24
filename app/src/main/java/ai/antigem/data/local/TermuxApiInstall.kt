package ai.antigem.data.local

import ai.antigem.i18n.L
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The package and its dispatcher are shared by both windows. A recomposition, a
 * rotation or a second Settings visit must never submit another package command. */
internal object TermuxApiInstall {
    data class Output(
        val run: Long = 0, val running: Boolean = false, val stopping: Boolean = false,
        val lines: List<String> = emptyList(), val result: String? = null, val error: Boolean = false
    )
    private const val COMMAND = "pkg install -y termux-api"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private val output = MutableStateFlow(Output())
    val state = output.asStateFlow()

    fun start(context: Context) {
        if (output.value.running) return
        if (TermuxSystemUpdate.state.value.running) {
            output.value = Output(run = output.value.run + 1, result = L.settings.terminal.updateBusy, error = true)
            return
        }
        val app = context.applicationContext
        output.value = Output(output.value.run + 1, running = true, lines = listOf("$ $COMMAND"))
        job = scope.launch {
            var failed = true
            var message = L.common.failed
            try {
                val result = LocalEnvironmentManager.executeCommandLive(app, COMMAND) { line ->
                    fun progress(text: String) = '/' in text && ('%' in text || text.trimStart().startsWith("["))
                    output.update { old ->
                        val lines = if (progress(line) && progress(old.lines.lastOrNull().orEmpty()))
                            old.lines.dropLast(1) else old.lines
                        old.copy(lines = (lines + line).takeLast(600))
                    }
                }
                failed = result.exitCode != 0
                message = if (failed) L.settings.dialog.finishedWithExitCodeExitcode(result.exitCode)
                    else L.settings.dialog.completedSuccessfullyInValueS(result.durationMs / 1000.0)
            } catch (_: CancellationException) {
                message = L.settings.dialog.executionCancelledByUser
            } catch (e: Exception) {
                message = e.localizedMessage ?: L.common.failed
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    LocalEnvironmentManager.ensureTermuxApiDispatcher(app)
                }
                output.update { it.copy(running = false, stopping = false, result = message, error = failed) }
            }
        }
    }

    fun stop() {
        if (!output.value.running || output.value.stopping) return
        output.update { it.copy(stopping = true) }
        job?.cancel()
    }

    fun dismiss() {
        if (!output.value.running) output.value = Output(run = output.value.run)
    }
}
