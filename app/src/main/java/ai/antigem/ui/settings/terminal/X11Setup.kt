package ai.antigem.ui.settings.terminal

import ai.antigem.data.x11.X11DesktopManager as X11
import ai.antigem.data.x11.X11DesktopManager.Task
import ai.antigem.i18n.L
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ai.antigem.data.clipboard.SafeClipboard
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily

@Composable
internal fun DisplayApp(state: X11.State) {
    val app = state.app
    val context = LocalContext.current
    val idle = state.task == null
    searchDependency(state.ready, "settings.x11Desktop.termuxX11App", L.settings.x11Desktop.termuxX11App) {
        when (it) {
            "settings.x11Desktop.downloadInstall" -> app != null
            "common.update" -> !state.appOk
            "settings.x11Desktop.uninstallTermuxX11" -> app == null || state.appOk
            "settings.terminal.command", "common.reinstall" -> state.chroot
            else -> false
        }
    }
    searchDependency(state.ready && (!state.desktopOk || state.running), "settings.x11Desktop.desktop", L.settings.x11Desktop.desktop) {
        it == "settings.terminal.repair"
    }
    ConnectionCard {
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.termuxX11App, keywords = "x server display install download") {
            Text(L.settings.x11Desktop.termuxX11App, style = MaterialTheme.typography.titleMedium)
        }
        when {
            !state.ready -> Hint(L.settings.x11Desktop.antigemsOwnBuildOfTermuxX11)
            app == null -> {
                Text(L.common.notInstalled)
                Hint(L.settings.x11Desktop.antigemsOwnBuildOfTermuxX11)
                SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.downloadInstall) {
                    Button(X11::installApp, enabled = idle) { Text(L.settings.x11Desktop.downloadInstall) }
                }
            }
            state.appOk -> {
                Text(L.settings.shell.versionStatus(app.versionName.orEmpty(), L.common.installed))
                Hint(L.settings.x11Desktop.antigemsBuildRunsInsideAntigem)
                SearchableSetting(SettingsSection.X11_DESKTOP, L.common.update, keywords = "termux x11 apk") {
                    OutlinedButton(X11::installApp, enabled = idle) { Text(L.common.update) }
                }
            }
            else -> {
                Text(L.settings.shell.versionStatus(app.versionName.orEmpty(), L.settings.x11Desktop.wrongBuild),
                    color = MaterialTheme.colorScheme.error)
                Text(if (app.antigemBuild) L.settings.x11Desktop.thisTermuxX11DoesntShareAntigems
                    else L.settings.x11Desktop.theOfficialTermuxX11IsInstalled)
                SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.uninstallTermuxX11) {
                    OutlinedButton({ X11.uninstallApp(context) }, enabled = idle) { Text(L.settings.x11Desktop.uninstallTermuxX11) }
                }
            }
        }
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.openTheDownloadPage) {
            DownloadLink(L.settings.x11Desktop.openTheDownloadPage, X11.FORK_RELEASES_PAGE)
        }
        TaskOutput(state, Task.APP)
    }
}

@Composable
internal fun DisplayCommand(state: X11.State) {
    searchDependency(state.ready && !state.companionOk, "settings.terminal.command", L.settings.terminal.command) { it == "common.reinstall" }
    ConnectionCard {
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.terminal.command, keywords = "companion deb repair install") {
            Text(L.settings.terminal.command, style = MaterialTheme.typography.titleMedium)
        }
        if (state.ready) Text(when {
            state.companionOk -> L.common.installed
            state.companion != null -> L.settings.x11Desktop.wrongPackage
            else -> L.common.notInstalled
        })
        Hint(L.settings.x11Desktop.theTerminalPartTheTermuxX11(state.neededCompanion, if (state.app == null)
            L.settings.x11Desktop.theTermuxX11Above else L.settings.x11Desktop.theInstalledTermuxX11))
        if (state.companion != null && !state.companionOk) {
            Text(L.settings.x11Desktop.companionIsInstalledButThisTermux(state.companion, state.neededCompanion),
                color = MaterialTheme.colorScheme.error)
        }
        if (state.companionOk) SearchableSetting(SettingsSection.X11_DESKTOP, L.common.reinstall, keywords = "companion command") {
            OutlinedButton(X11::installCompanion, enabled = state.ready && state.task == null) { Text(L.common.reinstall) }
        } else Button(X11::installCompanion, enabled = state.ready && state.task == null) {
            Text(L.settings.x11Desktop.installNeededcompanion(state.neededCompanion))
        }
        TaskOutput(state, Task.COMPANION)
    }
}

@Composable
internal fun ManualSetup(state: X11.State) {
    val desktop = state.desktop
    var expanded by rememberSaveable { mutableStateOf(false) }
    ConnectionCard {
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.setUpManually,
            hint = L.settings.x11Desktop.preferTheTerminalTheseAreThe, keywords = "commands terminal steps") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.settings.x11Desktop.setUpManually, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton({ expanded = !expanded }, Modifier.semantics {
                    stateDescription = if (expanded) L.components.a11y.expanded else L.components.a11y.collapsed
                }) { Text(if (expanded) L.common.hide else L.common.show) }
            }
        }
        if (!expanded) {
            Hint(L.settings.x11Desktop.preferTheTerminalTheseAreThe)
            return@ConnectionCard
        }
        if (state.chroot) {
            Hint(L.settings.terminal.ubuntuApp(X11.FORK_RELEASES_PAGE))
            Hint(L.settings.terminal.ubuntuPackages)
            Command("apt-get update && apt-get install -y --no-install-recommends ${X11.ubuntuPackages(desktop)}")
            Hint(L.settings.terminal.ubuntuStart)
        } else {
            Hint(L.settings.x11Desktop.n1InstallAntigemTermuxX11Shareduid(X11.FORK_RELEASES_PAGE))
            Hint(L.settings.x11Desktop.n2EnableX11Repo)
            Command("pkg install x11-repo")
            Hint(L.settings.x11Desktop.n3InstallTheTermuxX11Command)
            Command("apt install ./antigem-termux-x11-*-all.deb")
            Hint(L.settings.x11Desktop.n4UpdateYourPackagesThenInstall)
            Command("pkg upgrade -y && pkg install dbus ${desktop.packages}")
            Hint(L.settings.x11Desktop.n5StartItThenOpenTermux)
            Command("termux-x11 :0 -xstartup \"${desktop.startCommand}\"")
            Hint(L.settings.x11Desktop.dontInstallTermuxX11NightlyFrom)
        }
    }
}

@Composable
private fun Command(value: String) {
    val context = LocalContext.current
    var failed by remember(value) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(Modifier.weight(1f)) { Text(value, fontFamily = FontFamily.Monospace) }
        IconButton({ failed = !SafeClipboard.copy(context, L.common.command, value) }) {
            Icon(Icons.Outlined.ContentCopy, L.common.copy)
        }
    }
    if (failed) Text(L.settings.terminal.copyFailed, color = MaterialTheme.colorScheme.error)
}
