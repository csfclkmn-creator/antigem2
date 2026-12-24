package ai.antigem.ui.settings

import ai.antigem.data.adb.AdbConnectManager
import ai.antigem.data.power.BatteryAccess
import ai.antigem.i18n.L
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhonelinkSetup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun ChildProcessHelp(open: (SettingsSection) -> Unit, x11: Boolean = false, enabled: Boolean = true) {
    val context = LocalContext.current
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val adb by AdbConnectManager.state.collectAsState()
    val serial = adb.connectedDevice?.serial
    val result by AdbConnectManager.childLimit.collectAsState()
    val ready = enabled && result?.busy != true && !adb.refreshing && adb.busy == null && serial != null
    var restore by remember(serial, adb.checkedRuntime) { mutableStateOf<Boolean?>(null) }
    val t = L.settings.power
    val title = if (x11) L.settings.x11Desktop.ifTheDesktopClosesByItself else t.children
    val key = if (x11) "settings.x11Desktop.ifTheDesktopClosesByItself" else "settings.power.children"
    searchDependency(!supported || serial == null, key, title) {
        it == "settings.x11Desktop.turnOffTheLimit" || it == "settings.power.restore"
    }
    searchDependency(!supported, key, title) { it == "settings.power.openDeveloper" || it == "settings.setup.checkAdb" }
    ConnectionCard {
        if (x11) SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.ifTheDesktopClosesByItself,
            hint = L.settings.x11Desktop.android12AndNewerStopThe, keywords = "phantom process limit killed crash") {
            Text(title, style = MaterialTheme.typography.titleMedium)
        } else SearchableSetting(SettingsSection.BATTERY, L.settings.power.children,
            hint = L.settings.power.childGuide, keywords = "phantom processes killed signal 9 terminal x11") {
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        if (!supported) {
            Hint(t.older)
            return@ConnectionCard
        }
        Hint(if (x11) L.settings.x11Desktop.android12AndNewerStopThe else t.childGuide)
        if (!x11) SearchableSetting(SettingsSection.BATTERY, L.settings.power.openDeveloper,
            keywords = "disable child process restrictions developer options") {
            TextButton({ BatteryAccess.openDeveloperOptions(context) }) { Text(t.openDeveloper) }
        }
        if (!x11) SearchableSetting(SettingsSection.BATTERY, L.settings.setup.checkAdb, hint = L.settings.setup.checkAdbHint) {
            Column {
                Hint(L.settings.setup.checkAdbHint)
                TextButton({
                    AdbConnectManager.init(context)
                    AdbConnectManager.refresh()
                }, enabled = !adb.refreshing && adb.busy == null && result?.busy != true) {
                    Text(L.settings.setup.checkAdb)
                }
                if (adb.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (serial == null) Hint(L.settings.x11Desktop.connectTheTerminalsAdbToThis)
        else {
            val disable: @Composable () -> Unit = {
                OutlinedButton({ restore = false }, enabled = ready) { Text(L.settings.x11Desktop.turnOffTheLimit) }
            }
            val reset: @Composable () -> Unit = {
                TextButton({ restore = true }, enabled = ready) { Text(t.restore) }
            }
            if (x11) {
                SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.x11Desktop.turnOffTheLimit) { disable() }
                SearchableSetting(SettingsSection.X11_DESKTOP, L.settings.power.restore) { reset() }
            } else {
                SearchableSetting(SettingsSection.BATTERY, L.settings.x11Desktop.turnOffTheLimit, keywords = "adb phantom process") { disable() }
                SearchableSetting(SettingsSection.BATTERY, L.settings.power.restore) { reset() }
            }
        }
        result?.takeIf { it.serial == serial }?.let {
            if (it.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Hint(L.x11.desktopManager.changingTheLimitOverAdb)
            } else {
                if (it.failed) Text(t.adbFailed, color = MaterialTheme.colorScheme.error) else Hint(L.common.done)
                if (it.output.isNotBlank()) Hint(it.output)
            }
        }
    }
    if (supported) DirectoryLinks(SettingsSection.ADB_CONNECT to Icons.Outlined.PhonelinkSetup, open = open)
    val reset = restore ?: return
    if (serial != null && LocalSettingsPresented.current) {
        val action = if (reset) t.restore else L.settings.x11Desktop.turnOffTheLimit
        AlertDialog(
            onDismissRequest = { restore = null },
            title = { Text(action) },
            text = { Text(if (reset) t.restoreWarning(serial) else t.limitWarning(serial)) },
            confirmButton = {
                TextButton({
                    restore = null
                    AdbConnectManager.changeChildLimit(serial, reset)
                }, enabled = ready) { Text(action) }
            },
            dismissButton = { TextButton({ restore = null }) { Text(L.common.cancel) } }
        )
    }
}
