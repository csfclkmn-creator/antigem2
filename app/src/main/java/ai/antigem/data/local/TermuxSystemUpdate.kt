package ai.antigem.data.local

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.x11.X11DesktopManager
import ai.antigem.i18n.L
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** One local upgrade across the startup notice, Settings windows and activity recreation. */
internal object TermuxSystemUpdate {
    const val INTERVAL_MS = 30L * 24 * 60 * 60 * 1000
    const val SKIP_PHRASE = "iknowtherisk"

    data class State(
        val running: Boolean = false,
        val session: LocalPtySession? = null,
        val error: String? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val current = MutableStateFlow(State())
    val state = current.asStateFlow()

    fun supported(prefs: AuthPreferences, installer: LocalInstallerState): Boolean =
        !AuthPreferences.currentRemoteMode && !prefs.isChrootModeSync() &&
            (installer == LocalInstallerState.Idle || installer is LocalInstallerState.Success)

    fun available(context: Context, prefs: AuthPreferences): Boolean =
        supported(prefs, LocalEnvironmentManager.installerState.value) && LocalEnvironmentManager.isTermuxInstalled(context)

    fun start(context: Context, prefs: AuthPreferences) {
        val previous = current.value
        if (previous.running || !current.compareAndSet(previous, State(running = true))) return
        val app = context.applicationContext
        scope.launch {
            var session: LocalPtySession? = null
            try {
                check(available(app, prefs)) { L.settings.terminal.updateUnavailable }
                LocalEnvironmentManager.awaitDefaultPackages()
                check(!TermuxApiInstall.state.value.running && X11DesktopManager.state.value.task == null) {
                    L.settings.terminal.updateBusy
                }
                TermuxPackages.preparePackageManager(app)
                val command = buildString {
                    appendLine("export DEBIAN_FRONTEND=noninteractive")
                    appendLine("set -ex")
                    if (previous.error != null && previous.session != null) {
                        appendLine("dpkg --force-confdef --force-confold --configure -a")
                    }
                    append("pkg upgrade -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold")
                }
                val terminal = withContext(Dispatchers.Main) {
                    check(available(app, prefs)) { L.settings.terminal.updateUnavailable }
                    LocalPtySession(
                        id = "termux-update-${UUID.randomUUID()}",
                        initialTitle = L.settings.terminal.updateLinux,
                        context = app, forceTermux = true, forceShell = "bash", preparedForChroot = false,
                        initialCommand = command, execShellAfterCommand = false, showExitNotice = false
                    )
                }
                session = terminal
                current.value = State(running = true, session = terminal)
                check(terminal.terminalSession.pid > 0 || terminal.isExited.value) { L.onboarding.packages.closed }
                terminal.isExited.first { it }
                val code = terminal.terminalSession.exitStatus
                // Termux can replace the login script and package helpers during an upgrade.
                TermuxPackages.preparePackageManager(app)
                LocalEnvironmentManager.ensureTermuxLoginPaths(app)
                LocalEnvironmentManager.ensureZshDefaults(app)
                LocalEnvironmentManager.ensureTermuxApiDispatcher(app)
                check(code == 0) { L.settings.terminal.updateFailed(code) }
                prefs.resetTermuxReminder()
                current.value = State(session = terminal)
            } catch (e: Exception) {
                current.value = State(session = session, error = e.localizedMessage ?: L.common.failed)
            }
        }
    }
}
