package ai.antigem.ui.settings.agents

import ai.antigem.i18n.L
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The adapter retains its draft while switching between these views. */
internal enum class ProviderPart { CONNECTION, MODELS, ADVANCED }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProviderParts(part: ProviderPart, choose: (ProviderPart) -> Unit) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ProviderPart.entries.forEach { option ->
            val name = when (option) {
                ProviderPart.CONNECTION -> L.codex.providers.connection
                ProviderPart.MODELS -> L.common.models
                ProviderPart.ADVANCED -> L.claude.settings.advanced
            }
            FilterChip(selected = option == part, onClick = { choose(option) }, label = { Text(name) })
        }
    }
}

/** Native dialog Back and the close action use the same decision. No credential is saveable. */
@Composable
internal fun rememberEditorClose(dirty: Boolean, saving: Boolean, dismiss: () -> Unit, message: String = L.settings.agents.discard): () -> Unit {
    var confirm by remember { mutableStateOf(false) }
    AgentEditGuard(dirty) { confirm = false; dismiss() }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(L.settings.agents.unsaved) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { confirm = false }) { Text(L.settings.serversSettings.keepEditing) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false; dismiss() }) {
                    Text(L.settings.serversSettings.discardChanges, color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
    return { if (!saving) { if (dirty) confirm = true else dismiss() } }
}
