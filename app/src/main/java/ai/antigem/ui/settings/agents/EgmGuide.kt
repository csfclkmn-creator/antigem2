package ai.antigem.ui.settings

import ai.antigem.data.egm.EgmManager
import ai.antigem.i18n.L
import ai.antigem.ui.settings.agents.AgentCard
import ai.antigem.ui.settings.components.SettingsCardRow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Use the real prompt builder with synthetic arguments. This never executes a slash command. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EgmCommandPreview(state: EgmManager.State) {
    var command by rememberSaveable { mutableStateOf(EgmManager.Command.FULL) }
    var jarvis by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    AgentCard {
        TextButton(onClick = { expanded = !expanded }) {
            Text(L.settings.agents.commandPreview)
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
        }
        if (expanded) {
            Text(L.settings.agents.sharedTemplate, style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!jarvis, { jarvis = false }, { Text(L.settings.egm.normalChats) })
                FilterChip(jarvis, { jarvis = true }, { Text(L.settings.egm.jarvisChats) })
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EgmManager.Command.entries.forEach { option ->
                    FilterChip(command == option, { command = option }, { Text("/" + option.token) },
                        enabled = EgmManager.available(option, state))
                }
            }
            if (EgmManager.available(command, state)) {
                val args = if (command == EgmManager.Command.REVIEW) "docs/sync-design.md" else L.settings.agents.sampleTask
                val settings by EgmManager.settings.collectAsState()
                val prompt = remember(command, jarvis, args, settings, state.version) { EgmManager.expansion(command, args, jarvis) }
                SelectionContainer { Text(prompt, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
            } else Text(L.settings.agents.off)
        }
    }
}

/** How to use the commands: which one when, an example of each, normal chat vs Jarvis chat, a run's course, tips. Folds up. */
@Composable
internal fun EgmGuideCard(artifactDir: String, liteNote: String?) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    SettingsCardRow() {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Outlined.MenuBook, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text(L.settings.egm.howToUseEgm, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) L.settings.egm.hideTheGuide else L.settings.egm.showTheGuide)
            }
            if (!open) {
                Hint(L.settings.egm.whichCommandToUseWhenWith)
                return@Column
            }

            EgmGuideHeading(L.settings.egm.whichCommand)
            EgmGuideCommand(
                "/egm <${EgmManager.Command.FULL.argumentHint}>",
                L.settings.egm.forANewFeatureOrA,
                L.settings.egm.n1TheAgentAsksYouQuestions,
                L.settings.agents.exampleFull
            )
            EgmGuideCommand(
                "/egm-lite <${EgmManager.Command.LITE.argumentHint}>",
                L.settings.egm.forSmallChangesABugFix,
                L.settings.egm.n1TheAgentFirstPointsOut,
                L.settings.agents.exampleLite,
                note = liteNote
            )
            EgmGuideCommand(
                "/egm-review <${EgmManager.Command.REVIEW.argumentHint}>",
                L.settings.egm.whenAPlanOrDesignDocument,
                L.settings.egm.theReviewersCheckTheDocumentAnd,
                "/egm-review docs/sync-design.md"
            )

            EgmGuideHeading(L.settings.egm.normalChatOrJarvisChat)
            Hint(L.settings.egm.normalChatClaudeCodeCodexThe)
            Hint(L.settings.egm.jarvisChatJarvisTabAJarvis)

            EgmGuideHeading(L.settings.egm.duringARun)
            Hint(
                L.settings.egm.answerTheAgentsQuestionsItAsks(artifactDir)
            )

            EgmGuideHeading(L.settings.egm.tips)
            Hint(
                L.settings.egm.startWithQuickOrStandardReviewers
            )
        }
    }
}

@Composable
private fun EgmGuideHeading(text: String) {
    Text(text, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun EgmGuideCommand(command: String, whenToUse: String, steps: String, example: String, note: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(command, fontFamily = FontFamily.Monospace, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        note?.let { Text(it, fontSize = 11.5.sp, color = Amber) }
        Hint(whenToUse)
        Hint(steps)
        Text(L.settings.egm.example, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        Mono(example)
    }
}

