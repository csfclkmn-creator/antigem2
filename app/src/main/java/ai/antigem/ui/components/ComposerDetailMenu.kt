// Adapted from Mangi-11/Eta 0fbbd4b, AgentChatModelControls.kt and
// ChatStatsPopover.kt, 2026-12-16, GPL-3.0. AntiGem shares the sliders anchor.
package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatMono
import ai.antigem.theme.ChatType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Use the trigger that opened the detail. A chat without a sliders button
 * can still open context from the composer via a slash command. */
@Composable
internal fun ComposerDetailMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    icon: ImageVector,
    title: String,
    kind: ChatMenuKind = ChatMenuKind.Context,
    anchor: ChatAnchor? = null,
    maxHeight: Dp = 560.dp,
    onRefresh: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val choices = LocalComposerChoices.current ?: return
    val button = choices.controlsButton
    val trigger = anchor ?: if (button != null) choices.controls else choices.model
    ChatDropdownMenu(
        anchor = trigger, expanded = expanded, onDismissRequest = onDismiss,
        kind = kind, maxWidth = if (kind.fixedViewport) 480.dp else 388.dp, maxHeight = maxHeight,
        horizontalAlignment = Alignment.CenterHorizontally,
        visual = {
            if (anchor == null && button != null) Sliders(button)
            else Icon(icon, null, Modifier.size(20.dp))
        }
    ) {
        // One measured column also lets long token breakdowns scroll to their last row.
        val heading = remember { title }
        Column(Modifier.fillMaxWidth().semantics { paneTitle = heading }) {
            PickerHeading(heading, icon, onDismiss, onRefresh)
            ChatMenuDivider()
            if (kind.fixedViewport) content()
            else Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
        }
    }
}

@Composable
internal fun PickerHeading(
    title: String,
    icon: ImageVector,
    onDismiss: () -> Unit,
    onRefresh: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(19.dp), tint = colors.primary)
        Text(title, Modifier.weight(1f).padding(horizontal = 10.dp).semantics { heading() },
            style = ChatType.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = colors.onSurface)
        if (onRefresh != null) IconButton(onClick = onRefresh) {
            Icon(Icons.Outlined.Refresh, L.common.refresh, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
        IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, L.common.close, Modifier.size(19.dp), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ContextDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRefresh: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val choices = LocalComposerChoices.current
    val chip = choices?.contextChip
    LaunchedEffect(expanded, chip) {
        if (!expanded && chip != null) choices?.contextChip = null
    }
    ComposerDetailMenu(
        expanded, onDismiss, Icons.Outlined.DataUsage, L.claude.chatControls.contextWindow,
        anchor = chip, onRefresh = onRefresh, content = content
    )
}

@Composable
internal fun ContextMeter(summary: String, fraction: Double) {
    val colors = MaterialTheme.colorScheme
    val fill by animateFloatAsState(fraction.toFloat().coerceIn(0f, 1f), label = "Context usage")
    val tint = when {
        fraction >= .92 -> colors.error
        fraction >= .75 -> AppColors.warning
        else -> colors.primary
    }
    Text(summary, style = ChatType.section, color = colors.onSurface)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = .09f))) {
        Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(tint, CircleShape))
    }
}

@Composable
internal fun ContextTokenRow(name: String, count: String, nested: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(start = if (nested) 14.dp else 0.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(name, Modifier.weight(1f), fontSize = if (nested) 12.sp else 13.sp,
            lineHeight = 17.sp, color = if (nested) colors.onSurfaceVariant else colors.onSurface)
        Text(count, fontFamily = ChatMono, fontSize = 12.sp, fontWeight = FontWeight.Medium,
            color = colors.onSurfaceVariant)
    }
}
