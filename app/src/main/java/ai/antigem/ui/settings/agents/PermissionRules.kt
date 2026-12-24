package ai.antigem.ui.settings.agents

import ai.antigem.data.remote.AgyHubClient
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun PermissionRules(
    settings: AgyHubClient.GlobalUserSettings,
    add: (String, String, String) -> Unit,
    change: (String, String) -> Unit,
    remove: (String) -> Unit
) {
    val grants = settings.globalPermissionGrants
    val rules = remember(grants) {
        buildList<PermissionGrantRule> {
            grants.allow.forEach { this.add(PermissionGrantRule.parse(it, "ALLOW")) }
            grants.deny.forEach { this.add(PermissionGrantRule.parse(it, "DENY")) }
            grants.ask.forEach { this.add(PermissionGrantRule.parse(it, "ASK")) }
        }
    }
    var filter by rememberSaveable { mutableStateOf("ALL") }
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<PermissionGrantRule?>(null) }
    val options = listOf("ALL" to L.settings.agents.all, "command" to L.common.command,
        "mcp" to L.settings.dialog.mcpTool, "read_file" to L.settings.dialog.readFile, "write_file" to L.settings.dialog.writeFile)
    val decisions = listOf("ALLOW" to L.common.allow, "ASK" to L.settings.agents.ask, "DENY" to L.settings.agents.deny)
    SearchableSetting(SettingsSection.AGY_RULES, L.settings.dialog.granularPermissionGrants,
        hint = L.settings.dialog.explicitAllowDenyAndAskRules, keywords = "allow deny ask rules add") {
        AgentCard {
            Text(L.settings.dialog.granularPermissionGrants, style = MaterialTheme.typography.titleMedium)
            Text(L.settings.dialog.explicitAllowDenyAndAskRules, style = MaterialTheme.typography.bodySmall)
            SearchableSetting(SettingsSection.AGY_RULES, L.settings.dialog.addRule) {
                TextButton(onClick = { adding = true }) { Text(L.settings.dialog.addRule) }
            }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.AGY_RULES, L.settings.agents.filter) {
            SettingsChoice(L.settings.agents.filter, filter, options) { filter = it }
        }
    }
    val shown = rules.filter { filter == "ALL" || it.action.equals(filter, ignoreCase = true) }
    if (shown.isEmpty()) AgentCard {
        Text(if (rules.isEmpty()) L.settings.dialog.noCustomPermissionRulesConfigured else L.settings.dialog.noRulesMatchTheSelectedFilter)
        if (rules.isEmpty()) Text(L.settings.dialog.toolsAndFileAccessesWillUse)
    }
    shown.forEach { rule ->
        SettingsCardRow {
            Column(Modifier.padding(16.dp)) {
                Text(rule.actionLabel, style = MaterialTheme.typography.titleMedium)
                Text(rule.pattern, fontFamily = FontFamily.Monospace)
            }
            SettingsChoice(L.settings.agents.decision, rule.decision, decisions) {
                if (it != rule.decision) change(rule.rawString, it)
            }
            TextButton(onClick = { removing = rule }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(L.settings.dialog.deleteRule, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (adding) AddPermissionRuleDialog(onDismiss = { adding = false }, onAdd = { action, pattern, decision ->
        adding = false
        add(action, pattern, decision)
    })
    removing?.let { rule ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text(L.settings.dialog.deleteRule) },
            text = { Text(L.settings.agents.confirmRule(rule.rawString)) },
            confirmButton = {
                TextButton(enabled = rule in rules, onClick = { removing = null; remove(rule.rawString) }) { Text(L.common.delete) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(L.common.cancel) } })
    }
}

private data class PermissionGrantRule(
    val action: String,
    val pattern: String,
    val decision: String,
    val rawString: String
) {
    val actionLabel: String
        get() = when (action.lowercase()) {
            "command" -> L.common.command
            "mcp" -> L.settings.dialog.mcpTool
            "read_file" -> L.settings.dialog.readFile
            "write_file" -> L.settings.dialog.writeFile
            else -> action
        }

    companion object {
        fun parse(raw: String, decision: String): PermissionGrantRule {
            val parenStart = raw.indexOf('(')
            val parenEnd = raw.lastIndexOf(')')
            if (parenStart != -1 && parenEnd > parenStart) {
                val action = raw.substring(0, parenStart).trim()
                val pattern = raw.substring(parenStart + 1, parenEnd).trim()
                return PermissionGrantRule(action, pattern, decision.uppercase(), raw)
            }
            return PermissionGrantRule("command", raw, decision.uppercase(), raw)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPermissionRuleDialog(
    onDismiss: () -> Unit,
    onAdd: (action: String, pattern: String, decision: String) -> Unit
) {
    var selectedAction by rememberSaveable { mutableStateOf("command") }
    var patternText by rememberSaveable { mutableStateOf("") }
    var selectedDecision by rememberSaveable { mutableStateOf("ALLOW") }

    val closeEditor = rememberEditorClose(patternText.isNotBlank(), false, onDismiss)
    val quickTemplates = remember(selectedAction) {
        when (selectedAction) {
            "command" -> listOf("*", "npm*", "git*", "python3*", "cargo*", "rm*")
            "mcp" -> listOf("*", "local_tools/*", "filesystem/*", "test_memory/*")
            "read_file" -> listOf("*", "/home/cat/.gemini", "/opt/*", "/tmp/*")
            "write_file" -> listOf("*", "/home/cat/extra/*", "/tmp/*")
            else -> listOf("*")
        }
    }

    val actionOptions = listOf(
        Triple("command", L.common.command, L.settings.dialog.terminalBashCommandPattern),
        Triple("mcp", L.settings.dialog.mcpTool, L.settings.dialog.mcpServerOrToolPattern),
        Triple("read_file", L.settings.dialog.readFile, L.settings.dialog.filesystemDirectoryOrFileReadPath),
        Triple("write_file", L.settings.dialog.writeFile, L.settings.dialog.filesystemDirectoryOrFileWritePath)
    )

    AlertDialog(
        onDismissRequest = closeEditor,
        title = {
            Text(text = L.settings.dialog.addPermissionGrantRule, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Step 1: Select Action
                Text(L.settings.dialog.n1OperationType, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    actionOptions.forEach { (key, label, desc) ->
                        val isSel = selectedAction == key
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .selectable(selected = isSel, role = Role.RadioButton) {
                                    selectedAction = key
                                    if (patternText.isBlank() || patternText == "*") {
                                        patternText = if (key == "mcp" || key == "command") "*" else ""
                                    }
                                },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            border = BorderStroke(
                                if (isSel) 1.5.dp else 1.dp,
                                if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = isSel,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    Text(desc, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // Step 2: Target Pattern
                Text(L.settings.dialog.n2TargetPattern, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                OutlinedTextField(
                    value = patternText,
                    onValueChange = { patternText = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = {
                        Text(
                            when (selectedAction) {
                                "command" -> L.settings.dialog.eGNpmGit
                                "mcp" -> L.settings.agents.ruleExample
                                "read_file" -> L.settings.dialog.eGHomeCatGemini
                                "write_file" -> L.settings.dialog.eGHomeCatExtra
                                else -> L.settings.dialog.eG
                            },
                            fontSize = 12.sp
                        )
                    },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(10.dp)
                )

                // Quick Templates
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quickTemplates.forEach { tpl ->
                        SuggestionChip(
                            onClick = { patternText = tpl },
                            label = { Text(tpl, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace) }
                        )
                    }
                }

                Text(L.settings.dialog.n3PolicyDecision, style = MaterialTheme.typography.titleSmall)
                listOf("ALLOW" to L.common.allow, "ASK" to L.settings.agents.ask,
                    "DENY" to L.settings.agents.deny).forEach { (key, label) ->
                    CheckedSetting(label, selectedDecision == key) { selectedDecision = key }
                }

                // Preview
                if (patternText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "${selectedAction}(${patternText.trim()}) → $selectedDecision",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(selectedAction, patternText.trim(), selectedDecision) },
                enabled = patternText.isNotBlank(),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(L.settings.dialog.saveRule, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = closeEditor) {
                Text(L.common.cancel)
            }
        }
    )
}
