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
import ai.antigem.data.adb.AdbConnectManager
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.chroot.ChrootRadioRow
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.*
import kotlinx.coroutines.delay

@Composable
internal fun X11DesktopPage(prefs: AuthPreferences, open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    val runtime = ChrootManager.activePath.homeValue()?.takeIf {
        !AuthPreferences.currentRemoteMode && prefs.isChrootModeSync()
    }
    // Only the Ubuntu probe can request root. Local package reads can overlap the slide.
    val active = setupForeground(waitForTransition = runtime != null)
    val latest by X11.state.collectAsState()
    val state = if (latest.runtimePath == runtime) latest else X11.State(
        desktop = latest.desktop, browser = latest.browser, chroot = runtime != null, task = latest.task
    )
    if (active && LocalSettingsReady.current) LaunchedEffect(context, runtime) {
        AdbConnectManager.refresh(quiet = true)
    }
    if (active) LaunchedEffect(context, runtime) {
        X11.init(context)
        while (true) {
            if (X11.state.value.task == null) X11.refresh().join()
            delay(1500)
        }
    }
    searchDependency(state.ready && state.bootstrapInstalled, "settings.x11Desktop.termuxX11App",
        L.settings.x11Desktop.termuxX11App) { it == "settings.x11Desktop.installTheLinuxEnvironmentFirst" }
    if (state.ready && !state.bootstrapInstalled) {
        searchDependency(true, "settings.x11Desktop.installTheLinuxEnvironmentFirst",
            L.settings.x11Desktop.installTheLinuxEnvironmentFirst) { true }
    }
    ConnectionColumn {
        Readiness(state)
        state.message?.let { message ->
            ConnectionCard {
                Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                TextButton(X11::clearMessage) { Text(L.common.dismiss) }
            }
        }
        if (state.ready && !state.bootstrapInstalled) {
            SettingsCardRow {
                SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.installTheLinuxEnvironmentFirst) {
                    SettingsStatus(SettingsState.Incomplete, L.settings.x11Desktop.installTheLinuxEnvironmentFirst,
                        L.settings.x11Desktop.theDesktopRunsInAntigemsTerminal)
                }
            }
            DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = open)
            return@ConnectionColumn
        }
        if (state.running || state.canStart) DesktopControls(state)
        DisplayApp(state)
        if (!state.chroot) DisplayCommand(state)
        DesktopChoice(state)
        if (!state.running && !state.canStart) DesktopControls(state)
        BrowserChoice(state)
        ChildProcessHelp(open, x11 = true, enabled = state.ready && state.task == null)
        ManualSetup(state)
    }
}

@Composable
private fun Readiness(state: X11.State) {
    val status = when {
        !state.ready -> L.common.checking
        state.task != null -> state.progress ?: L.common.working
        state.running -> L.common.running
        !state.bootstrapInstalled -> L.settings.x11Desktop.installTheLinuxEnvironmentFirst
        !state.appOk -> L.settings.x11Desktop.termuxX11App
        !state.companionOk -> state.neededCompanion
        !state.desktopOk -> L.settings.x11Desktop.installLabel(state.desktop.label)
        else -> L.common.ready
    }
    val location = if (state.chroot) ChrootManager.activeInstallNow()?.name ?: L.common.ubuntuChroot
        else L.settings.shell.antigem
    ConnectionCard {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            DesktopSample(state.running, state.canStart)
            Column(Modifier.weight(1f)) {
                Text(L.settings.x11Desktop.linuxDesktop, style = MaterialTheme.typography.titleMedium)
                if (state.ready) Text(L.settings.shell.address(L.settings.connections.local(location), state.desktop.label))
                Text(if (state.ready && !state.running && !state.canStart && state.task == null)
                    L.settings.shell.address(L.settings.setup.next, status) else status)
            }
        }
        if (state.chroot) Hint(L.settings.x11Desktop.notNeededInTheUbuntuChroot)
        else Hint(L.settings.x11Desktop.runLinuxDesktopAppsABrowser)
    }
}

@Composable
private fun DesktopSample(running: Boolean, ready: Boolean) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val active = MaterialTheme.colorScheme.primary
    val paper = MaterialTheme.colorScheme.surface
    androidx.compose.foundation.Canvas(Modifier.size(72.dp, 60.dp)) {
        val frame = androidx.compose.ui.geometry.Size(size.width, 46.dp.toPx())
        val radius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx())
        drawRoundRect(paper, size = frame, cornerRadius = radius)
        drawRoundRect(ink, size = frame, cornerRadius = radius,
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
        fun bar(x: Int, y: Int, width: Int, height: Int, color: androidx.compose.ui.graphics.Color) {
            drawRect(color, androidx.compose.ui.geometry.Offset(x.dp.toPx(), y.dp.toPx()),
                androidx.compose.ui.geometry.Size(width.dp.toPx(), height.dp.toPx()))
        }
        bar(34, 46, 4, 9, ink)
        bar(22, 55, 28, 2, ink)
        bar(8, 37, 56, 2, if (ready) active else ink)
        if (running) {
            bar(10, 8, 42, 4, active)
            bar(10, 15, 28, 2, ink)
            bar(10, 20, 18, 2, ink)
            bar(38, 22, 23, 10, active)
        } else bar(8, 8, 8, 8, if (ready) active else ink)
    }
}

@Composable
internal fun TaskOutput(state: X11.State, task: Task) {
    if (state.task == task) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Hint(state.progress ?: state.log.lastOrNull { !it.startsWith("$") } ?: L.common.starting)
    }
    if (state.logTask == task && state.isError) state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (state.logTask == task && state.log.isNotEmpty()) InstallationLog(state.log, state.runId, state.task == task)
}

@Composable
private fun DesktopChoice(state: X11.State) {
    val enabled = state.ready && state.task == null && !state.running
    val selected = state.desktop
    ConnectionCard {
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.desktop, keywords = "xfce lxqt environment install repair reinstall") {
            Text(L.settings.x11Desktop.desktop, style = MaterialTheme.typography.titleMedium)
        }
        Column(Modifier.selectableGroup()) {
            X11.Desktop.entries.forEach { d ->
                ChrootRadioRow(d.label, if (state.ready) installationStatus(d in state.installedDesktops) else null,
                    d == selected, enabled) { X11.setDesktop(d) }
            }
        }
        Hint(if (selected == X11.Desktop.XFCE) L.settings.x11Desktop.xfceIsAFullLightDesktop
            else L.settings.x11Desktop.lxqtIsALightQtDesktop)
        Hint(if (state.chroot) L.settings.x11Desktop.itComesFromUbuntuAptAnd else L.settings.terminal.upgrade)
        if (state.running) Hint(L.settings.terminal.stopFirst)
        else if (state.desktopOk) {
            SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.terminal.repair) {
                TextButton(X11::installDesktop, enabled = enabled) { Text(L.settings.terminal.repair) }
            }
        } else Button(X11::installDesktop, enabled = enabled) { Text(L.settings.x11Desktop.installLabel(selected.label)) }
        TaskOutput(state, Task.DESKTOP)
    }
}

@Composable
private fun BrowserChoice(state: X11.State) {
    val available = state.ready && state.task == null
    val browser = state.browser
    val installed = browser in state.installedBrowsers
    ConnectionCard {
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.webBrowser, keywords = "chromium firefox install reinstall") {
            Text(L.settings.x11Desktop.webBrowser, style = MaterialTheme.typography.titleMedium)
        }
        Hint(L.common.optional)
        Column(Modifier.selectableGroup()) {
            X11.Browser.entries.forEach { b ->
                ChrootRadioRow(b.label, if (state.ready) installationStatus(b in state.installedBrowsers) else null,
                    b == browser, available) { X11.setBrowser(b) }
            }
        }
        Hint(if (state.chroot) L.settings.x11Desktop.installsChromiumOrFirefoxInThe
            else L.settings.x11Desktop.installABrowserFromTurRepo)
        if (!state.chroot) Hint(L.settings.terminal.upgrade)
        if (state.ready && !state.desktopOk) Hint(L.settings.x11Desktop.installADesktopAboveFirst)
        OutlinedButton(X11::installBrowser, enabled = available && state.desktopOk) {
            Text(if (installed) L.settings.x11Desktop.reinstallLabel(browser.label) else L.settings.x11Desktop.installLabel(browser.label))
        }
        TaskOutput(state, Task.BROWSER)
    }
}

@Composable
private fun DesktopControls(state: X11.State) {
    val context = LocalContext.current
    val idle = state.task == null
    var confirm by rememberSaveable { mutableStateOf(false) }
    searchDependency(state.ready && !state.running, "settings.x11Desktop.startTheDesktop", L.settings.x11Desktop.startTheDesktop) {
        it == "settings.x11Desktop.openDesktop" || it == "settings.terminal.stop"
    }
    ConnectionCard {
        SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.startTheDesktop, keywords = "open stop run x server") {
            Text(L.settings.x11Desktop.startTheDesktop, style = MaterialTheme.typography.titleMedium)
        }
        if (state.running) {
            Hint(if (state.chroot) L.settings.terminal.displayUbuntu else L.settings.terminal.display)
            SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.openDesktop) {
                Button({ X11.open(context) }, enabled = idle) { Text(L.settings.x11Desktop.openDesktop) }
            }
            SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.terminal.stop) {
                TextButton({ confirm = true }, enabled = idle) { Text(L.settings.terminal.stop) }
            }
        } else {
            if (state.ready && !state.canStart) Hint(L.settings.x11Desktop.finishTheStepsAboveFirst)
            Button({ X11.start(context) }, enabled = idle && state.canStart) {
                Text(L.settings.x11Desktop.startLabel(state.desktop.label))
            }
        }
        TaskOutput(state, Task.START)
    }
    if (confirm && state.running && LocalSettingsPresented.current) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text(L.settings.terminal.stop) },
        text = { Text(L.settings.terminal.stopWarning) },
        confirmButton = {
            TextButton({ confirm = false; X11.stop(context.applicationContext) }, enabled = idle) { Text(L.settings.terminal.stop) }
        },
        dismissButton = { TextButton({ confirm = false }) { Text(L.common.cancel) } }
    )
}
