package ai.antigem.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import ai.antigem.domain.model.ToolType
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.MarkdownBlock
import ai.antigem.ui.components.ToolOutcome
import ai.antigem.ui.components.outcome
import kotlinx.coroutines.delay
import ai.antigem.i18n.L
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

import ai.antigem.ui.components.WorkIcon
import ai.antigem.ui.components.WorkChevron
import ai.antigem.ui.components.workShimmer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.clearAndSetSemantics

// Adapted from Mangi-11/Eta 0fbbd4b, AgentWorkProcess.kt, GPL-3.0, 2026-12-15.
// Only the clock observes seconds. The shimmer reads progress while drawing.
@Composable
fun StepGroupPill(group: ChatFeedItem.StepGroup, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val summary = remember(group.steps) { summarizeSteps(group.steps) }
    val accent = MaterialTheme.colorScheme.primary
    val danger = AppColors.danger
    val worked = !group.live && group.startedAt > 0 && group.endedAt > group.startedAt
    val hasClock = group.live || worked
    // "5 tool calls · 2 running" (the clock before it is a separate text)
    val counts = remember(summary, hasClock, accent, danger, group.live) {
        buildAnnotatedString {
            val parts = mutableListOf<Pair<String, Color?>>()
            if (summary.tools > 0) parts += plural(summary.tools, L.chat.stepGroupPill.toolCall, L.chat.stepGroupPill.toolCalls) to null
            if (summary.thoughts > 0) parts += plural(summary.thoughts, "thought", "thoughts") to null
            if (group.live && summary.running > 0) parts += "${summary.running} running" to accent
            else if (group.live && summary.thinking) parts += "thinking" to accent
            if (summary.failed > 0) parts += L.chat.stepGroupPill.failedCount(summary.failed) to danger
            if (summary.nonZero > 0) parts += L.chat.stepGroupPill.nonZeroCount(summary.nonZero) to null
            parts.forEachIndexed { i, (text, color) ->
                if (i > 0 || hasClock) append(" · ")
                if (color != null) withStyle(SpanStyle(color = color)) { append(text) } else append(text)
            }
        }
    }
    val titleStyle = ai.antigem.theme.ChatType.thinking.body.copy(
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontFeatureSettings = "tnum"
    )
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 2.dp)
            .heightIn(min = 30.dp)
            .a11yMinTouchTarget(LocalTalkBackOn.current)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                onClickLabel = if (group.expanded) L.chat.stepGroupPill.hideSteps else L.chat.stepGroupPill.showSteps,
                role = Role.Button, onClick = onToggle
            )
            .semantics { stateDescription = if (group.expanded) L.components.a11y.expanded else L.components.a11y.collapsed },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (summary.failed > 0) {
            Icon(Icons.Default.Warning, L.common.failed, Modifier.size(18.dp), tint = danger)
            Spacer(Modifier.width(8.dp))
        } else WorkIcon(group.live)
        Row(Modifier.weight(1f, fill = false).workShimmer(group.live), verticalAlignment = Alignment.CenterVertically) {
            when {
                group.live && group.startedAt > 0 -> WorkingClock(group.startedAt, titleStyle)
                group.live -> Text(L.chat.stepGroupPill.working, style = titleStyle, maxLines = 1)
                worked -> Text(L.chat.stepGroupPill.workedElapsed(elapsed(group.endedAt - group.startedAt)),
                    style = titleStyle, maxLines = 1)
            }
            Text(
                text = buildAnnotatedString {
                    append(counts)
                    if (summary.latest.isNotBlank()) append(" · " + summary.latest)
                },
                style = titleStyle, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        WorkChevron(group.expanded)
    }
}

/** "Working 12s": the only text that changes every second, so a tick redraws just this (once, right on the second). */
@Composable
private fun WorkingClock(startedAt: Long, style: TextStyle) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000L - (now - startedAt).mod(1_000L))
        }
    }
    Text(L.chat.stepGroupPill.workingElapsed(elapsed(now - startedAt)), style = style, maxLines = 1,
        modifier = Modifier.clearAndSetSemantics { })
}

/** What the pill says about its steps. */
@Immutable
internal data class StepSummary(
    val tools: Int,
    val thoughts: Int,
    val running: Int,
    val thinking: Boolean,
    val failed: Int,
    val nonZero: Int,
    val latest: String
)

internal fun summarizeSteps(steps: List<ChatFeedItem.AssistantBlock>): StepSummary {
    var tools = 0
    var thoughts = 0
    var running = 0
    var thinking = false
    var failed = 0
    var nonZero = 0
    for (step in steps) {
        when (val block = step.block) {
            is MarkdownBlock.AgentTool -> {
                tools++
                if (block.toolCall.status == "RUNNING") running++
                when (block.toolCall.outcome(block.hasContinuation)) {
                    ToolOutcome.FAILED, ToolOutcome.STOPPED -> failed++
                    ToolOutcome.NON_ZERO -> nonZero++
                    else -> Unit
                }
            }
            is MarkdownBlock.AgentThought -> {
                thoughts++
                if (block.isStreaming) thinking = true
            }
            else -> {}
        }
    }
    return StepSummary(tools, thoughts, running, thinking, failed, nonZero, steps.lastOrNull()?.let { stepLabel(it) }.orEmpty())
}

private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

/** "8s", "1m 05s", "1h 02m". */
private fun elapsed(ms: Long): String {
    val s = (ms.coerceAtLeast(0) / 1000)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> String.format(java.util.Locale.US, "%dm %02ds", s / 60, s % 60)
        else -> String.format(java.util.Locale.US, "%dh %02dm", s / 3600, (s % 3600) / 60)
    }
}

/** One line about a step: "Running: npm test", "Read: src/App.kt", "Thinking…", "Thought: Checking the config". */
private fun stepLabel(step: ChatFeedItem.AssistantBlock): String? = when (val block = step.block) {
    is MarkdownBlock.AgentThought -> if (block.isStreaming) L.chat.stepGroupPill.thinking else firstLine(block.thought)?.let { L.chat.stepGroupPill.thoughtValue(it) }
    is MarkdownBlock.AgentTool -> {
        val t = block.toolCall
        val runningNow = t.status == "RUNNING"
        val outcome = t.outcome(block.hasContinuation)
        val verb = when {
            outcome == ToolOutcome.FAILED -> L.common.failed
            outcome == ToolOutcome.STOPPED -> L.common.stopped
            outcome == ToolOutcome.NON_ZERO -> L.chat.stepGroupPill.ran
            t.status == "REJECTED" -> L.chat.stepGroupPill.rejected
            else -> when (t.toolType) {
                ToolType.VIEW_FILE -> if (runningNow) L.chat.stepGroupPill.reading else L.chat.stepGroupPill.read
                ToolType.EDIT_FILE -> if (runningNow) L.chat.stepGroupPill.editing else L.chat.stepGroupPill.edited
                ToolType.LIST_DIR -> if (runningNow) L.chat.stepGroupPill.listing else L.chat.stepGroupPill.listed
                ToolType.GREP_SEARCH, ToolType.FIND -> if (runningNow) L.chat.stepGroupPill.searching else L.chat.stepGroupPill.searched
                ToolType.SEARCH_WEB -> if (runningNow) L.chat.stepGroupPill.searchingWeb else L.chat.stepGroupPill.searchedWeb
                ToolType.READ_URL -> if (runningNow) L.chat.stepGroupPill.fetching else L.chat.stepGroupPill.fetched
                ToolType.MATH -> if (runningNow) L.chat.stepGroupPill.evaluating else L.chat.stepGroupPill.evaluated
                ToolType.MCP -> if (runningNow) L.chat.stepGroupPill.runningMcp else "MCP"
                else -> if (runningNow) L.common.running else L.chat.stepGroupPill.ran
            }
        }
        val target = firstLine(t.command)
        if (target != null) "$verb: $target" else verb
    }
    else -> null
}

private fun firstLine(text: String): String? =
    text.lineSequence()
        .map { it.trim().trimStart('#', '*', '-', '>', ' ').trimEnd('*', ' ') }
        .firstOrNull { it.isNotBlank() }
        ?.take(200)
