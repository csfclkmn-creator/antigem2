package ai.antigem.ui.components

import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType

/** What a tool card shows of an output: its start, and whether (and how) it was shortened. */
class ToolOutputPreview(
    val text: String,
    /** Lines of the output shown (all of them when only long lines were cut). */
    val shownLines: Int,
    val totalLines: Int,
    /** Something is not shown: lines after [shownLines], or the end of very long lines. */
    val shortened: Boolean
)

/** Lines a tool card shows before "Open full output". */
private const val PREVIEW_MAX_LINES = 200
/** Characters a tool card shows at most (one very long line counts too). */
private const val PREVIEW_MAX_CHARS = 20_000
/** A line longer than this is cut in the card (the dialog shows all of it). */
private const val PREVIEW_MAX_LINE_CHARS = 2_000
/** The dialog cuts a longer line into rows of this size, so no single row is huge to lay out. */
private const val DIALOG_MAX_ROW_CHARS = 4_000

internal fun countLines(text: String): Int {
    var n = 1
    for (c in text) if (c == '\n') n++
    return n
}

/**
 * The start of [output] for a tool card: at most [PREVIEW_MAX_LINES] lines and [PREVIEW_MAX_CHARS] characters, each
 * line cut at [PREVIEW_MAX_LINE_CHARS]. A short output comes back as it is (the very same string).
 */
fun toolOutputPreview(output: String): ToolOutputPreview {
    val total = countLines(output)
    if (output.length <= PREVIEW_MAX_CHARS && total <= PREVIEW_MAX_LINES) {
        var longLine = false
        var start = 0
        while (start <= output.length) {
            val end = output.indexOf('\n', start).let { if (it < 0) output.length else it }
            if (end - start > PREVIEW_MAX_LINE_CHARS) { longLine = true; break }
            start = end + 1
        }
        if (!longLine) return ToolOutputPreview(output, total, total, shortened = false)
    }
    val out = StringBuilder(minOf(output.length, PREVIEW_MAX_CHARS) + 64)
    var shown = 0
    var cut = false
    var start = 0
    while (start <= output.length && shown < PREVIEW_MAX_LINES && out.length < PREVIEW_MAX_CHARS) {
        val end = output.indexOf('\n', start).let { if (it < 0) output.length else it }
        if (shown > 0) out.append('\n')
        val room = minOf(PREVIEW_MAX_LINE_CHARS, PREVIEW_MAX_CHARS - out.length).coerceAtLeast(0)
        if (end - start > room) {
            out.append(output, start, start + room).append('…')
            cut = true
        } else {
            out.append(output, start, end)
        }
        shown++
        if (end >= output.length) break
        start = end + 1
    }
    return ToolOutputPreview(out.toString(), shown, total, shortened = cut || shown < total)
}

/** [output] as the dialog's rows: one per line, a very long line cut into several (a trailing \r is dropped). */
internal fun toolOutputRows(output: String): List<String> {
    val rows = ArrayList<String>()
    var start = 0
    while (start <= output.length) {
        var end = output.indexOf('\n', start).let { if (it < 0) output.length else it }
        val next = end + 1
        if (end > start && output[end - 1] == '\r') end--
        var s = start
        if (end - s <= DIALOG_MAX_ROW_CHARS) {
            rows.add(output.substring(s, end))
        } else {
            while (s < end) {
                val e = minOf(end, s + DIALOG_MAX_ROW_CHARS)
                rows.add(output.substring(s, e))
                s = e
            }
        }
        if (next > output.length) break
        start = next
    }
    return rows
}

// Some agents send a path, others just the filename and an optional range.
// Unknown extensions use the same general tokenizer as unlabelled code fences.
internal fun ToolCall.readLanguage(): String? {
    if (toolType != ToolType.VIEW_FILE || images.isNotEmpty() || detailPending ||
        status == "FAILED" || status == "TERMINATED" || status == "REJECTED" ||
        status == "PENDING_APPROVAL" || (exitCode != null && exitCode != 0)) return null
    val name = (filePath?.takeIf { it.isNotBlank() } ?: command.replace(LINE_RANGE, ""))
        .substringAfterLast('/').substringBefore('?').substringBefore('#').trim().lowercase()
    return when (val ext = name.substringAfterLast('.', name)) {
        "mjs", "cjs" -> "js"
        "mts", "cts" -> "ts"
        "kts" -> "kt"
        "pyi", "pyw" -> "py"
        "zsh", "fish" -> "sh"
        else -> ext
    }
}
