package ai.antigem.ui.settings

import ai.antigem.ui.components.AppDropdownMenu
import ai.antigem.ui.settings.components.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.itemsIndexed
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ai.antigem.data.remote.CustomSlashCommand
import ai.antigem.data.remote.CustomSlashCommands
import ai.antigem.ui.browser.BrowserExtensionManager
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting

@Composable
fun CustomSlashCommandsScreen() {
    val context = LocalContext.current
    val ready = LocalSettingsReady.current
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (ready) {
            CustomSlashCommands.init(context)
            loaded = true
        }
    }
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by rememberSaveable { mutableStateOf(target in setOf("common.name",
        "settings.customSlashCommands.descriptionShownInTheList", "settings.customSlashCommands.expandsTo",
        "settings.customSlashCommands.plugin", "settings.customSlashCommands.skill")) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var restore by rememberSaveable { mutableStateOf(false) }
    val commands = CustomSlashCommands.commands
    SettingsList {
        item("actions") {
            SettingsCardRow {
                TextButton({ creating = true }, Modifier.searchableSetting(SettingsSection.SLASH_COMMANDS,
                    L.settings.customSlashCommands.addCommand, hint = L.settings.customSlashCommands.createYourOwnCommandsForChat,
                    keywords = "new custom shortcut").fillMaxWidth(), enabled = loaded) { Text(L.settings.customSlashCommands.addCommand) }
                SettingsRule()
                TextButton({ restore = true }, Modifier.searchableSetting(SettingsSection.SLASH_COMMANDS,
                    L.settings.customSlashCommands.restoreDefaults, keywords = "reset built in commands").fillMaxWidth(),
                    enabled = loaded) { Text(L.settings.customSlashCommands.restoreDefaults) }
            }
            Spacer(Modifier.height(SettingsGap))
        }
        if (commands.isEmpty()) item("empty") {
            SettingsCardRow { Text(if (loaded) L.settings.customSlashCommands.noCustomCommandsYet else L.common.loading, Modifier.padding(16.dp)) }
        }
        itemsIndexed(commands, key = { _, command -> "/" + command.name }) { i, command ->
            SettingsCardRow(i, commands.size) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("/${command.name}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace)
                        Text(if (CustomSlashCommands.isDefault(command.name)) L.common.builtIn else L.settings.extensions.personal, style = MaterialTheme.typography.labelSmall)
                    }
                    Text(command.description.ifBlank { command.expansion }, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (command.pluginId.isNotBlank()) Text(listOf(command.pluginId, command.skill).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall)
                    SettingsActions(Modifier.fillMaxWidth(), Arrangement.End) {
                        TextButton({ editing = command.name }) { Text(L.common.edit) }
                        TextButton({ deleting = command.name }) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    if (!LocalSettingsPresented.current || !loaded) return
    if (restore) AlertDialog(onDismissRequest = { restore = false }, title = { Text(L.settings.customSlashCommands.restoreDefaults) },
        text = { Text(L.settings.alpha.restore) },
        confirmButton = { TextButton({ restore = false; CustomSlashCommands.restoreDefaults() }) { Text(L.settings.customSlashCommands.restoreDefaults) } },
        dismissButton = { TextButton({ restore = false }) { Text(L.common.cancel) } })
    val edit = commands.firstOrNull { it.name == editing }
    if (creating || edit != null) CustomSlashCommandDialog(edit) { creating = false; editing = null }
    deleting?.let { name -> AlertDialog(
        onDismissRequest = { deleting = null }, title = { Text(L.settings.alpha.commandDelete(name)) },
        confirmButton = { TextButton({ CustomSlashCommands.delete(name); deleting = null }) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ deleting = null }) { Text(L.common.cancel) } }
    ) }
}

@Composable
private fun CustomSlashCommandDialog(initial: CustomSlashCommand?, onDismiss: () -> Unit) {
    var name by rememberSaveable(initial?.name) { mutableStateOf(initial?.name.orEmpty()) }
    var description by rememberSaveable(initial?.name) { mutableStateOf(initial?.description.orEmpty()) }
    var expansion by rememberSaveable(initial?.name) { mutableStateOf(initial?.expansion.orEmpty()) }
    var pluginId by rememberSaveable(initial?.name) { mutableStateOf(initial?.pluginId.orEmpty()) }
    var skill by rememberSaveable(initial?.name) { mutableStateOf(initial?.skill.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { BrowserExtensionManager.instance.loadExtensions() }
    val plugins = BrowserExtensionManager.instance.extensions.filter { it.isEnabled || it.id == pluginId }
    val plugin = plugins.firstOrNull { it.id == pluginId }
    val skills = plugin?.skills.orEmpty()

    ai.antigem.ui.settings.search.searchDependency(plugin == null || skills.isEmpty(),
        "settings.customSlashCommands.plugin", L.settings.customSlashCommands.plugin) {
        it == "settings.customSlashCommands.skill"
    }
    val dismiss = toolDismiss(
        CustomSlashCommand(name, description, expansion, pluginId, skill) != (initial ?: CustomSlashCommand("")),
        close = onDismiss
    )
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (initial == null) L.settings.customSlashCommands.newSlashCommand else L.settings.customSlashCommands.editName(initial.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.SLASH_COMMANDS, L.common.name), value = name, onValueChange = { name = it.removePrefix("/").trim() }, label = { Text(L.common.name) }, prefix = { Text("/") }, singleLine = true)
                OutlinedTextField(modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.SLASH_COMMANDS, L.settings.customSlashCommands.descriptionShownInTheList), value = description, onValueChange = { description = it }, label = { Text(L.settings.customSlashCommands.descriptionShownInTheList) }, singleLine = true)
                OutlinedTextField(modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.SLASH_COMMANDS, L.settings.customSlashCommands.expandsTo), value = expansion, onValueChange = { expansion = it }, label = { Text(L.settings.customSlashCommands.expandsTo) },
                    placeholder = { Text(L.settings.customSlashCommands.eGReviewArgumentsForBugs) }, minLines = 4, maxLines = 10)
                Text(L.settings.customSlashCommands.useArgumentsInTheExpansionTo, style = MaterialTheme.typography.bodySmall)
                SettingsGroupLabel(L.settings.alpha.preview)
                val args = L.settings.alpha.exampleFile
                val template = expansion.trim()
                Text("/" + name + " " + args, fontFamily = FontFamily.Monospace)
                if (template.isNotBlank() || pluginId.isNotBlank()) Text(
                    ai.antigem.data.remote.PromptExpansion.commandPreview(template, args),
                    style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
                if (plugin != null) Text(listOf(plugin.name, skill).filter { it.isNotBlank() }.joinToString(" · "))
                SettingsRule(0.dp)
                SearchableSetting(SettingsSection.SLASH_COMMANDS, L.settings.customSlashCommands.plugin) {
                    Choice(L.settings.customSlashCommands.plugin, plugin?.let { "${it.folderName} (${it.name})" } ?: pluginId.ifBlank { L.settings.customSlashCommands.none },
                        listOf("" to L.settings.customSlashCommands.none) + plugins.map { it.id to "${it.folderName} (${it.name})" }) { pluginId = it; skill = "" }
                }
                if (plugin != null && skills.isNotEmpty()) SearchableSetting(SettingsSection.SLASH_COMMANDS, L.settings.customSlashCommands.skill) {
                    Choice(L.settings.customSlashCommands.skill, skill.ifBlank { L.settings.customSlashCommands.noneWholePlugin },
                    listOf("" to L.settings.customSlashCommands.noneWholePlugin) + skills.map { it.name to it.name }) { skill = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = {
            runCatching { CustomSlashCommands.save(CustomSlashCommand(name, description.trim(), expansion.trim(), pluginId, skill), initial?.name) }
                .onSuccess { onDismiss() }.onFailure { error = it.message }
        }) { Text(L.common.save) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(L.common.cancel) } }
    )
}

@Composable
private fun Choice(label: String, current: String, options: List<Pair<String, String>>, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            TextButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(current, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (value, text) -> DropdownMenuItem(text = { Text(text) }, trailingIcon = { RadioButton(current == text, null) }, onClick = { onPick(value); open = false }) }
            }
        }
    }
}
