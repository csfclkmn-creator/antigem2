package ai.antigem.ui.settings.agents

import ai.antigem.data.agent.agy.AgyChatBackend
import ai.antigem.data.agent.agy.AgyProvider
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.homeValue
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private enum class ProviderAction { ENABLE, ACCOUNT, REPLACE, DELETE, RETRY }

@Composable
internal fun AgyProviderPage(backend: AgyChatBackend) {
    val state = AgyProvider.state.homeValue()
    val uri = LocalUriHandler.current
    val supported = AgyProvider.supported()
    var input by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<ProviderAction?>(null) }
    val editable = supported && !state.busy
    AgentEditGuard(input.isNotEmpty()) { input = ""; confirm = null }
    fun save() {
        AgyProvider.save(input)
        input = ""
    }

    AgentColumn {
        if (!supported) {
            AgentCard { Text(L.agyProvider.local) }
            return@AgentColumn
        }
        SettingsCardRow {
            Column(Modifier.fillMaxWidth().selectableGroup()) {
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.account) {
                    CheckedSetting(L.agyProvider.account, !state.enabled, enabled = editable) {
                        if (state.enabled) confirm = ProviderAction.ACCOUNT
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.gemini, keywords = "google ai studio byok") {
                    CheckedSetting(L.agyProvider.gemini, state.enabled, enabled = editable && state.saved) {
                        if (!state.enabled) confirm = ProviderAction.ENABLE
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L.agyProvider.billing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    state.problem?.let {
                        Text(when (it) {
                            AgyProvider.Problem.STORAGE -> L.agyProvider.storage
                            AgyProvider.Problem.RESTART -> L.agyProvider.failed
                            AgyProvider.Problem.RUNNING -> L.agyProvider.running
                        }, color = MaterialTheme.colorScheme.error)
                    }
                    if (state.pending && !state.busy) {
                        SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.restart) {
                            TextButton(onClick = { confirm = ProviderAction.RETRY }) { Text(L.agyProvider.restart) }
                        }
                    }
                }
            }
        }
        AgentCard {
            if (state.saved) SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.saved) {
                Text(L.agyProvider.saved, style = MaterialTheme.typography.titleMedium)
            }
            if (!state.enabled) Text(L.agyProvider.inactive, style = MaterialTheme.typography.bodySmall)
            SearchableSetting(SettingsSection.AGY_PROVIDER, L.common.apiKey, keywords = "google ai studio gemini") {
                OutlinedTextField(
                    value = input, onValueChange = { input = it }, enabled = editable,
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(L.common.apiKey) },
                    placeholder = { if (state.saved) Text("••••••••") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
                )
            }
            val valid = input.trim().let { it.isNotEmpty() && it.length <= 512 && it.all { c -> c.code in 33..126 } }
            if (state.saved) {
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.replace) {
                    Button(enabled = editable && valid, onClick = { confirm = ProviderAction.REPLACE }) { Text(L.agyProvider.replace) }
                }
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.remove) {
                    TextButton(enabled = editable, onClick = { confirm = ProviderAction.DELETE }) {
                        Text(L.agyProvider.remove, color = MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.save) {
                    Button(enabled = editable && valid, onClick = { save() }) { Text(L.agyProvider.save) }
                }
            }
            SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.create) {
                TextButton(onClick = { uri.openUri("https://aistudio.google.com/apikey") }) { Text(L.agyProvider.create) }
            }
        }
        if (state.enabled && !state.pending) {
            val models = backend.availableModels.homeValue()
            val fetching = backend.isRefreshingModels.homeValue()
            AgentCard {
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.models) {
                    Text(L.agyProvider.models, style = MaterialTheme.typography.titleMedium)
                }
                if (fetching) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (models.isEmpty()) Text(L.agyProvider.empty)
                models.map { it.displayName }.distinct().forEach { Text(it) }
                SearchableSetting(SettingsSection.AGY_PROVIDER, L.agyProvider.refresh) {
                    TextButton(enabled = !fetching && editable, onClick = { backend.refreshQuotas(force = true) }) {
                        Text(L.agyProvider.refresh)
                    }
                }
            }
        }
    }
    confirm?.let { action ->
        val deleting = action == ProviderAction.DELETE
        val replace = action == ProviderAction.REPLACE
        val restart = state.enabled || (!deleting && !replace)
        val title = when (action) {
            ProviderAction.ENABLE -> L.agyProvider.gemini
            ProviderAction.ACCOUNT -> L.agyProvider.account
            ProviderAction.DELETE -> L.agyProvider.remove
            ProviderAction.REPLACE -> L.agyProvider.replace
            ProviderAction.RETRY -> L.agyProvider.restart
        }
        AlertDialog(onDismissRequest = { confirm = null }, title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (deleting) Text(L.agyProvider.deleteWarning)
                    if (replace) Text(L.agyProvider.replaceWarning)
                    if (deleting && state.enabled) Text(L.agyProvider.deleteActive)
                    if (action == ProviderAction.ENABLE) Text(L.agyProvider.billing)
                    if (restart) Text(L.agyProvider.restartWarning)
                }
            },
            confirmButton = {
                Button(enabled = editable, onClick = {
                    confirm = null
                    when (action) {
                        ProviderAction.ENABLE -> AgyProvider.select(true)
                        ProviderAction.ACCOUNT -> AgyProvider.select(false)
                        ProviderAction.REPLACE -> save()
                        ProviderAction.DELETE -> { input = ""; AgyProvider.delete() }
                        ProviderAction.RETRY -> AgyProvider.retry()
                    }
                }) { Text(if (restart) L.agyProvider.restart else title) }
            }, dismissButton = { TextButton(onClick = { confirm = null }) { Text(L.common.cancel) } })
    }
}
