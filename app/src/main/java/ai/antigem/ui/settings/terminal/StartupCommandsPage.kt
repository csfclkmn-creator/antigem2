package ai.antigem.ui.settings.terminal

import ai.antigem.data.local.StartupCommand
import ai.antigem.data.local.TerminalStartup
import ai.antigem.i18n.L
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.agents.rememberEditorClose
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.util.UUID

internal class StartupDraft(val original: StartupCommand? = null) {
    val id = original?.id ?: UUID.randomUUID().toString()
    var name by mutableStateOf(original?.title.orEmpty())
    var command by mutableStateOf(original?.command.orEmpty())
    var enabled by mutableStateOf(original?.enabled ?: true)
    private val initialDelay = (original?.delaySeconds ?: StartupCommand.DEFAULT_DELAY_SECONDS).toString()
    var delayText by mutableStateOf(initialDelay)
    val dirty get() = name != original?.title.orEmpty() || command != original?.command.orEmpty() ||
        enabled != (original?.enabled ?: true) || delayText != initialDelay
}

@Composable
internal fun StartupCommandsPage(editor: TerminalDraft, launch: () -> Unit, destination: @Composable () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { TerminalStartup.load(context) }
    val tasks by TerminalStartup.commands.collectAsState()
    ConnectionCard {
        SearchableSetting(SettingsSection.TERMINAL_STARTUP, L.settings.startup.whenOpened, hint = L.settings.startup.intro) {
            Text(L.settings.startup.whenOpened, style = MaterialTheme.typography.titleMedium)
        }
        Text(L.settings.startup.intro, style = MaterialTheme.typography.bodyMedium)
        destination()
        Text(L.settings.startup.target, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(
            onClick = { editor.startup = StartupDraft() },
            modifier = Modifier.searchableSetting(SettingsSection.TERMINAL_STARTUP, L.settings.startup.add,
                keywords = "autostart launch shell script omniroute ssh termux chroot")
                .searchTarget(SettingsSection.TERMINAL_STARTUP, L.settings.startup.name)
                .searchTarget(SettingsSection.TERMINAL_STARTUP, L.common.command)
                .searchTarget(SettingsSection.TERMINAL_STARTUP, L.settings.startup.delay, keywords = "delay seconds timer timeout")
                .searchTarget(SettingsSection.TERMINAL_STARTUP, L.settings.startup.enable)
        ) {
            Icon(Icons.Outlined.Add, null)
            Spacer(Modifier.width(6.dp))
            Text(L.settings.startup.add)
        }
    }
    if (tasks.isNotEmpty()) SettingsCardRow {
        tasks.forEachIndexed { index, item ->
            if (index > 0) SettingsRule()
            val timing = if (item.delaySeconds == 0) L.settings.startup.immediate
                else L.settings.startup.afterSeconds(item.delaySeconds)
            SettingsSwitch(item.title, item.enabled, { TerminalStartup.update(item, item.copy(enabled = it)) },
                hint = if (item.command == item.title) timing else "$timing\n${item.command}")
            TextButton(onClick = { editor.startup = StartupDraft(item) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(L.common.edit)
            }
        }
    }
    ConnectionCard {
        SearchableSetting(SettingsSection.TERMINAL_STARTUP, L.settings.startup.manage, hint = L.settings.startup.manageHint) {
            Text(L.settings.startup.manage, style = MaterialTheme.typography.titleSmall)
        }
        Text(L.settings.startup.manageHint, style = MaterialTheme.typography.bodyMedium)
        Text(L.settings.startup.tmux, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = launch, modifier = Modifier.searchableSetting(SettingsSection.TERMINAL_STARTUP,
            L.settings.dialog.launchTerminalNow)) { Text(L.settings.dialog.launchTerminalNow) }
    }
    if (LocalSettingsPresented.current) editor.startup?.let { draft ->
        key(draft) { StartupEditor(draft, tasks, destination) { editor.startup = null } }
    }
}

@Composable
private fun StartupEditor(
    draft: StartupDraft, tasks: List<StartupCommand>, destination: @Composable () -> Unit, dismiss: () -> Unit
) {
    val previous = draft.original
    var deleting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val close = rememberEditorClose(draft.dirty, false, dismiss)
    val line = draft.command.trim()
    val delaySeconds = draft.delayText.toIntOrNull()?.takeIf { it >= 0 }
    val entry = StartupCommand(draft.id, draft.name.trim().ifEmpty { line.substringBefore(' ').take(64) },
        line, draft.enabled, delaySeconds ?: StartupCommand.DEFAULT_DELAY_SECONDS)
    val duplicate = tasks.any { it.id != entry.id && it.command == line }
    val valid = entry.valid() && draft.command.none { it.isISOControl() }
    fun save(next: StartupCommand?) {
        if (TerminalStartup.update(previous, next)) dismiss() else failed = true
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (previous == null) L.settings.startup.add else L.settings.startup.edit) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                destination()
                Text(L.settings.startup.target, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    draft.command, { draft.command = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.TERMINAL_STARTUP, L.common.command,
                        hint = L.settings.startup.commandHint),
                    label = { Text(L.common.command) },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    placeholder = { Text(L.settings.startup.example) },
                    isError = duplicate || (draft.command.isNotEmpty() && !valid),
                    supportingText = {
                        Text(when {
                            duplicate -> L.settings.startup.duplicate
                            draft.command.isNotEmpty() && !valid -> L.settings.startup.bad
                            else -> L.settings.startup.commandHint
                        })
                    }
                )
                OutlinedTextField(
                    draft.name, { draft.name = it.filterNot(Char::isISOControl).take(64) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.TERMINAL_STARTUP, L.settings.startup.name),
                    label = { Text(L.settings.startup.name) }
                )
                OutlinedTextField(
                    draft.delayText, { draft.delayText = it }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.TERMINAL_STARTUP,
                        L.settings.startup.delay, hint = L.settings.startup.delayHint, keywords = "delay seconds timer timeout"),
                    label = { Text(L.settings.startup.delay) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = delaySeconds == null,
                    supportingText = {
                        Text(if (delaySeconds == null) L.settings.startup.invalidDelay else L.settings.startup.delayHint)
                    }
                )
                SearchableSetting(SettingsSection.TERMINAL_STARTUP, L.settings.startup.enable) {
                    SettingsSwitch(L.settings.startup.enable, draft.enabled, { draft.enabled = it })
                }
                if (failed) Text(L.settings.startup.changed, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = { save(entry) }, enabled = valid && delaySeconds != null && !duplicate && draft.dirty) {
                Text(L.common.save)
            }
        },
        dismissButton = {
            SettingsActions {
                if (previous != null) TextButton(onClick = { deleting = true }) {
                    Text(L.common.delete, color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = close) { Text(L.common.cancel) }
            }
        }
    )
    if (deleting && previous != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(L.settings.startup.deleteTitle) },
        text = { Text(L.settings.startup.deleteBody(previous.title)) },
        confirmButton = { TextButton(onClick = { deleting = false; save(null) }) {
            Text(L.common.delete, color = MaterialTheme.colorScheme.error)
        } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(L.common.cancel) } }
    )
}
