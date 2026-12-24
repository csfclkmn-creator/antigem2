package ai.antigem.ui.settings.terminal

import ai.antigem.data.local.TerminalExtraKeys
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.components.terminalKeySpokenName
import ai.antigem.ui.settings.components.SettingsSwitch
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun KeyDialogs(draft: KeyDraft, prefs: AuthPreferences, writes: CoroutineScope) {
    val edit = draft.editing
    val dialog = draft.prompt
    if (edit == null && dialog == null) return
    val title = when (dialog) {
        KeyPrompt.Import -> L.settings.extraKeys.importFromTermux
        KeyPrompt.Reset -> L.settings.extraKeys.resetToDefault
        KeyPrompt.Key -> L.common.delete
        KeyPrompt.Row -> L.settings.extraKeys.deleteRow
        null -> if (edit?.original == null) L.settings.extraKeys.addAKey else L.settings.extraKeys.changeTheKey
    }
    fun cancel() { if (!draft.saving) draft.dismiss() }
    var ask by remember(edit, dialog) { mutableStateOf(false) }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text(L.settings.terminal.unsaved) },
            text = { Text(L.settings.terminal.closeEdit) },
            confirmButton = { TextButton({ ask = false }) { Text(L.settings.serversSettings.keepEditing) } },
            dismissButton = { TextButton(::cancel) { Text(L.settings.serversSettings.discardChanges) } }
        )
        return
    }
    AlertDialog(
        onDismissRequest = {
            if (!draft.saving && (edit?.changed == true || draft.pasted.isNotBlank())) ask = true else cancel()
        },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (dialog) {
                    KeyPrompt.Import -> {
                        Text(L.settings.extraKeys.pasteYourTermuxPropertiesOr)
                        OutlinedTextField(draft.pasted, { draft.pasted = it; draft.problem = null },
                            Modifier.fillMaxWidth(), enabled = !draft.saving,
                            label = { Text(L.settings.terminal.properties) },
                            placeholder = { Text("extra-keys = " + TerminalExtraKeys.DEFAULT) }, minLines = 3, maxLines = 8)
                        Text(L.settings.terminal.replaceKeys)
                    }
                    KeyPrompt.Reset -> Text(L.settings.extraKeys.resetTheKeysAndShortcutsTo)
                    KeyPrompt.Row -> Text(L.settings.terminal.deleteRow(draft.selectedRow + 1))
                    KeyPrompt.Key -> Text(L.settings.terminal.deleteKey(
                        TerminalExtraKeys.label(draft.rows[draft.selectedRow][draft.selectedKey]), draft.selectedRow + 1))
                    null -> if (edit != null) KeyFields(edit, !draft.saving)
                }
                draft.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (draft.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = !draft.saving && (edit == null || edit.key.isNotBlank()) &&
                (dialog != KeyPrompt.Import || draft.pasted.isNotBlank()), onClick = {
                when (dialog) {
                    KeyPrompt.Import -> {
                        val parsed = try {
                            TerminalExtraKeys.importText(draft.pasted)
                        } catch (bad: IllegalArgumentException) {
                            draft.problem = L.settings.extraKeys.couldNotReadThatMessage(bad.message ?: L.settings.terminal.invalidKeys)
                            return@TextButton
                        } catch (_: org.json.JSONException) {
                            draft.problem = L.settings.terminal.invalidKeys
                            return@TextButton
                        }
                        draft.commit(prefs, writes, parsed.rows, parsed.shortcuts?.let { draft.shortcuts + it }, row = 0)
                    }
                    KeyPrompt.Reset -> draft.commit(prefs, writes, TerminalExtraKeys.parseOrDefault(null),
                        TerminalExtraKeys.DEFAULT_SHORTCUTS, row = 0)
                    KeyPrompt.Key, KeyPrompt.Row -> draft.commit(prefs, writes, draft.remove())
                    null -> if (edit != null) draft.commit(prefs, writes, draft.replace(edit), row = edit.row, index = edit.index)
                }
            }) {
                Text(when (dialog) {
                    KeyPrompt.Import -> L.settings.extraKeys.importButton
                    KeyPrompt.Reset -> L.settings.extraKeys.reset
                    KeyPrompt.Key, KeyPrompt.Row -> L.common.delete
                    null -> L.common.save
                })
            }
        },
        dismissButton = { TextButton(::cancel, enabled = !draft.saving) { Text(L.common.cancel) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyFields(edit: KeyEdit, enabled: Boolean) = with(edit) {
    OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth()
        .searchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.keyOrText, keywords = "custom input")
        .onFocusChanged { if (it.isFocused) pickPopup = false },
        singleLine = true, enabled = enabled,
        label = { Text(if (macro) L.settings.extraKeys.keysInARow else L.settings.extraKeys.keyOrText) },
        supportingText = { Text(if (macro) L.settings.extraKeys.keysSeparatedBySpacesCtrl else L.settings.extraKeys.pickAKeyBelowOrType) })
    SearchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.severalKeysInARowMacro) {
        SettingsSwitch(L.settings.extraKeys.severalKeysInARowMacro, macro, { macro = it }, enabled)
    }
    OutlinedTextField(popup, { popup = it }, Modifier.fillMaxWidth()
        .searchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.swipeUpOptional)
        .onFocusChanged { if (it.isFocused) pickPopup = true },
        singleLine = true, enabled = enabled, label = { Text(L.settings.extraKeys.swipeUpOptional) },
        supportingText = { Text(L.settings.extraKeys.whatASwipeUpOnThe) })
    OutlinedTextField(display, { display = it }, Modifier.fillMaxWidth()
        .searchableSetting(SettingsSection.TERMINAL_KEYS, L.settings.extraKeys.labelOptional), singleLine = true, enabled = enabled,
        label = { Text(L.settings.extraKeys.labelOptional) })
    Text(if (pickPopup) L.settings.extraKeys.keysForSwipeUp else L.settings.extraKeys.keys,
        style = MaterialTheme.typography.titleMedium)
    listOf(
        L.settings.extraKeys.modifiers to TerminalExtraKeys.MODIFIERS,
        L.settings.extraKeys.actions to TerminalExtraKeys.ACTIONS,
        L.settings.extraKeys.navigation to TerminalExtraKeys.NAVIGATION,
        L.settings.extraKeys.editing to TerminalExtraKeys.EDITING,
        L.settings.extraKeys.functionKeys to TerminalExtraKeys.FUNCTION
    ).forEach { (category, codes) ->
        Text(category, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow {
            codes.forEach { name ->
                val label = TerminalExtraKeys.labelOf(name)
                TextButton({
                    when {
                        pickPopup -> popup = name
                        macro -> key = (key.trim() + " " + name).trim()
                        else -> key = name
                    }
                }, enabled = enabled) {
                    val spoken = terminalKeySpokenName(label)
                    Text(if (spoken == label) label else L.settings.terminal.symbol(label, spoken))
                }
            }
        }
    }
}
