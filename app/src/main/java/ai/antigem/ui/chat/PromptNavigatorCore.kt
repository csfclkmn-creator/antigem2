package ai.antigem.ui.chat

import androidx.compose.runtime.Immutable
import java.util.Arrays

/** Where the top of the chat is among its prompts: [current] is 1-based (0 = before the first). */
@Immutable
internal data class PromptPosition(
    val current: Int,
    val total: Int,
    val previousRow: Int,
    val nextRow: Int,
)

internal fun promptRowPosition(prompts: IntArray, topIndex: Int, topOffset: Int): PromptPosition {
    val found = Arrays.binarySearch(prompts, topIndex)
    val atOrAbove = if (found >= 0) found + 1 else -(found + 1)
    val previousRow = when {
        // A prompt is the top row but scrolled partly away: "previous" brings back its start.
        found >= 0 && topOffset > 0 -> prompts[found]
        found >= 0 -> if (found > 0) prompts[found - 1] else -1
        else -> if (atOrAbove > 0) prompts[atOrAbove - 1] else -1
    }
    val nextRow = if (atOrAbove < prompts.size) prompts[atOrAbove] else -1
    return PromptPosition(atOrAbove, prompts.size, previousRow, nextRow)
}

private val PROMPT_WHITESPACE = Regex("\\s+")

internal fun promptPreviewText(content: String, hasAttachments: Boolean, attachmentFallback: String): String {
    // Only scan the leading slice so a huge pasted prompt never stalls the UI thread.
    val preview = content.take(300).trim().replace(PROMPT_WHITESPACE, " ")
    return preview.ifEmpty { if (hasAttachments) "📎 $attachmentFallback" else "" }
}
