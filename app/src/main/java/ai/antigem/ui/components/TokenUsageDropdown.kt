// Adapted from Mangi-11/Eta 0fbbd4b, ChatStatsPopover.kt, 2026-12-16, GPL-3.0.
// AntiGem reports per-reply counts and provider details, including individual calls.
package ai.antigem.ui.components

import ai.antigem.data.preferences.ReplyCostSetting
import ai.antigem.domain.model.TokenUsage
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

fun shortModelName(model: String): String = model.substringAfterLast('/').removePrefix("claude-")

private fun grouped(n: Number): String = String.format(Locale.US, "%,d", n)

private fun compactTokens(count: Int) = when {
    count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000f).replace(".0M", "M")
    count >= 1_000 -> String.format(Locale.US, "%.1fk", count / 1_000f).replace(".0k", "k")
    else -> count.toString()
}

private fun durationText(ms: Long): String = when {
    ms < 1000 -> "$ms ms"
    ms < 60_000 -> String.format(Locale.US, "%.3f", ms / 1000.0).trimEnd('0').trimEnd('.') + " s"
    else -> L.components.tokenUsageDetails.valueMinValue2S(ms / 60_000, (ms % 60_000) / 1000)
}

// Reasoning is included in output. Prefer the provider's total when available.
internal val TokenUsage.replyTotal: Long
    get() = if (totalTokens > 0) totalTokens.toLong()
        else promptTokens.toLong() + outputTokens + cachedTokens + cacheCreationTokens

internal val TokenUsage.cacheReadPercent: Int
    get() {
        val input = promptTokens.toLong() + cachedTokens
        return if (input > 0) (100L * cachedTokens / input).toInt().coerceIn(0, 100) else 0
    }

private val metricStyle = ChatType.subtitle.copy(lineHeight = 18.sp, fontFeatureSettings = "tnum")

@Composable
internal fun TokenUsageTelemetryPill(
    messageId: String,
    usage: TokenUsage,
    modelId: String?,
    onViewPayload: (() -> Unit)? = null,
    compact: Boolean = false
) {
    val model = usage.model?.takeIf { it.isNotBlank() } ?: modelId?.takeIf { it.isNotBlank() }
    val anchor = rememberChatAnchor(messageId)
    var open by remember(anchor) { mutableStateOf(false) }
    val feedback = LocalHapticFeedback.current
    val showCost by ReplyCostSetting.show.collectAsState()
    val colors = MaterialTheme.colorScheme
    val cost = usage.costUsd?.takeIf { showCost && it > 0 }?.let(::formatCost)
    val label = buildList {
        add(L.components.a11y.tokenUsage(usage.promptTokens, usage.outputTokens))
        if (usage.cachedTokens > 0) add("${L.components.tokenUsageDetails.cacheRead} ${usage.cachedTokens} (${usage.cacheReadPercent}%)")
        if (usage.durationMs > 0) add("${L.components.tokenUsageDetails.time} ${formatDuration(usage.durationMs)}")
        if (cost != null) add("${L.components.tokenUsageDetails.cost} $cost")
        if (model != null) add("${L.components.tokenUsageDetails.model} $model")
        if (usage.isEstimated) add(L.components.tokenUsageDetails.tokenCountsAreEstimates)
    }.joinToString(", ")
    val visual: @Composable () -> Unit = {
        Row(
            Modifier.heightIn(min = 28.dp).padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (usage.isEstimated) Text("≈", style = metricStyle, color = colors.onSurfaceVariant)
            UsageMetric(Icons.Outlined.ArrowDownward, compactTokens(usage.promptTokens))
            UsageMetric(Icons.Outlined.ArrowUpward, compactTokens(usage.outputTokens))
            if (usage.cachedTokens > 0) UsageMetric(Icons.Outlined.Bolt, compactTokens(usage.cachedTokens))
            if (!compact && usage.durationMs > 0) UsageMetric(Icons.Outlined.Schedule, formatDuration(usage.durationMs))
            if (cost != null) Text(cost, style = metricStyle, color = colors.primary, maxLines = 1)
            if (!compact && model != null) {
                Text(shortModelName(model), Modifier.weight(1f, fill = false), style = metricStyle,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(14.dp), tint = colors.onSurfaceVariant)
        }
    }
    Box {
        Box(
            Modifier.chatAnchor(anchor, 8.dp, active = open)
                .clip(RoundedCornerShape(8.dp))
                .background(if (open) colors.onSurface.copy(alpha = .06f) else Color.Transparent)
                .clickable(role = Role.Button, onClickLabel = L.common.details) {
                    feedback.performHapticFeedback(HapticFeedbackType.ContextClick)
                    open = true
                }
                .a11yMinTouchTarget(LocalTalkBackOn.current)
                .chatAnchorContent(anchor)
        ) {
            Box(Modifier.clearAndSetSemantics { contentDescription = label }) { visual() }
        }
        ChatDropdownMenu(
            anchor = anchor, expanded = open, onDismissRequest = { open = false },
            kind = ChatMenuKind.Context, maxWidth = 328.dp, maxHeight = 560.dp,
            horizontalAlignment = Alignment.CenterHorizontally, visual = visual
        ) {
            ReplyDetails(usage, model, onViewPayload) { open = false }
        }
    }
}

@Composable
internal fun UsageMetric(icon: ImageVector, value: String) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = ink)
        Text(value, style = metricStyle, color = ink, maxLines = 1)
    }
}

@Composable
private fun ReplyDetails(usage: TokenUsage, model: String?, onViewPayload: (() -> Unit)?, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val title = L.components.tokenUsageDetails.replyDetails
    // One column lets the popup measure all sections and own the only vertical scroll.
    Column(Modifier.fillMaxWidth().semantics { paneTitle = title }) {
        PickerHeading(title, Icons.Outlined.DataUsage, dismiss)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (model != null) ModelIdentity(model)
            if (usage.isEstimated) {
                Text(L.components.tokenUsageDetails.tokenCountsAreEstimates, style = metricStyle, color = colors.primary)
            }
            UsageDivider()
            DetailLine(L.components.tokenUsageDetails.inputTokens, grouped(usage.promptTokens))
            if (usage.cachedTokens > 0) {
                DetailLine(L.components.tokenUsageDetails.cacheRead,
                    L.components.tokenUsageDetails.groupedPctOfTheInput(grouped(usage.cachedTokens), usage.cacheReadPercent))
            }
            if (usage.cacheCreationTokens > 0) DetailLine(L.components.tokenUsageDetails.cacheWrite, grouped(usage.cacheCreationTokens))
            DetailLine(L.components.tokenUsageDetails.outputTokens, grouped(usage.outputTokens))
            if (usage.reasoningTokens > 0) DetailLine(L.components.tokenUsageDetails.reasoningTokens, grouped(usage.reasoningTokens))
            DetailLine(L.components.tokenUsageDetails.total, grouped(usage.replyTotal), emphasized = true)
            if (usage.durationMs > 0 || (usage.costUsd ?: 0.0) > 0) {
                UsageDivider()
                if (usage.durationMs > 0) DetailLine(L.components.tokenUsageDetails.time, durationText(usage.durationMs))
                usage.costUsd?.takeIf { it > 0 }?.let {
                    DetailLine(L.components.tokenUsageDetails.cost, formatCostFull(it), emphasized = true)
                }
            }
            usage.stopReason?.takeIf { it.isNotBlank() }?.let { DetailLine(L.components.tokenUsageDetails.stopReason, it) }
            usage.permissionMode?.takeIf { it.isNotBlank() }?.let { DetailLine(L.components.tokenUsageDetails.permissionMode, it) }
            if (usage.requestIds.isNotEmpty()) {
                DetailLine(L.components.tokenUsageDetails.apiRequests, "${usage.requestIds.size} · ${usage.requestIds.last()}")
            }
            if (usage.apiCalls.size > 1) ApiCallDetails(usage)
        }
        if (onViewPayload != null) {
            ChatMenuDivider()
            ChatMenuRow(L.components.tokenUsageDetails.viewRawPayload, Icons.Outlined.DataObject) {
                dismiss()
                onViewPayload()
            }
        }
    }
}

@Composable
private fun ModelIdentity(model: String) {
    val context = LocalContext.current
    val copy = rememberChatCopy()
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(L.components.tokenUsageDetails.model, style = metricStyle, color = colors.onSurfaceVariant)
            SelectionContainer {
                Text(model.substringAfter('/'), fontSize = 14.sp, lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium, color = colors.onSurface)
            }
            if ('/' in model) Text(L.components.tokenUsageDetails.providerSubstringbefore(model.substringBefore('/')),
                style = metricStyle, color = colors.onSurfaceVariant)
        }
        IconButton(onClick = {
            if (copy("Model", model)) Toast.makeText(context, L.components.tokenUsageDetails.modelNameCopied, Toast.LENGTH_SHORT).show()
        }) {
            Icon(ChatActionIcons.Copy, L.components.tokenUsageDetails.copyModelName, Modifier.size(16.dp), tint = colors.primary)
        }
    }
}

@Composable
private fun UsageDivider() {
    HorizontalDivider(Modifier.padding(vertical = 3.dp), thickness = .5.dp,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f))
}

@Composable
private fun DetailLine(label: String, value: String, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val style = if (emphasized) metricStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium) else metricStyle
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        Text(label, Modifier.weight(.44f), style = style, color = if (emphasized) colors.onSurface else colors.onSurfaceVariant)
        Text(value, Modifier.weight(.56f), style = style, textAlign = TextAlign.End,
            color = if (emphasized) colors.primary else colors.onSurface)
    }
}

@Composable
private fun ApiCallDetails(usage: TokenUsage) {
    var expanded by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(12) }
    val colors = MaterialTheme.colorScheme
    UsageDivider()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { expanded = !expanded }.heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(L.components.tokenUsageDetails.eachApiCall(usage.apiCalls.size), Modifier.weight(1f),
            style = ChatType.section, color = colors.onSurface)
        Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
            null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
    if (!expanded) return
    // Bound the intrinsic measurement work for long tool runs.
    usage.apiCalls.take(limit).forEachIndexed { index, call ->
        val counts = L.components.tokenUsageDetails.apiCallLine(grouped(call.input), grouped(call.output), grouped(call.cacheRead)) +
            (if (call.cacheWrite > 0) L.components.tokenUsageDetails.apiCallCacheWrite(grouped(call.cacheWrite)) else "")
        val cost = call.cost?.takeIf { it > 0 }?.let { " · ${formatCostFull(it)}" }.orEmpty()
        Text("#${index + 1}   $counts$cost", style = metricStyle, color = colors.onSurfaceVariant)
    }
    val more = minOf(12, usage.apiCalls.size - limit)
    if (more > 0) {
        TextButton(onClick = { limit += more }) { Text(L.drawer.chatHistoryDrawer.showValueMore(more)) }
    }
}
