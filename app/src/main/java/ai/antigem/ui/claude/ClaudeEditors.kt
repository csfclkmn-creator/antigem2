package ai.antigem.ui.claude

import ai.antigem.i18n.L
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.agents.AgentEditGuard
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

@Composable
private fun DiscardEdits(cancel: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = cancel,
        title = { Text(L.settings.agents.unsaved) }, text = { Text(L.settings.agents.discard) },
        confirmButton = { TextButton(onClick = cancel) { Text(L.settings.serversSettings.keepEditing) } },
        dismissButton = { TextButton(onClick = confirm) { Text(L.settings.serversSettings.discardChanges) } })
}

@Composable
private fun SectionTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant)

// ======================================================================== Memory

@Composable
internal fun MemoryPage(deps: ClaudeSettingsDeps) {
    val editor = remember(deps.config) { deps.config.Instructions() }
    val memory by editor.memory.collectAsState()
    val auto by editor.autoMemory.collectAsState()
    // the project Claude chats run in: the open project, otherwise the bridge's default workspace
    val cwd = rememberSaveable { ai.antigem.data.daemon.IdeDaemonManager.activeProject.value?.path
        ?.removePrefix("file://").orEmpty() }.takeIf { it.isNotBlank() }
    val projectName = cwd?.trimEnd('/')?.substringAfterLast('/')?.ifBlank { null } ?: L.claude.settings.defaultWorkspace
    var scope by rememberSaveable { mutableStateOf("user") }
    var text by remember { mutableStateOf("") }
    var openNote by remember { mutableStateOf<String?>(null) }
    var noteToDelete by remember { mutableStateOf<String?>(null) }
    val dirty = memory?.let { it.success && text != it.content } == true
    AgentEditGuard(dirty) { text = memory?.content.orEmpty() }
    var switchTo by remember { mutableStateOf<String?>(null) }
    fun changeScope(next: String) {
        if (next == scope) return
        if (dirty) switchTo = next else { scope = next; editor.loadMemory(next, if (next == "project") cwd else null) }
    }
    switchTo?.let { next ->
        DiscardEdits({ switchTo = null }) { switchTo = null; text = memory?.content.orEmpty(); scope = next; editor.loadMemory(next, if (next == "project") cwd else null) }
    }
    var started by remember { mutableStateOf(false) }
    if (LocalSettingsReady.current && !started) LaunchedEffect(editor) {
        started = true
        editor.loadMemory(scope, if (scope == "project") cwd else null)
    }
    LaunchedEffect(memory) { memory?.let { text = it.content } }
    if (LocalSettingsReady.current && auto == null) LaunchedEffect(editor) { editor.loadAutoMemory(cwd) }
    cwd?.let { Hint(it) }

    // ---- CLAUDE.md
    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.claude.settings.instructionsClaudeMd, hint = L.claude.settings.rulesClaudeFollowsInEveryChat,
        keywords = "rules prompt project", page = "MEMORY"
    )) {
        SectionTitle(L.claude.settings.instructionsClaudeMd)
        Hint(L.claude.settings.rulesClaudeFollowsInEveryChat)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ControlChip(L.common.allProjects, highlighted = scope == "user", color = if (scope == "user") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), onClick = { changeScope("user") })
            ControlChip(projectName, highlighted = scope == "project", color = if (scope == "project") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), onClick = { changeScope("project") })
        }
        Spacer(Modifier.height(8.dp))
        val m = memory
        if (m == null) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
        } else if (!m.success) {
            Text(m.error ?: L.common.failed, color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { editor.loadMemory(scope, if (scope == "project") cwd else null) }) { Text(L.common.retry) }
        } else {
            Hint(
                (if (scope == "user") L.claude.settings.usedInEveryProject else L.claude.settings.usedOnlyInProjectname(projectName)) +
                    m.path + if (!m.exists) L.claude.settings.createdWhenYouSave else ""
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                placeholder = { Text(L.settings.targets.instructions) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp)
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { editor.saveMemory(scope, if (scope == "project") cwd else null, text) },
                enabled = text != m.content,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) { Text(L.common.save) }
        }
    }

    ClaudeCard(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.agents.notes, page = "MEMORY")) {
        SectionTitle(L.settings.agents.notes)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle(L.claude.settings.claudesMemoryProjectname(projectName))
                Hint(L.claude.settings.notesClaudeSavedByItselfWhile)
            }
            IconButton(onClick = { editor.loadAutoMemory(cwd) }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
        }
        val a = auto
        when {
            a == null -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
            a.error != null -> Text(a.error, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
            a.files.isEmpty() -> Hint(L.claude.settings.noNotesYetAskClaudeTo)
            else -> {
                Hint(a.dir)
                a.files.forEach { f ->
                    val open = openNote == f.name
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { openNote = if (open) null else f.name },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(f.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                            Hint(java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(f.modified)))
                        }
                        IconButton(onClick = { noteToDelete = f.name }) { Icon(Icons.Outlined.Delete, L.common.delete, tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)) }
                    }
                    if (open) {
                        Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f), modifier = Modifier.fillMaxWidth()) {
                            Text(f.content, fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
                        }
                    }
                }
            }
        }
    }

    noteToDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { noteToDelete = null },
            title = { Text(L.settings.language.deleteTitle(name), fontWeight = FontWeight.Bold) },
            text = { Text(L.claude.settings.claudeForgetsWhatThisNoteSays, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = {
                    editor.deleteAutoMemory(cwd, name)
                    noteToDelete = null
                }) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { noteToDelete = null }) { Text(L.common.cancel) } }
        )
    }
}

private val prettyJson = Json { prettyPrint = true }

@Composable
internal fun AdvancedPage(deps: ClaudeSettingsDeps) {
    val settings by deps.config.settings.collectAsState()
    val path by deps.config.settingsPath.collectAsState()
    val error by deps.config.settingsError.collectAsState()
    // The file can contain credentials. Keep the editor entirely in memory.
    var original by remember { mutableStateOf<JsonObject?>(null) }
    var text by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmReload by remember { mutableStateOf(false) }
    val formatted = remember(original) { original?.let { prettyJson.encodeToString(JsonObject.serializer(), it) }.orEmpty() }
    val dirty = text != formatted
    fun accept(value: JsonObject?) {
        original = value
        text = value?.let { prettyJson.encodeToString(JsonObject.serializer(), it) }.orEmpty()
        problem = null
    }
    fun reload() {
        accept(settings)
        deps.config.loadSettings()
    }
    AgentEditGuard(dirty) { accept(settings) }
    if (LocalSettingsReady.current) LaunchedEffect(deps.config) { deps.config.loadSettings() }
    LaunchedEffect(settings) { if (!dirty && !saving) accept(settings) }
    if (confirmReload) DiscardEdits({ confirmReload = false }) { confirmReload = false; reload() }

    ClaudeCard(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.agents.json,
        hint = L.claude.settings.everyClaudeCodeSettingLivesHere, page = "ADVANCED")) {
        SectionTitle(L.settings.agents.json)
        Hint(L.claude.settings.everyClaudeCodeSettingLivesHere)
        if (path.isNotBlank()) Hint(path)
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (original != settings && dirty && !saving) Text(L.settings.agents.overwritten, color = MaterialTheme.colorScheme.error)
        OutlinedTextField(text, { text = it; problem = null },
            enabled = original != null && !saving,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp), isError = problem != null)
        problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = { if (dirty) confirmReload = true else reload() }, enabled = !saving,
            modifier = Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.reload, page = "ADVANCED")) {
            Text(L.common.reload)
        }
        Button(enabled = dirty && !saving && original == settings && error == null,
            modifier = Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.claude.settings.validateSave, page = "ADVANCED"),
            onClick = {
                val base = original ?: return@Button
                val value = runCatching { Json.parseToJsonElement(text) }.getOrElse {
                    problem = L.claude.settings.invalidJsonMessage(it.message)
                    return@Button
                }
                if (value !is JsonObject) {
                    problem = L.claude.settings.settingsJsonMustBeAJson
                    return@Button
                }
                saving = true
                deps.config.saveEditedSettings(base, value) { failure ->
                    saving = false
                    if (failure == null) accept(value) else problem = failure
                }
            }) { Text(if (saving) L.common.saving else L.claude.settings.validateSave) }
    }
}
