package ai.antigem.ui.settings

import ai.antigem.i18n.L
import androidx.compose.material3.*
import androidx.compose.runtime.*

@Composable
internal fun ConfirmToolRemoval(name: String, warning: String, cancel: () -> Unit, remove: () -> Unit) {
    AlertDialog(onDismissRequest = cancel,
        title = { Text(L.settings.agentSkills.removeName(name)) },
        text = { Text(warning) },
        confirmButton = { TextButton(onClick = remove) { Text(L.common.remove, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = cancel) { Text(L.common.cancel) } })
}

@Composable
internal fun toolDismiss(dirty: Boolean, saving: Boolean = false, close: () -> Unit): () -> Unit {
    var prompt by remember { mutableStateOf(false) }
    if (prompt && !saving) AlertDialog(
        onDismissRequest = { prompt = false },
        title = { Text(L.settings.extensions.unsaved) },
        text = { Text(L.settings.agents.discard) },
        confirmButton = { TextButton({ prompt = false }) { Text(L.settings.serversSettings.keepEditing) } },
        dismissButton = { TextButton({ prompt = false; close() }) { Text(L.settings.serversSettings.discardChanges) } }
    )
    return { if (!saving) { if (dirty) prompt = true else close() } }
}

internal class PluginRemoval(val name: String, val warning: String, val remove: () -> Unit)
