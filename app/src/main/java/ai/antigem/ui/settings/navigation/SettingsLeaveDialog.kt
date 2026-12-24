package ai.antigem.ui.settings.navigation

import ai.antigem.i18n.L
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsLeaveDialog(nav: SettingsNavigation) {
    AlertDialog(
        onDismissRequest = nav::keepEditing,
        icon = { Icon(Icons.Outlined.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp)) },
        title = { Text(if (nav.teamUnsaved) L.settings.assistants.unsavedRule else if (nav.agentUnsaved) L.settings.agents.unsaved else if (nav.terminalDraft != null) L.settings.terminal.unsaved else L.settings.serversSettings.unsavedServerSettings, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
        text = {
            Text(
                if (nav.agentUnsaved || nav.teamUnsaved) L.settings.agents.discard else if (nav.terminalDraft != null) L.settings.terminal.discard else L.settings.serversSettings.youHaveUnsavedChangesInThe,
                fontSize = 13.5.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            )
        },
        confirmButton = {
            Button(
                onClick = nav::keepEditing,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(8.dp)
            ) { Text(L.settings.serversSettings.keepEditing, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            // leaving drops the page and its edits: the next visit shows the saved settings
            TextButton(onClick = nav::discard) { Text(L.settings.serversSettings.discardChanges, color = MaterialTheme.colorScheme.error) }
        },
        shape = RoundedCornerShape(18.dp),
        containerColor = MaterialTheme.colorScheme.surface
    )
}
