package ai.antigem.ui.components

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownGapTest {
    private val paragraph = MarkdownBlock.Paragraph("Text")
    private val title = MarkdownBlock.Header(1, "Title")
    private val math = MarkdownBlock.Math("x")
    private val bullet = MarkdownBlock.Bullet(0, "Item")

    @Test fun blockPairsRespectPrecedenceAndScaleWithTheMessageFont() {
        val pairs = listOf(
            Triple(null, paragraph, 0f),
            Triple(paragraph, paragraph, 11f),
            Triple(paragraph, title, 22f),
            Triple(paragraph, title.copy(level = 2), 20f),
            Triple(paragraph, title.copy(level = 6), 16f),
            Triple(title, title.copy(level = 2), 8f),
            Triple(title, paragraph, 6f),
            Triple(title, math, 10f),
            Triple(math, math, 12f),
            Triple(math, paragraph, 14f),
            Triple(MarkdownBlock.HorizontalRule, title, 16f),
            Triple(paragraph, bullet, 8f),
            Triple(bullet, paragraph, 13f)
        )
        for (scale in listOf(.8f, 1f, 1.6f)) with(Density(2f, scale)) {
            for ((before, after, gap) in pairs) {
                val pair = "$before to $after at $scale"
                assertEquals(pair, gap.sp.toDp(), markdownGap(before, after, thinking = false))
                assertEquals(pair, (gap * .75f).sp.toDp(), markdownGap(before, after, thinking = true))
            }
        }
    }

    @Test fun siblingsKeepFixedGapsWhileNestedContentUsesCompactTextSpacing() {
        with(Density(3f, .8f)) {
            val nested = MarkdownBlock.Task(true, "Nested", indent = 1)
            val number = MarkdownBlock.Numbered("2", "Next")
            val code = MarkdownBlock.Code("kt", "val n = 1", indent = 1)
            val continuation = paragraph.copy(indent = 1)
            assertEquals(6.dp, markdownGap(bullet, number, thinking = false))
            assertEquals(4.dp, markdownGap(nested, number, thinking = true))
            assertEquals(5.sp.toDp(), markdownGap(bullet, nested, thinking = false))
            assertEquals(3.5.sp.toDp(), markdownGap(nested, continuation, thinking = true))
            assertEquals(8.sp.toDp(), markdownGap(nested, code, thinking = false))
            assertEquals(6.sp.toDp(), markdownGap(code, continuation, thinking = true))
            val thought = MarkdownBlock.AgentThought("Working")
            assertEquals(0.dp, markdownGap(thought, thought, thinking = false))
        }
    }
}
