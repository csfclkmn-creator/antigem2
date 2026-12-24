// Adapted from Mangi-11/Eta 0fbbd4b, MarkdownStyle.kt and MarkdownContent.kt,
// GPL-3.0, 2026-12-15. AntiGem keeps one lazy item per parsed block.
package ai.antigem.ui.components

import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Shared rich views retain their own margins outside the chat.
@Composable
internal fun Modifier.blockMargin(vertical: Dp): Modifier =
    if (LocalChatType.current == null) padding(vertical = vertical) else this

internal val MarkdownBlock.isWork: Boolean
    get() = this is MarkdownBlock.AgentThought || this is MarkdownBlock.AgentTool

private val MarkdownBlock.listDepth: Int?
    get() = when (this) {
        is MarkdownBlock.Bullet -> indent
        is MarkdownBlock.Numbered -> indent
        is MarkdownBlock.Task -> indent
        else -> null
    }

internal val MarkdownBlock.continuation: Int
    get() = when (this) {
        is MarkdownBlock.Code -> indent
        is MarkdownBlock.Math -> indent
        is MarkdownBlock.Blockquote -> indent
        is MarkdownBlock.Alert -> indent
        is MarkdownBlock.Table -> indent
        is MarkdownBlock.Paragraph -> indent
        else -> 0
    }

@Composable
internal fun blockGap(previous: MarkdownBlock?, current: MarkdownBlock): Dp {
    val type = LocalChatType.current ?: return 0.dp
    return LocalDensity.current.markdownGap(previous, current, thinking = type === ChatType.thinking)
}

internal fun Density.markdownGap(previous: MarkdownBlock?, current: MarkdownBlock, thinking: Boolean): Dp {
    if (previous == null) return 0.dp
    val before = previous.listDepth
    val depth = current.listDepth
    if (before != null && depth != null && depth <= before) {
        return if (thinking) 4.dp else 6.dp
    }
    if (previous.isWork && current.isWork) return 0.dp
    val gap = when {
        current.continuation > 0 || (before != null && depth != null) -> {
            val structured = (previous.continuation > 0 && previous !is MarkdownBlock.Paragraph) ||
                (current.continuation > 0 && current !is MarkdownBlock.Paragraph)
            if (structured) (if (thinking) 6f else 8f) else (if (thinking) 3.5f else 5f)
        }
        else -> (if (thinking) .75f else 1f) * when {
            previous is MarkdownBlock.HorizontalRule || current is MarkdownBlock.HorizontalRule -> 16f
            previous is MarkdownBlock.Header && current is MarkdownBlock.Header -> 8f
            current is MarkdownBlock.Header -> when (current.level) {
                1 -> 22f
                2 -> 20f
                else -> 16f
            }
            previous is MarkdownBlock.Header -> if (current is MarkdownBlock.Math) 10f else 6f
            previous is MarkdownBlock.Math && current is MarkdownBlock.Math -> 12f
            previous is MarkdownBlock.Math || current is MarkdownBlock.Math -> 14f
            previous is MarkdownBlock.Paragraph && depth != null -> 8f
            previous is MarkdownBlock.Paragraph && current is MarkdownBlock.Paragraph -> 11f
            else -> 13f
        }
    }
    return gap.sp.toDp()
}

// Keep AntiGem's selectable marker text and draw a consistent geometric mark over it.
internal fun Modifier.bullet(ink: MessageInk, depth: Int) =
    padding(end = 6.dp).widthIn(min = 14.dp).drawBehind {
        val diameter = (if (ink.thinking) 4.dp else 5.dp).toPx()
        val inset = 2.dp.toPx() + diameter / 2
        val center = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - inset else inset, size.height * .52f)
        when (depth % 3) {
            0 -> drawCircle(ink.marker, diameter / 2, center)
            1 -> drawCircle(ink.marker, diameter / 2, center, style = Stroke(1.2.dp.toPx()))
            else -> {
                val side = (if (ink.thinking) 3.5.dp else 4.dp).toPx()
                drawRoundRect(ink.marker, center - Offset(side / 2, side / 2), Size(side, side), CornerRadius(1.dp.toPx()))
            }
        }
    }
