// Work heading adapted from Mangi-11/Eta 0fbbd4b, ChatMessageItem.kt, GPL-3.0, 2026-12-15.
package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.conflate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ThinkingAccordion(
    thoughtText: String,
    durationMs: Long?,
    isStreaming: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalWorkContext.current
    val step = LocalWorkStep.current
    var local by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val manual = if (context != null && step != null) context.thoughts[step.id] else local
    val running = isStreaming && step?.active != false
    val expanded = manual ?: (step?.active ?: running)
    val tail = manual == null && !LocalTalkBackOn.current
    val expandOnTap = !expanded || tail
    val title = when {
        running -> L.components.thinkingAccordion.thinking
        durationMs != null && durationMs > 0 ->
            L.components.thinkingAccordion.thoughtForFormatduration(formatDuration(durationMs))
        else -> L.components.thinkingAccordion.thinkingProcess
    }
    val preview = remember(thoughtText, expanded) {
        if (expanded) null else thoughtText.lineSequence().map { it.trim().trimStart('#', '*', '-', ' ') }
            .firstOrNull { it.isNotBlank() }?.take(160)
    }
    Column(modifier.fillMaxWidth().workConnector(expanded)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 30.dp)
                .a11yMinTouchTarget(LocalTalkBackOn.current)
                .clip(RoundedCornerShape(8.dp))
                .semantics { stateDescription = if (expandOnTap) L.components.a11y.collapsed else L.components.a11y.expanded }
                .clickable(onClickLabel = if (expandOnTap) L.common.expand else L.common.collapse) {
                    if (expandOnTap) context?.onExpand?.invoke()
                    if (context != null && step != null) context.thoughts[step.id] = expandOnTap
                    else local = expandOnTap
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            WorkIcon(running, thought = true)
            Text(
                if (preview.isNullOrEmpty()) title else "$title · $preview",
                modifier = Modifier.weight(1f, fill = false).workShimmer(running),
                style = ChatType.thinking.body, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            WorkChevron(expanded)
        }
        AnimatedVisibility(visible = expanded, enter = WorkEnter, exit = WorkExit) {
            Box(Modifier.fillMaxWidth().padding(start = 26.dp, end = 4.dp, top = 3.dp, bottom = 10.dp)
                .thoughtWindow(tail)) {
                Column(Modifier.fillMaxWidth().wrapContentHeight(align = Alignment.Bottom, unbounded = tail)) {
                    CompositionLocalProvider(LocalChatType provides ChatType.thinking, LocalRevealBlock provides null) {
                        ThoughtContent(thoughtText)
                    }
                }
            }
        }
    }
}

// Keep the auto preview bounded even during exit. A manual expansion shows every line.
@Composable
private fun Modifier.thoughtWindow(enabled: Boolean): Modifier {
    if (!enabled) return this
    val limit = with(LocalDensity.current) { 84.sp.toDp() }
    return heightIn(max = limit).clipToBounds()
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            if (size.height >= limit.toPx() - 1f) drawRect(
                brush = Brush.verticalGradient(0f to Color.Transparent, .35f to Color.Black),
                blendMode = BlendMode.DstIn
            )
        }
}

// Never instantiate a tool, media player, browser, or interactive preview from reasoning.
@Composable
private fun ThoughtContent(text: String) {
    val type = ChatType.thinking
    val ink = messageInk() ?: return
    val latest by rememberUpdatedState(text)
    val blocks by produceState<List<MarkdownBlock>?>(null) {
        snapshotFlow { latest }.conflate().collect { source ->
            value = withContext(Dispatchers.Default) {
                parseMarkdownBlocks(source).takeIf { parts ->
                    parts.isNotEmpty() && parts.all {
                        it.isSelectableText || it is MarkdownBlock.Code || it is MarkdownBlock.HorizontalRule
                    }
                }
            }
        }
    }
    val parts = blocks
    if (parts == null) {
        Text(text, style = type.body, color = ink.body, modifier = Modifier.fillMaxWidth())
        return
    }
    parts.forEachIndexed { index, block ->
        if (index != 0) Spacer(Modifier.height(blockGap(parts[index - 1], block)))
        if (block is MarkdownBlock.Code) {
            Column(Modifier.fillMaxWidth().messagePanel(MaterialTheme.colorScheme.surfaceContainer, ink.border)) {
                Text(block.language.ifBlank { L.common.code }, style = type.code, color = ink.secondary,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp))
                HorizontalDivider(thickness = .5.dp, color = ink.border)
                Text(block.code, style = type.code, color = ink.base, softWrap = false,
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 11.dp))
            }
        } else {
            MarkdownBlockView(block)
        }
    }
}
