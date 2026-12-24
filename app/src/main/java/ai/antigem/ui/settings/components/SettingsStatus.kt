package ai.antigem.ui.settings.components

import ai.antigem.i18n.L
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal enum class SettingsState { Ready, Incomplete, Busy, Paused, Unavailable, Failed }

@Composable
internal fun SettingsStatus(
    state: SettingsState,
    title: String,
    explanation: String? = null,
    progress: Float? = null,
    details: String? = null,
    action: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val (icon, label) = when (state) {
        SettingsState.Ready -> Icons.Outlined.CheckCircle to L.common.ready
        SettingsState.Incomplete -> Icons.Outlined.Info to L.components.markdown.incomplete
        SettingsState.Busy -> Icons.Outlined.HourglassEmpty to L.common.working
        SettingsState.Paused -> Icons.Outlined.PauseCircle to L.common.paused
        SettingsState.Unavailable -> Icons.Outlined.Block to L.settings.shell.unavailable
        SettingsState.Failed -> Icons.Outlined.ErrorOutline to L.common.failed
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, label, tint = if (state == SettingsState.Failed) colors.error else colors.primary)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        }
        if (explanation != null) Text(explanation, color = colors.onSurfaceVariant)
        if (state == SettingsState.Busy) {
            if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        }
        action?.invoke()
        if (details != null) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) L.settings.shell.hideDetails else L.settings.shell.showDetails)
            }
            if (expanded) Text(details, style = MaterialTheme.typography.bodySmall)
        }
    }
}
