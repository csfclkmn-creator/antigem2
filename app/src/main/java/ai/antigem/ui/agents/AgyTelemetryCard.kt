package ai.antigem.ui.agents

import ai.antigem.data.agent.AgentPreferences
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalServerStatus
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val TELEMETRY_CONFIRMATION = "iknowwhatiamdoing" // i18n: keep (compared with what the user types)

@Composable
fun AgyTelemetryCard() {
    val context = LocalContext.current
    val preferences = remember(context) { AgentPreferences(context) }
    var enabled by remember(preferences) { mutableStateOf(preferences.blockAgyTelemetry) }
    var confirming by remember { mutableStateOf(false) }
    val serverStatus by LocalServerManager.status.collectAsState()
    val managed = AuthPreferences.pcOverride == null
    val canChange = managed && serverStatus != LocalServerStatus.Starting && serverStatus != LocalServerStatus.Stopping

    fun save(target: Boolean) {
        preferences.blockAgyTelemetry = target
        enabled = target
        if (serverStatus is LocalServerStatus.Running) LocalServerManager.restartServer(context.applicationContext)
    }

    fun onToggle(target: Boolean) {
        if (!canChange) return
        if (target) confirming = true else save(false)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = ai.antigem.ui.settings.components.settingsCardColor(),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.searchableSetting(
                    SettingsSection.AGY_PRIVACY, L.agents.agyTelemetryCard.disableAgyTelemetryUploads,
                    hint = L.agents.agyTelemetryCard.blocksClearcutUploads,
                    keywords = "privacy metered data bandwidth clearcut proxy"
                ).fillMaxWidth().toggleRowSemantics(enabled && managed, ::onToggle, enabled = canChange)
            ) {
                Text(L.agents.agyTelemetryCard.disableAgyTelemetryUploads, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(checked = enabled && managed, onCheckedChange = ::onToggle, enabled = canChange, modifier = Modifier.mergedIntoRow())
            }
            Text(L.agents.agyTelemetryCard.blocksClearcutUploads, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!managed) {
                Text(L.agents.agyTelemetryCard.requiresManagedHub, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (confirming) {
        var input by remember { mutableStateOf("") }
        val confirmed = input.trim() == TELEMETRY_CONFIRMATION && canChange
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(L.agents.agyTelemetryCard.confirmTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(L.agents.agyTelemetryCard.confirmWarning)
                    Text(TELEMETRY_CONFIRMATION, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text(L.agents.agyTelemetryCard.typeToConfirm) },
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(enabled = confirmed, onClick = {
                    if (confirmed) {
                        confirming = false
                        save(true)
                    }
                }) { Text(L.agents.agyTelemetryCard.enableBlocking) }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text(L.common.cancel) } }
        )
    }
}
