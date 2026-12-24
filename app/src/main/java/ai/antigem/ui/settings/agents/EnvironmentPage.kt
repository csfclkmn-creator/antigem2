package ai.antigem.ui.settings.agents

import ai.antigem.data.local.LaunchEnvironment
import ai.antigem.data.local.LaunchEnvironment.Entry
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.i18n.L
import ai.antigem.ui.components.LocalChatOverlays
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.settingsSection
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.launch

internal fun environmentScopes() = listOf(LaunchEnvironment.GLOBAL to L.settings.environment.globalScope) +
    LaunchEnvironment.agents.map { it.name to it.settingsSection.title }

@Composable
internal fun EnvironmentRestartNotice(mcp: Boolean = false) {
    val chroot = remember { ChrootManager.isActiveNow() }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (mcp) L.settings.environment.restartMcp else L.settings.environment.restart,
            style = MaterialTheme.typography.bodyMedium)
        Text(L.settings.environment.exitHint, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (chroot) Text(L.settings.environment.exitChroot, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun EnvironmentPage(open: (SettingsSection) -> Unit) {
    val entries by LaunchEnvironment.entries.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    val scopes = environmentScopes()
    AgentColumn {
        SettingsCardRow {
            SearchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.location, hint = L.settings.environment.intro) {
                SettingsGroupLabel(L.settings.environment.location)
            }
            Text(L.settings.environment.intro, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
            if (LaunchEnvironment.unavailable) {
                Text(L.settings.environment.unavailable, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
            } else {
                TextButton(
                    onClick = { selected = null; editing = true },
                    modifier = Modifier.padding(horizontal = 8.dp)
                        .searchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.add,
                            keywords = "env export global agent token secret api key")
                        .searchTarget(SettingsSection.ENVIRONMENT, L.settings.environment.scope, keywords = "global per agent")
                        .searchTarget(SettingsSection.ENVIRONMENT, L.settings.environment.name)
                        .searchTarget(SettingsSection.ENVIRONMENT, L.settings.environment.value)
                        .searchTarget(SettingsSection.ENVIRONMENT, L.settings.environment.hide, keywords = "encrypt secret password mask")
                ) {
                    Icon(Icons.Outlined.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text(L.settings.environment.add)
                }
            }
        }
        SearchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.restartTitle,
            hint = L.settings.environment.restart, keywords = "exit app reopen restart terminal server chroot") {
            AgentCard {
                Text(L.settings.environment.restartTitle, style = MaterialTheme.typography.titleSmall)
                EnvironmentRestartNotice()
            }
        }
        for ((id, label) in scopes) {
            val group = entries.filter { it.scope == id }
            if (group.isEmpty()) continue
            SettingsCardRow {
                SettingsGroupLabel(label)
                group.forEachIndexed { index, entry ->
                    if (index > 0) SettingsRule()
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = L.common.edit) {
                            selected = entry
                            editing = true
                        }.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(entry.name, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleSmall)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (entry.privateValue) Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp))
                                Text(entry.publicValue ?: L.settings.environment.hide, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Icon(Icons.Outlined.Edit, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.mcpNote, hint = L.settings.environment.mcpHelp) {
                SettingsGroupLabel(L.settings.environment.mcpNote)
            }
            Text(L.settings.environment.mcpHelp, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                style = MaterialTheme.typography.bodyMedium)
        }
        DirectoryLinks(SettingsSection.AGENT_TOOLS to Icons.Outlined.Hub, open = open)
    }
    if (editing) EnvironmentEditor(selected, entries, scopes) { editing = false; selected = null }
}

@Composable
private fun EnvironmentEditor(
    initial: Entry?, entries: List<Entry>, scopes: List<Pair<String, String>>, dismiss: () -> Unit
) {
    val originalScope = initial?.scope ?: LaunchEnvironment.GLOBAL
    val originalValue = initial?.publicValue.orEmpty()
    val originalPrivate = initial?.privateValue ?: true
    var scope by remember { mutableStateOf(originalScope) }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var value by remember { mutableStateOf(originalValue) }
    var hidden by remember { mutableStateOf(originalPrivate) }
    var deleting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val jobs = rememberCoroutineScope()
    val dirty = scope != originalScope || name != initial?.name.orEmpty() || value != originalValue || hidden != originalPrivate
    val close = rememberEditorClose(dirty, saving, dismiss)
    val conflict = entries.any { it !== initial && it.scope == scope && it.name == name }
    val validName = LaunchEnvironment.validName(name)
    val keep = hidden && initial?.privateValue == true && value.isEmpty()
    val validValue = keep || LaunchEnvironment.validValue(value)
    val overridesGlobal = scope != LaunchEnvironment.GLOBAL && entries.any {
        it !== initial && it.scope == LaunchEnvironment.GLOBAL && it.name == name
    }
    fun applyChange(delete: Boolean) {
        if (saving) return
        saving = true
        failed = false
        jobs.launch {
            val saved = LaunchEnvironment.change(initial, scope, name.takeUnless { delete }, value.takeUnless { keep }, hidden)
            saving = false
            if (saved) dismiss() else failed = true
        }
    }

    AlertDialog(
        onDismissRequest = close,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (initial == null) L.settings.environment.add else L.settings.environment.edit) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.scope, keywords = "global per agent") {
                    // Anchor the popup to this dialog's window. The Settings overlay is behind it.
                    CompositionLocalProvider(LocalChatOverlays provides null) {
                        SettingsChoice(L.settings.environment.scope, scope, scopes) { if (!saving) scope = it }
                    }
                }
                OutlinedTextField(
                    name, { name = it }, enabled = !saving, singleLine = true,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.name),
                    label = { Text(L.settings.environment.name) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    isError = conflict || name.isNotEmpty() && !validName,
                    supportingText = {
                        when {
                            conflict -> Text(L.settings.environment.duplicate)
                            !validName -> Text(L.settings.environment.badName)
                            overridesGlobal -> Text(L.settings.environment.overridesGlobal)
                            else -> Unit
                        }
                    }
                )
                OutlinedTextField(
                    value, { value = it }, enabled = !saving, singleLine = true,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.value),
                    label = { Text(if (initial?.privateValue == true) L.settings.environment.newValue else L.settings.environment.value) },
                    keyboardOptions = KeyboardOptions(keyboardType = if (hidden) KeyboardType.Password else KeyboardType.Text,
                        autoCorrectEnabled = false),
                    visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
                    isError = value.isNotEmpty() && !validValue,
                    supportingText = {
                        when {
                            value.isNotEmpty() && !validValue -> Text(L.settings.environment.badValue)
                            keep -> Text(L.settings.environment.keep)
                            value.isEmpty() && initial?.privateValue == true -> Text(L.settings.environment.enterAgain)
                            else -> Unit
                        }
                    }
                )
                SearchableSetting(SettingsSection.ENVIRONMENT, L.settings.environment.hide, hint = L.settings.environment.hideHint,
                    keywords = "encrypt secret password mask") {
                    SettingsSwitch(L.settings.environment.hide, hidden, { hidden = it }, enabled = !saving,
                        hint = if (hidden) L.settings.environment.hideHint else L.settings.environment.plain)
                }
                if (failed) Text(L.settings.environment.failed, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = { applyChange(false) }, enabled = dirty && !saving && validName && !conflict && validValue) {
                Text(if (saving) L.common.saving else L.common.save)
            }
        },
        dismissButton = {
            SettingsActions {
                if (initial != null) TextButton(onClick = { deleting = true }, enabled = !saving) {
                    Text(L.common.delete, color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = close, enabled = !saving) { Text(L.common.cancel) }
            }
        }
    )
    if (deleting && initial != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(L.settings.environment.deleteTitle) },
        text = { Text(L.settings.environment.deleteBody(initial.name, scopes.first { it.first == originalScope }.second)) },
        confirmButton = {
            TextButton(onClick = { deleting = false; applyChange(true) }) {
                Text(L.common.delete, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(L.common.cancel) } }
    )
}
