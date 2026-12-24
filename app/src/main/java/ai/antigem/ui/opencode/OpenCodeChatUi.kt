package ai.antigem.ui.opencode

import ai.antigem.ui.components.AgentControlMenu
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.opencode.OpenCodeChatBackend
import ai.antigem.data.agent.opencode.OpenCodePreferences
import ai.antigem.data.agent.opencode.OpenCodeTranscript
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.agents.ApprovalChoice
import ai.antigem.ui.agents.ApprovalItem
import ai.antigem.ui.components.OpenCodeAccent
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import ai.antigem.i18n.L

/**
 * OpenCode's permission requests as approval-panel items: allow once, always allow (OpenCode remembers the pattern
 * it suggests, e.g. `git *`), or deny with an optional note for the agent.
 */
fun openCodeApprovalItems(pending: List<OpenCodeTranscript.Permission>, backend: OpenCodeChatBackend): List<ApprovalItem> =
    pending.map { p ->
        val (icon, title) = permissionTitle(p.action)
        val res = p.resources.joinToString("\n")
        val diff = listOf("diff", "patch").firstNotNullOfOrNull { (p.metadata[it] as? JsonPrimitive)?.contentOrNull }
        ApprovalItem(
            key = p.id,
            agent = AgentKind.OPENCODE,
            icon = icon,
            title = title,
            subtitle = p.action,
            target = if (p.action == "shell") null else res.ifBlank { null },
            preview = when {
                p.action == "shell" -> p.resources.joinToString("\n") { "$ $it" }
                !diff.isNullOrBlank() -> diff.lines().take(60).joinToString("\n")
                else -> null
            },
            primary = ApprovalChoice(L.common.allow) { backend.replyPermission(p.id, "once") },
            always = if (p.save.isEmpty()) listOf(ApprovalChoice(L.opencode.chatUi.alwaysAllowAction(p.action)) { backend.replyPermission(p.id, "always") })
            else listOf(ApprovalChoice(L.opencode.chatUi.alwaysAllowValue(p.save.joinToString(", ")), L.opencode.chatUi.opencodeRemembersThisForTheProject) { backend.replyPermission(p.id, "always") }),
            denyPlaceholder = L.opencode.chatUi.tellOpencodeWhatToDoInstead,
            onDeny = { backend.replyPermission(p.id, "reject", it) }
        )
    }

private fun permissionTitle(action: String): Pair<ImageVector, String> = when (action) {
    "shell", "bash" -> Icons.Outlined.Terminal to L.common.runACommand
    "edit" -> Icons.Outlined.EditNote to L.opencode.chatUi.changeAFile
    "write" -> Icons.AutoMirrored.Outlined.NoteAdd to L.opencode.chatUi.createAFile
    "webfetch" -> Icons.Outlined.Language to L.opencode.chatUi.fetchAWebPage
    "websearch" -> Icons.Outlined.TravelExplore to L.common.searchTheWeb
    "read", "list", "glob", "grep" -> Icons.Outlined.FolderOpen to L.opencode.chatUi.readThis
    "external_directory" -> Icons.Outlined.FolderOpen to L.opencode.chatUi.workOutsideTheProject
    "skill" -> Icons.Outlined.Extension to L.opencode.chatUi.useASkill
    else -> Icons.Outlined.Shield to L.opencode.chatUi.allowAction(action)
}

fun openCodeModeLabel(mode: String): String = when (mode) {
    OpenCodePreferences.MODE_AUTO -> L.opencode.chatUi.allowAll
    OpenCodePreferences.MODE_DEFAULT -> L.opencode.chatUi.opencodeRules
    else -> L.common.askFirst
}

fun openCodeModeDescription(mode: String): String = when (mode) {
    OpenCodePreferences.MODE_AUTO -> L.opencode.chatUi.commandsEditsAndWebAccessRun
    OpenCodePreferences.MODE_DEFAULT -> L.opencode.chatUi.opencodesOwnRulesFromItsConfig
    else -> L.opencode.chatUi.askBeforeCommandsFileChangesAnd
}

/** Icon and color of an approval mode (chip and sheet). */
@Composable
fun openCodeModeColor(mode: String): androidx.compose.ui.graphics.Color = when (mode) {
    OpenCodePreferences.MODE_AUTO -> ai.antigem.theme.AppColors.warning
    OpenCodePreferences.MODE_DEFAULT -> ai.antigem.theme.AppColors.accentAlt
    else -> OpenCodeAccent
}

fun openCodeModeIcon(mode: String): ImageVector = when (mode) {
    OpenCodePreferences.MODE_AUTO -> Icons.Outlined.WarningAmber
    OpenCodePreferences.MODE_DEFAULT -> Icons.Outlined.Rule
    else -> Icons.Outlined.PanTool
}

/** Icon of an OpenCode agent (Build / Plan / the user's own). */
fun openCodeAgentIcon(id: String): ImageVector = when (id) {
    "plan" -> Icons.Outlined.Lightbulb
    "build" -> Icons.Outlined.SmartToy
    else -> Icons.Outlined.Psychology
}

/** OpenCode controls for agent, approval mode, effort and thinking. */
@Composable
fun OpenCodeControlsStrip(backend: OpenCodeChatBackend) {
    var browserDialog by remember(backend) { mutableStateOf(false) }
    val agents by backend.agents.collectAsState()
    val agent by backend.agent.collectAsState()
    val mode by backend.permissionMode.collectAsState()
    val selectedModel by backend.selectedModelId.collectAsState()
    val models by backend.allModels.collectAsState()
    val variantsByModel by backend.modelVariants.collectAsState()
    val variant by backend.variant.collectAsState()
    val androidContext = androidx.compose.ui.platform.LocalContext.current
    // thinking levels of the chat's model: "none" (where the model has it) is the Thinking switch, the rest are Effort
    val model = models.firstOrNull { it.id == selectedModel }
    val variants = variantsByModel[selectedModel].orEmpty()
    val canTurnOff = "none" in variants
    val levels = variants.filter { it != "none" }
    val thinkingOff = variant == "none"
    val name = (agents.firstOrNull { it.id == agent }?.name ?: agent).replaceFirstChar { it.uppercase() }
    val auto = mode == OpenCodePreferences.MODE_AUTO
    AgentControlMenu(
        AgentKind.OPENCODE,
        indicator = when {
            auto -> openCodeModeColor(mode)
            agent == "plan" || thinkingOff -> OpenCodeAccent
            else -> null
        },
        status = "$name, ${openCodeModeLabel(mode)}"
    ) {
        val modes = agents.map { it.id }.ifEmpty { listOf("build", "plan") }
        Choice(
            L.dsh.chatUi.mode, openCodeAgentIcon(agent), name, OpenCodeAccent,
            options = modes, selected = agent,
            label = { id -> (agents.firstOrNull { it.id == id }?.name ?: id).replaceFirstChar { it.uppercase() } },
            select = backend::selectAgent
        )
        Choice(
            L.common.permissions, openCodeModeIcon(mode), openCodeModeLabel(mode), openCodeModeColor(mode),
            options = listOf(OpenCodePreferences.MODE_ASK, OpenCodePreferences.MODE_AUTO, OpenCodePreferences.MODE_DEFAULT),
            selected = mode, label = ::openCodeModeLabel, select = backend::setPermissionMode
        )
        val binary = canTurnOff && levels.size == 1
        if (levels.isNotEmpty() && !binary) {
            val level = variant?.takeIf { it != "none" }
            Choice(
                L.claude.chatControls.effort, Icons.Outlined.Speed, ai.antigem.ui.claude.effortLabel(level), OpenCodeAccent, effortChip = true,
                options = listOf<String?>(null) + levels, selected = level,
                label = { ai.antigem.ui.claude.effortLabel(it) }, select = { backend.setVariant(it) }
            )
        }
        if (canTurnOff || thinkingOff) {
            Toggle(L.common.thinking, Icons.Outlined.Lightbulb, !thinkingOff) { enabled ->
                backend.setVariant(if (!enabled) "none" else if (binary) levels.single() else null)
            }
        } else if (variants.isNotEmpty() || model?.supportsThinking == true) {
            // This model always reasons. Keep the existing explanation available.
            Action(L.common.thinking, Icons.Outlined.Lightbulb, L.common.on, OpenCodeAccent) {
                android.widget.Toast.makeText(
                    androidContext,
                    L.opencode.chatUi.valueAlwaysThinksItCantBe(model?.displayName ?: L.opencode.chatUi.thisModel),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
        Action(L.common.browser, Icons.Outlined.Language) { browserDialog = true }
    }
    if (browserDialog) OpenCodeBrowserDialog(backend) { browserDialog = false }
}
