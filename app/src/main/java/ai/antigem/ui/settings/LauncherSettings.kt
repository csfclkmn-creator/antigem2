package ai.antigem.ui.settings

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.TerminalLauncherManager
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Android aliases are authoritative, including after an external launcher change. */
@Composable
internal fun LauncherSettings() {
    val context = LocalContext.current
    val manager = TerminalLauncherManager
    val prefs = remember(context) { AuthPreferences(context) }
    val scope = rememberCoroutineScope()
    var launcher by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    if (LocalSettingsReady.current) LaunchedEffect(context) {
        launcher = withContext(Dispatchers.IO) {
            val savedStyle = prefs.terminalLauncherStyle.first()
            manager.isLauncherEnabled(context) to manager.getLauncherStyle(context, savedStyle)
        }
    }
    val (enabled, style) = launcher ?: run {
        SettingsStatus(SettingsState.Busy, L.settings.dialog.separateTerminalAppIcon)
        return
    }
    searchDependency(!enabled, "settings.dialog.separateTerminalAppIcon", L.settings.dialog.separateTerminalAppIcon) {
        it == "settings.dialog.launcherIconNameStyle"
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.HOME_TERMINAL, L.settings.dialog.separateTerminalAppIcon,
            hint = L.settings.dialog.showADedicatedTerminalIconOn, keywords = "launcher home shortcut antiterm") {
            SettingsSwitch(L.settings.dialog.separateTerminalAppIcon, enabled, { on ->
                manager.applyLauncherSetting(context, on, style)
                launcher = on to style
                scope.launch {
                    prefs.setTerminalLauncherStyle(style)
                    prefs.setTerminalLauncherEnabled(on)
                }
            }, hint = L.settings.dialog.showADedicatedTerminalIconOn)
        }
        if (enabled) SearchableSetting(SettingsSection.HOME_TERMINAL, L.settings.dialog.launcherIconNameStyle,
            keywords = "antiterm termux terminal classic") {
            Column(Modifier.selectableGroup()) {
                SettingsGroupLabel(L.settings.dialog.launcherIconNameStyle)
                listOf(manager.STYLE_ANTITERM, manager.STYLE_TERMUX).forEach { option ->
                    val classic = option == manager.STYLE_TERMUX
                    Row(Modifier.fillMaxWidth().selectable(style == option, role = Role.RadioButton) {
                        if (style != option) {
                            manager.applyLauncherSetting(context, true, option)
                            launcher = true to option
                            scope.launch { prefs.setTerminalLauncherStyle(option) }
                        }
                    }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp))) {
                            if (classic) Image(painterResource(ai.antigem.R.drawable.ic_termux_foreground), null,
                                Modifier.matchParentSize().background(Color.Black).padding(3.dp))
                            else ai.antigem.ui.components.AppIconImage(contentDescription = L.settings.shell.antiTerm,
                                modifier = Modifier.matchParentSize())
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (classic) L.common.termux else L.settings.shell.antiTerm)
                            Text(if (classic) L.settings.dialog.classicPromptIconName else L.settings.dialog.modernAntigemStyledIconName,
                                style = MaterialTheme.typography.bodySmall)
                        }
                        RadioButton(style == option, onClick = null)
                    }
                }
            }
        }
    }
}
