package ai.antigem.ui.settings

import ai.antigem.data.power.BatteryAccess
import ai.antigem.data.power.WorkPower
import ai.antigem.domain.power.PowerOptions
import ai.antigem.i18n.L
import ai.antigem.ui.components.rememberBatteryExemption
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.search.SearchableSetting
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun BatteryPage(open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    val t = L.settings.power
    val allowed = rememberBatteryExemption()
    val options by WorkPower.options.collectAsState()
    val status by WorkPower.status.collectAsState()
    ConnectionColumn {
        ConnectionCard {
            SearchableSetting(SettingsSection.BATTERY, L.settings.troubleshoot.batteryOptimization,
                hint = L.settings.power.oem, keywords = "unrestricted doze background vivo originos hyperos coloros") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(L.settings.troubleshoot.batteryOptimization, style = MaterialTheme.typography.titleMedium)
                    Text(if (allowed) L.settings.troubleshoot.batteryUnrestricted else L.settings.troubleshoot.batteryOptimized)
                }
            }
            Hint(t.oem)
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.manage, keywords = "ignore battery optimization exemption") {
                TextButton({ BatteryAccess.open(context) }) { Text(t.manage) }
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.autoLock,
                hint = L.settings.power.autoHint, keywords = "CPU partial wake lock wakelock background screen off agent teams read aloud") {
                SettingsSwitch(t.autoLock, options.automatic, { WorkPower.save(options.copy(automatic = it)) }, hint = t.autoHint)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.display, hint = L.settings.power.displayHint) {
                SettingsSwitch(t.display, options.keepDisplay, { WorkPower.save(options.copy(keepDisplay = it)) }, hint = t.displayHint)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.autoTimeout, hint = L.settings.power.autoLimit) {
                Timeout(t.autoTimeout, t.autoLimit, options.automaticMinutes, PowerOptions().automaticMinutes) {
                    WorkPower.save(WorkPower.options.value.copy(automaticMinutes = it))
                }
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.manualTimeout,
                hint = L.settings.power.manualHint, keywords = "terminal notification termux-wake-lock wakelock") {
                Timeout(t.manualTimeout, t.manualHint, options.manualMinutes, PowerOptions().manualMinutes) {
                    WorkPower.save(WorkPower.options.value.copy(manualMinutes = it))
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.manual) {
                SettingsSwitch(t.manual, status.manual, { enable ->
                    WorkPower.setManual(enable)
                    if (enable && !WorkPower.manualHeld) Toast.makeText(context, t.failed, Toast.LENGTH_SHORT).show()
                },
                    hint = if (status.automatic) t.automaticActive else null)
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.BATTERY, L.settings.power.wifi, hint = L.settings.power.wifiHint,
                keywords = "wifi lock low latency network streaming") {
                SettingsSwitch(t.wifi, options.wifi, { WorkPower.save(options.copy(wifi = it)) }, hint = t.wifiHint)
            }
        }
        ChildProcessHelp(open)
    }
}

private fun duration(minutes: Int): String {
    val hours = minutes / 60
    val rest = minutes % 60
    return when {
        hours == 0 -> L.settings.alpha.minutes(rest)
        rest == 0 -> L.settings.agents.hours(hours)
        else -> L.settings.power.duration(hours, rest)
    }
}

@Composable
private fun Timeout(title: String, hint: String, minutes: Int, default: Int, save: (Int) -> Unit) {
    var draft by remember(minutes) { mutableFloatStateOf(minutes.toFloat()) }
    var pending by rememberSaveable(minutes) { mutableStateOf<Int?>(null) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        SettingsSlider(
            title, draft, 1f..PowerOptions.MAX_MINUTES.toFloat(), steps = 0,
            format = { duration(it.roundToInt()) }, onChange = { draft = it },
            onReset = { draft = default.toFloat(); save(default) },
            onFinished = {
                val value = draft.roundToInt()
                draft = minutes.toFloat()
                if (value != minutes) {
                    if (value > PowerOptions.CONFIRM_ABOVE) pending = value else save(value)
                }
            }, adjustment = 1f, numericButtons = true
        )
        Hint(hint)
    }
    val requested = pending ?: return
    if (LocalSettingsPresented.current) AlertDialog(
        onDismissRequest = { pending = null },
        title = { Text(title) },
        text = { Text(L.settings.power.warning(duration(requested))) },
        confirmButton = {
            TextButton({ pending = null; save(requested) }) { Text(L.settings.power.confirm) }
        },
        dismissButton = { TextButton({ pending = null }) { Text(L.common.cancel) } }
    )
}
