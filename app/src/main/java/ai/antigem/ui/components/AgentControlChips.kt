package ai.antigem.ui.components

import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.ui.text.style.TextOverflow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val LocalShowControlChips = compositionLocalOf { false }
internal val ControlChipHeight = 48.dp

// Keep the sliders menu's order intact. Direct controls put frequently changed values first.
internal enum class ChipOrder { Effort, Toggle, Context, Mode, Extra }

@Composable
internal fun ControlChipRow(content: @Composable () -> Unit) {
    Layout(
        content = content,
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)
    ) { children, constraints ->
        val gap = 6.dp.roundToPx()
        val items = children.sortedBy { (it.layoutId as? ChipOrder)?.ordinal ?: Int.MAX_VALUE }
            .map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val height = items.maxOfOrNull { it.height } ?: 0
        val width = items.sumOf { it.width } + gap * (items.size - 1).coerceAtLeast(0)
        layout(width.coerceIn(constraints.minWidth, constraints.maxWidth), height) {
            var x = 0
            items.forEach {
                it.placeRelative(x, (height - it.height) / 2)
                x += it.width + gap
            }
        }
    }
}

/** A solid tint keeps the label legible when messages or a wallpaper pass behind it. */
@Composable
internal fun AgentControlChip(
    order: ChipOrder,
    icon: ImageVector,
    text: String,
    description: String = text,
    checked: Boolean? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    anchor: ChatAnchor? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val highlighted = checked == true
    val ink = when (checked) {
        true -> lerp(accent, colors.onSurface, .45f)
        false -> colors.onSurfaceVariant
        null -> colors.onSurface
    }
    val fill = if (highlighted) accent.copy(alpha = .12f).compositeOver(colors.surface) else colors.surface
    val edge = if (highlighted) accent.copy(alpha = .32f) else ink.copy(alpha = .14f)
    val click = when {
        onClick == null -> Modifier
        checked != null -> Modifier.toggleable(checked, role = Role.Switch) { onClick() }
        else -> Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    Box(
        Modifier.layoutId(order).heightIn(min = ControlChipHeight)
            .then(if (anchor == null) Modifier else Modifier.chatAnchor(anchor, 14.dp))
            .clip(CircleShape).then(click).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier.heightIn(min = 28.dp).background(fill, CircleShape).border(1.dp, edge, CircleShape)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, Modifier.size(14.dp), tint = ink)
            Text(text, color = ink, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
internal fun ChipChoice(
    title: String, icon: ImageVector, value: String, order: ChipOrder,
    options: @Composable (close: () -> Unit) -> Unit
) {
    val anchor = rememberChatAnchor(title)
    var open by remember(anchor) { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    val label = if (order == ChipOrder.Effort) "$title · $value" else value
    AgentControlChip(order, icon, label, "$title, $value", anchor = anchor) {
        feedback.performHapticFeedback(HapticFeedbackType.ContextClick)
        open = true
    }
    ChatDropdownMenu(anchor, open, { open = false }, horizontalAlignment = Alignment.Start,
        fitContent = true, visual = { Icon(icon, null, Modifier.size(16.dp)) }) {
        Text(title, Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        ChatMenuDivider()
        options { open = false }
    }
}

/** A local Claude example with no chat, editor, microphone, or popup listeners. */
@Composable
internal fun ControlChipsPreview(enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val agent = AgentKind.CLAUDE
    CompositionLocalProvider(LocalChatPage provides null, LocalComposerChoices provides null) {
        Column(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp)) {
            if (enabled) ControlChipRow {
                AgentControlChip(ChipOrder.Effort, Icons.Outlined.Speed,
                    "${L.claude.chatControls.effort} · ${L.models.modelSelectorBottom.high}")
                AgentControlChip(ChipOrder.Toggle, Icons.Outlined.Lightbulb, L.common.thinking,
                    checked = true, accent = agent.accent())
                AgentControlChip(ChipOrder.Context, Icons.Outlined.DataUsage, "${L.local.chatUi.context} 38%")
                AgentControlChip(ChipOrder.Mode, Icons.Outlined.Shield, L.common.default)
            }
            if (!enabled) Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                .composerPanel(voice = false, cancelling = false).padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(L.components.chatInputBar.replyToValue(agent.label()),
                    Modifier.heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 5.dp),
                    style = ChatType.editor, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 248.dp
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Add), null, Modifier.size(40.dp).padding(8.dp),
                            tint = colors.onSurface)
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            Sliders(ControlsButtonState(agent, null, null))
                        }
                        Box(Modifier.weight(1f)) { ComposerModelLabel("Sonnet 4.5", null, agent.accent()) }
                        if (wide) Icon(Icons.Rounded.GraphicEq, null, Modifier.size(40.dp).padding(8.dp),
                            tint = colors.onSurfaceVariant)
                        Box(Modifier.size(32.dp).background(colors.onSurface.copy(alpha = .09f), CircleShape),
                            contentAlignment = Alignment.Center) {
                            Icon(rememberSymbolPainter(MiuixIcons.Symbol.Send), null, Modifier.size(17.dp),
                                tint = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
