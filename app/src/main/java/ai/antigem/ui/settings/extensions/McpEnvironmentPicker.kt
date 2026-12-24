package ai.antigem.ui.settings

import ai.antigem.data.local.LaunchEnvironment
import ai.antigem.data.local.LaunchEnvironment.Entry
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.ui.settings.agents.EnvironmentRestartNotice
import ai.antigem.ui.settings.agents.environmentScopes
import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.ui.settings.components.SettingsRule
import ai.antigem.ui.settings.components.SettingsSwitch
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

private fun localTarget() = !AuthPreferences.isRemoteEndpoint() && AuthPreferences.pcOverride == null

@Composable
internal fun McpEnvironmentPicker(
    agent: AgentKind, text: String, modifier: Modifier, endpoint: String? = null, raw: Boolean = false,
    update: (String) -> Unit
) {
    var open by remember(text, endpoint, raw) { mutableStateOf(false) }
    var pending by remember(text, endpoint, raw) { mutableStateOf<Entry?>(null) }
    TextButton(onClick = { open = true }, modifier = modifier) {
        Icon(Icons.Outlined.Add, null)
        Spacer(Modifier.width(6.dp))
        Text(L.settings.environment.pick)
    }
    if (localTarget() && text.isNotBlank()) {
        if (!raw && endpoint == null) EnvironmentRestartNotice(mcp = true)
        else Text(L.settings.environment.restartMcp, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!open) return

    val entries by LaunchEnvironment.entries.collectAsState()
    val scopes = environmentScopes()
    val local = localTarget()
    fun close() { pending = null; open = false }
    val draft = remember(text, endpoint, raw) { McpVariableDraft.parse(text, endpoint, raw) }
    if (draft == null) {
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text(L.settings.environment.pick) },
            text = { Text(L.settings.environment.invalidJson) },
            confirmButton = { TextButton(onClick = { close() }) { Text(L.common.close) } }
        )
        return
    }
    fun insert(entry: Entry, header: String? = null, bearer: Boolean = false, replace: Boolean = false) {
        if (localTarget() && entry in LaunchEnvironment.entries.value) {
            draft.insert(entry, header, bearer, replace)?.let(update)
        }
        close()
    }
    val selected = pending
    if (selected != null) {
        ConfirmVariableCopy(
            draft, selected, scopes.first { it.first == selected.scope }.second, agent,
            enabled = local && selected in entries, back = { pending = null }
        ) { header, bearer, replace -> insert(selected, header, bearer, replace) }
        return
    }

    AlertDialog(
        onDismissRequest = { close() },
        title = { Text(L.settings.environment.pick) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val scheme = MaterialTheme.colorScheme
                when {
                    LaunchEnvironment.unavailable -> Text(L.settings.environment.unavailable, color = scheme.error)
                    entries.isEmpty() -> Text(L.settings.environment.none)
                    else -> {
                        Text(if (local) L.settings.environment.copyHint else L.settings.environment.remoteHint,
                            style = MaterialTheme.typography.bodyMedium)
                        if (raw && local) Text(
                            if (draft.headers) L.settings.environment.rawHeaders else L.settings.environment.rawEnv,
                            modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall
                        )
                        if (entries.any { it.privateValue }) {
                            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp))
                                Text(L.settings.environment.privateHint, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        val ordered = scopes.sortedBy { (id, _) -> when (id) {
                            agent.name -> 0
                            LaunchEnvironment.GLOBAL -> 1
                            else -> 2
                        } }
                        for ((id, label) in ordered) {
                            val group = entries.filter { it.scope == id }
                            if (group.isEmpty()) continue
                            Text(label, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.labelLarge, color = scheme.primary)
                            group.forEachIndexed { index, entry ->
                                if (index > 0) SettingsRule(0.dp)
                                val reason = when {
                                    entry.privateValue -> L.settings.environment.hide
                                    draft.headers && entry.publicValue?.any { it.isISOControl() } == true ->
                                        L.settings.environment.invalidHeaderValue
                                    entry.publicValue?.let { it != it.trim() } == true -> L.settings.environment.whitespace
                                    else -> null
                                }
                                val enabled = local && reason == null
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button) {
                                        if (draft.headers || draft.contains(entry.name) ||
                                            (id != LaunchEnvironment.GLOBAL && id != agent.name)) pending = entry
                                        else insert(entry)
                                    }.heightIn(min = 48.dp).padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.name, fontFamily = FontFamily.Monospace,
                                            color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
                                        if (reason != null) Text(reason, style = MaterialTheme.typography.bodySmall,
                                            color = scheme.onSurfaceVariant)
                                    }
                                    if (entry.privateValue) Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp))
                                    else if (enabled) Icon(Icons.Outlined.Add, null, tint = scheme.primary)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { close() }) { Text(L.common.close) } }
    )
}

@Composable
private fun ConfirmVariableCopy(
    draft: McpVariableDraft, entry: Entry, source: String, agent: AgentKind, enabled: Boolean,
    back: () -> Unit, apply: (String?, Boolean, Boolean) -> Unit
) {
    val suggestions = remember(draft) {
        (listOf("Authorization", "X-API-Key") + draft.names.filter(::validMcpHeader)).distinctBy { it.lowercase() }
    }
    var name by remember { mutableStateOf("Authorization") }
    var bearer by remember { mutableStateOf(true) }
    val header = if (draft.headers) name.trim() else null
    val valid = header == null || validMcpHeader(header)
    val replacing = valid && draft.contains(header ?: entry.name)
    val crossing = entry.scope != LaunchEnvironment.GLOBAL && entry.scope != agent.name
    AlertDialog(
        onDismissRequest = back,
        title = { Text(if (draft.headers) L.settings.environment.headerTitle else if (crossing)
            L.settings.environment.copyTitle else L.settings.environment.replaceTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (crossing) {
                    Text(L.settings.environment.copyBody(entry.name, source, agent.settingsSection.title))
                } else {
                    Text(entry.name, fontFamily = FontFamily.Monospace)
                }
                if (header != null) {
                    val host = remember(draft) {
                        runCatching { java.net.URI(draft.endpoint.orEmpty().trim()).host }.getOrNull()
                    }
                    Text(if (host.isNullOrBlank()) L.settings.environment.headerWarning
                        else L.settings.environment.headerHost(host), style = MaterialTheme.typography.bodySmall)
                    SettingsActions {
                        for (suggestion in suggestions) {
                            FilterChip(selected = header.equals(suggestion, true), onClick = { name = suggestion },
                                label = { Text(suggestion) })
                        }
                    }
                    OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth().headerNameTarget(agent),
                        singleLine = true,
                        label = { Text(L.settings.environment.headerName) }, isError = !valid)
                    if (!valid) Text(L.settings.environment.invalidHeader, color = MaterialTheme.colorScheme.error)
                    if (header.equals("Authorization", true)) {
                        Box(Modifier.bearerTarget(agent)) {
                            SettingsSwitch(L.settings.environment.bearer, bearer, { bearer = it }, compact = true)
                        }
                    }
                }
                if (replacing) Text(L.settings.environment.replaceHint(header ?: entry.name),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(enabled = enabled && valid, onClick = { apply(header, bearer, replacing) }) {
                Text(if (replacing) L.common.replace else L.settings.environment.copyAction)
            }
        },
        dismissButton = { TextButton(onClick = back) { Text(L.common.back) } }
    )
}

private fun Modifier.headerNameTarget(agent: AgentKind): Modifier = when (agent) {
    AgentKind.AGY -> searchableSetting(SettingsSection.MCP, L.settings.environment.headerName, hint = L.settings.environment.pickHint)
    AgentKind.CLAUDE -> searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.environment.headerName, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.OPENCODE -> searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.environment.headerName, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.CODEX -> searchableSetting(SettingsSection.CODEX_PAGE, L.settings.environment.headerName, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.DSH -> searchableSetting(SettingsSection.DSH_PAGE, L.settings.environment.headerName, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.LOCAL -> this
}

private fun Modifier.bearerTarget(agent: AgentKind): Modifier = when (agent) {
    AgentKind.AGY -> searchableSetting(SettingsSection.MCP, L.settings.environment.bearer, hint = L.settings.environment.pickHint)
    AgentKind.CLAUDE -> searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.environment.bearer, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.OPENCODE -> searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.environment.bearer, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.CODEX -> searchableSetting(SettingsSection.CODEX_PAGE, L.settings.environment.bearer, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.DSH -> searchableSetting(SettingsSection.DSH_PAGE, L.settings.environment.bearer, hint = L.settings.environment.pickHint, page = "MCP")
    AgentKind.LOCAL -> this
}
