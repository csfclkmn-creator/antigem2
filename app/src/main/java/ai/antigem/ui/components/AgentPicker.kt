package ai.antigem.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.ModernUi
import ai.antigem.ui.drawer.jarvisTint
import ai.antigem.ui.jarvis.Cyan
import ai.antigem.ui.jarvis.JarvisBotIcon

/** Only a fresh chat shows the picker. Optional chips sit below it in the measured footer. */
@Composable
internal fun ColumnScope.AgentControls(
    picker: (@Composable () -> Unit)?,
    controls: @Composable () -> Unit
) {
    if (picker != null) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            picker()
        }
    }
    // Keep the picker and centered welcome text still while the new agent loads its options.
    val minimum = if (picker != null && LocalShowControlChips.current) ControlChipHeight else 0.dp
    Box(Modifier.fillMaxWidth().heightIn(min = minimum)) { controls() }
}

/**
 * New chats use a compact selector by default. The optional full row shows round badges (the agent's logo, its name below, a ring
 * on the chosen one). [statusColors] adds each agent's status dot and [statusLabels] its status for TalkBack.
 * [onNewJarvisChat] adds a Jarvis button at the end. The row appears when there are at least two agent choices
 * or a Jarvis button. All badges scroll together when the row exceeds the available width.
 */
@Composable
fun AgentPicker(
    selected: AgentKind,
    onSelect: (AgentKind) -> Unit,
    modifier: Modifier = Modifier,
    agents: Collection<AgentKind> = AgentKind.entries,
    statusColors: Map<AgentKind, Color> = emptyMap(),
    statusLabels: Map<AgentKind, String> = emptyMap(),
    onNewJarvisChat: (() -> Unit)? = null,
    teamsSelected: Boolean = false,
    onOpenTeams: (() -> Unit)? = null
) {
    val visibleAgents = AgentKind.entries.filter { it in agents }
    if (ModernUi.compact) {
        CompactAgentPicker(selected, visibleAgents, statusColors, statusLabels, teamsSelected, onSelect, onNewJarvisChat, onOpenTeams, modifier)
        return
    }
    if (visibleAgents.size < 2 && onNewJarvisChat == null && onOpenTeams == null) return
    AgentIconRow(
        visibleAgents = visibleAgents, selected = selected, monochrome = ModernUi.monochromePicker,
        modifier = modifier, onSelect = onSelect, statusColors = statusColors, statusLabels = statusLabels,
        onNewJarvisChat = onNewJarvisChat, teamsSelected = teamsSelected, onOpenTeams = onOpenTeams
    )
}

/** Settings renders the same row with synthetic agents and no selection callbacks. */
@Composable
internal fun AgentIconRow(
    visibleAgents: List<AgentKind>,
    selected: AgentKind,
    monochrome: Boolean,
    modifier: Modifier = Modifier,
    onSelect: ((AgentKind) -> Unit)? = null,
    statusColors: Map<AgentKind, Color> = emptyMap(),
    statusLabels: Map<AgentKind, String> = emptyMap(),
    onNewJarvisChat: (() -> Unit)? = null,
    teamsSelected: Boolean = false,
    onOpenTeams: (() -> Unit)? = null
) {
    val ink = MaterialTheme.colorScheme.onSurface
    val itemCount = visibleAgents.size + (if (onNewJarvisChat != null) 1 else 0) + (if (onOpenTeams != null) 1 else 0)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .bouncyHorizontalScroll(rememberScrollState())
            .padding(horizontal = 2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(if (itemCount >= 6) 2.dp else 6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top
    ) {
        visibleAgents.forEach { agent ->
            AgentBadge(
                agent = agent,
                isSelected = agent == selected,
                monochrome = monochrome,
                statusColor = statusColors[agent],
                statusLabel = statusLabels[agent],
                onClick = onSelect?.let { select -> { select(agent) } }
            )
        }
        if (onNewJarvisChat != null) {
            val description = L.drawer.chatHistoryDrawer.newJarvisChat
            ChatPickerBadge(
                label = L.common.jarvis,
                background = pickerFill(Cyan, monochrome, selected = false),
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onNewJarvisChat)
                    .semantics { contentDescription = description }
            ) {
                JarvisBotIcon(28.dp, if (monochrome) ink else Cyan, jarvisTint(monochrome))
            }
        }
        if (onOpenTeams != null) {
            val teamsAccent = if (monochrome) ink else ai.antigem.ui.teams.TeamsAccent
            val description = L.common.teams
            ChatPickerBadge(
                label = L.common.teams,
                background = pickerFill(teamsAccent, monochrome, teamsSelected),
                selectionColor = teamsAccent.takeIf { teamsSelected },
                modifier = Modifier
                    .clickable(role = Role.Button, onClick = onOpenTeams)
                    .semantics { contentDescription = description }
            ) {
                ai.antigem.ui.teams.TeamsEmblemIcon(26.dp, teamsAccent)
            }
        }
    }
}

@Composable
private fun pickerFill(accent: Color, monochrome: Boolean, selected: Boolean): Color {
    val colors = MaterialTheme.colorScheme
    val tint = if (monochrome) colors.onSurface else accent
    val opacity = when {
        monochrome -> if (selected) .12f else .055f
        selected -> .22f
        else -> .14f
    }
    return tint.copy(alpha = opacity).compositeOver(colors.surface)
}

@Composable
private fun AgentBadge(
    agent: AgentKind,
    isSelected: Boolean,
    monochrome: Boolean,
    statusColor: Color?,
    statusLabel: String?,
    onClick: (() -> Unit)?
) {
    val accent = if (monochrome) MaterialTheme.colorScheme.onSurface else agent.accent()
    val badgeColor = if (!monochrome && agent == AgentKind.LOCAL) {
        if (isSelected) accent else accent.copy(alpha = .14f)
    } else pickerFill(accent, monochrome, isSelected)
    val name = agent.label()
    val badgeLabel = when (agent) {
        AgentKind.CLAUDE -> L.common.claude
        AgentKind.DSH -> "DeepSeek"
        else -> name
    }
    val description = if (statusLabel.isNullOrBlank()) name else "$name, $statusLabel"
    ChatPickerBadge(
        label = badgeLabel,
        background = badgeColor,
        selectionColor = accent.takeIf { isSelected },
        statusColor = statusColor,
        modifier = if (onClick == null) Modifier else Modifier
            .selectable(selected = isSelected, role = Role.Tab, onClick = onClick)
            .semantics { contentDescription = description }
    ) {
        if (agent == AgentKind.LOCAL) {
            Icon(Icons.Outlined.PhoneAndroid, null, tint = if (isSelected && !monochrome) Color.White else accent, modifier = Modifier.size(20.dp))
        } else {
            AgentLogo(agent, Modifier.size(28.dp), background = badgeColor, monochrome = monochrome)
        }
    }
}

@Composable
private fun ChatPickerBadge(
    label: String,
    background: Color,
    modifier: Modifier,
    selectionColor: Color? = null,
    statusColor: Color? = null,
    icon: @Composable () -> Unit
) {
    val isSelected = selectionColor != null
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(modifier)
            .padding(vertical = 4.dp)
    ) {
        // the ring around the chosen agent, 2dp off its circle
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(52.dp)
                .clearAndSetSemantics {}
                .then(if (selectionColor != null) Modifier.border(2.dp, selectionColor, CircleShape) else Modifier)
        ) {
            Box(Modifier.size(44.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(background)
                ) {
                    icon()
                }
                statusColor?.let { dot ->
                    // the dot sits on the circle's edge, cut out of it by a ring of the page's color
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(dot)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            lineHeight = 12.sp,
            // A weight change can wrap one label and move the entire row when switching.
            fontWeight = FontWeight.Medium,
            color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
}

/** Small badge marking a Claude Code conversation in lists. */
@Composable
fun ClaudeBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(ClaudeAccent.copy(alpha = 0.16f))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(text = L.common.claude, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, color = ClaudeAccent)
    }
}
