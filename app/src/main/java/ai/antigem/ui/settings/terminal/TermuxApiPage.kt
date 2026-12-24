package ai.antigem.ui.settings.terminal

import ai.antigem.i18n.L
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ai.antigem.data.local.LocalEnvironmentManager as Env
import ai.antigem.data.local.TermuxApiInstall
import ai.antigem.ui.settings.chroot.ChrootRadioRow
import ai.antigem.ui.settings.search.searchDependency
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun TermuxSupport(open: (SettingsSection) -> Unit) {
    val app = LocalContext.current.applicationContext
    val foreground = setupForeground(waitForTransition = false)
    val provider = remember(app, foreground) { Env.getTermuxApiProvider(app) }
    ConnectionColumn {
        DirectoryLinks(TERMUX_API to Icons.Outlined.Api, X11_DESKTOP to Icons.Outlined.DesktopWindows, open = open)
        ConnectionCard {
            Text(L.settings.terminal.handler(when (provider) {
                Env.TERMUX_API_PROVIDER_EXTERNAL -> L.settings.dialog.antigemsTermuxApiApp
                else -> L.common.builtIn
            }))
        }
    }
}

internal data class TermuxApiAvailability(val environment: Boolean, val commands: Boolean, val app: Boolean)

@Composable
internal fun DownloadLink(label: String, url: String) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    Column {
        TextButton({
            failed = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.isFailure
        }) { Text(label) }
        if (failed) {
            Text(L.settings.terminal.browserFailed, color = MaterialTheme.colorScheme.error)
            androidx.compose.foundation.text.selection.SelectionContainer { Text(url) }
        }
    }
}

@Composable
internal fun TermuxApiPage(terminal: TerminalSettingsState, open: (SettingsSection) -> Unit) {
    val app = LocalContext.current.applicationContext
    val output by TermuxApiInstall.state.collectAsState()
    val active = setupForeground(waitForTransition = false)
    var provider by remember(app, active) { mutableStateOf(Env.getTermuxApiProvider(app)) }
    var changing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val available = terminal.api
    var fresh by remember(active, output.running) { mutableStateOf(false) }
    if (active && !changing) LaunchedEffect(app, output.running) {
        while (true) {
            val current = withContext(Dispatchers.IO) {
                TermuxApiAvailability(Env.isTermuxInstalled(app), Env.isTermuxApiPackageInstalled(app),
                    Env.isTermuxApiAppInstalled(app))
            }
            provider = Env.getTermuxApiProvider(app)
            terminal.api = current
            terminal.termuxInstalled = current.environment
            fresh = true
            delay(2000)
        }
    }
    // Repair can write files. Keep it separate from displaying the handler and package status.
    if (fresh && LocalSettingsReady.current && !changing && !output.running && available?.environment == true) {
        LaunchedEffect(app, available) {
            withContext(Dispatchers.IO) { Env.ensureTermuxApiDispatcher(app) }
        }
    }
    ai.antigem.ui.components.KeepScreenOn(active && output.running)
    fun choose(value: String) {
        if (changing || provider == value) return
        changing = true
        scope.launch {
            try {
                val actual = withContext(Dispatchers.IO) {
                    Env.setTermuxApiProvider(app, value)
                    Env.getTermuxApiProvider(app)
                }
                provider = actual
                failed = value != actual
            } finally { changing = false }
        }
    }
    val api = Env.termuxApiAppPackage(app)
    val external = provider == Env.TERMUX_API_PROVIDER_EXTERNAL
    var hidden by rememberSaveable(output.run) { mutableStateOf(false) }
    searchDependency(fresh && available != null && (!available.environment || available.commands || output.running), "settings.shell.apiPackage", L.settings.shell.apiPackage) {
        it == "settings.dialog.installTermuxApi"
    }
    searchDependency(fresh && available?.app == true, "settings.terminal.companion", L.settings.terminal.companion) {
        it == "settings.dialog.getTheApp"
    }
    ConnectionColumn {
        ConnectionCard {
            Hint(L.settings.dialog.whoHandlesTheTermuxCommandsTermux)
            Column(Modifier.selectableGroup()) {
                SearchableSetting(SettingsSection.TERMUX_API, L.common.builtIn,
                    hint = L.settings.dialog.antigemHandlesClipboardToastTorch, keywords = "handler commands clipboard torch") {
                    ChrootRadioRow(L.common.builtIn, L.settings.dialog.antigemHandlesClipboardToastTorch,
                        !external, !changing) { choose(Env.TERMUX_API_PROVIDER_BUILTIN) }
                }
                SettingsRule(0.dp)
                SearchableSetting(SettingsSection.TERMUX_API, L.settings.dialog.antigemsTermuxApiApp, keywords = "companion handler external") {
                    ChrootRadioRow(L.settings.dialog.antigemsTermuxApiApp, L.settings.shell.apiCommands(api),
                        external, fresh && !changing && (available?.app == true || external)) { choose(Env.TERMUX_API_PROVIDER_EXTERNAL) }
                }
            }
            if (changing) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (failed) Text(L.settings.terminal.writeFailed, color = MaterialTheme.colorScheme.error)
            if (available?.app == false) Text(if (external) L.settings.dialog.theAppIsntInstalledTermuxCommands else L.settings.shell.installFirst,
                color = if (external) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ConnectionCard {
            SearchableSetting(SettingsSection.TERMUX_API, L.settings.shell.apiPackage, keywords = "commands terminal pkg") {
                Text(L.settings.shell.apiPackage, style = MaterialTheme.typography.titleMedium)
            }
            Text(installationStatus(available?.commands))
            Hint(L.settings.dialog.theTermuxCommandsInTheTerminal)
            if (available?.environment == false) Hint(L.settings.dialog.installTheLocalEnvironmentFirst)
            else if (available?.commands == false && !output.running) {
                SearchableSetting(SettingsSection.TERMUX_API, L.settings.dialog.installTermuxApi) {
                    Button({ TermuxApiInstall.start(app) }, enabled = fresh) { Text(L.settings.dialog.installTermuxApi) }
                }
            }
        }
        if (available?.environment == false) DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = open)
        SetupOutput(L.settings.shell.apiPackage, output.run, output.running, L.settings.dialog.executingInTerminalEnvironment,
            output.lines, output.result, output.error, TermuxApiInstall::dismiss, output.stopping, TermuxApiInstall::stop,
            hidden = hidden, setHidden = { hidden = it })
        ConnectionCard {
            SearchableSetting(SettingsSection.TERMUX_API, L.settings.terminal.companion) {
                Text(L.settings.terminal.companion, style = MaterialTheme.typography.titleMedium)
            }
            Text(installationStatus(available?.app))
            Hint(L.settings.shell.apiPermissions(api))
            if (available?.app == false) SearchableSetting(SettingsSection.TERMUX_API, L.settings.dialog.getTheApp) {
                DownloadLink(L.settings.dialog.getTheApp, "https://github.com/antigem/termux-api/releases")
            }
        }
    }
}

internal fun installationStatus(installed: Boolean?) = when (installed) {
    true -> L.common.installed
    false -> L.common.notInstalled
    null -> L.common.checking
}
