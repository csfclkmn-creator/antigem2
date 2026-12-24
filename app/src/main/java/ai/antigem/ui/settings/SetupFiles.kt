package ai.antigem.ui.settings

import ai.antigem.i18n.L
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Only the editor owns a draft. The installed version belongs to the manager and its current source. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SetupFiles(
    source: String, defaultSource: String, enabled: Boolean, help: String,
    sourceModifier: Modifier, onSave: (String) -> Unit
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable(source) { mutableStateOf(source) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    Column(sourceModifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!editing) {
            Text(L.settings.rea.fromSource(source), fontSize = 13.sp, fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(enabled = enabled, onClick = { editing = true }) { Text(L.settings.shell.repoLabel) }
        } else {
            OutlinedTextField(
                value = text, onValueChange = { text = it; error = null }, singleLine = true,
                enabled = enabled, label = { Text(L.settings.shell.repoLabel) }, isError = error != null,
                supportingText = { Text(error ?: help) }, modifier = Modifier.fillMaxWidth()
            )
            Hint(L.settings.setup.verifySource)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = enabled, onClick = {
                    runCatching { onSave(text) }
                        .onSuccess { editing = false }
                        .onFailure { error = it.message ?: L.settings.setup.sourceError }
                }) { Text(L.common.save) }
                TextButton(enabled = enabled, onClick = { text = defaultSource; error = null }) { Text(L.common.default) }
                TextButton(onClick = { editing = false; text = source; error = null }) { Text(L.common.cancel) }
            }
        }
    }
}
