package ai.antigem.ui.components

import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import ai.antigem.theme.ThemeManager
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

// Tokenize the original code before adding line numbers. The visible string and
// gutter width stay identical to numberLines(), including a final empty line.
private fun AnnotatedString.withLineNumbers(first: Int): AnnotatedString {
    val source = this
    val (numbered, gutter) = numberLines(text, first)
    val muted = SpanStyle(color = Color.Gray)
    return buildAnnotatedString {
        var start = 0
        var margin = 0
        while (true) {
            val end = source.text.indexOf('\n', start).let { if (it < 0) source.length else it }
            withStyle(muted) { append(numbered, margin, margin + gutter) }
            if (end > start) append(source.subSequence(start, end))
            if (end == source.length) break
            append('\n')
            margin += gutter + end - start + 1
            start = end + 1
        }
    }
}

@Composable
internal fun rememberReadPreview(
    plain: AnnotatedString, source: String, language: String, first: Int?
): State<AnnotatedString> {
    val ink = ThemeManager.colors
    // Reset the displayed text immediately on a stream delta, fold or palette change.
    return key(source, language, first, ink) {
        produceState(plain) {
            value = withContext(Dispatchers.Default) {
                val code = CodeBlockCache.getOrCompute(source, language, ink).fullText
                if (first == null) code else code.withLineNumbers(first)
            }
        }
    }
}

// Keep the full viewer lazy. Align batches to stable boundaries so scrolling
// within a batch needs no new work and returning to it hits the shared cache.
@Composable
internal fun rememberReadRows(
    rows: List<String>, longest: Int, language: String, list: LazyListState
): State<Map<Int, AnnotatedString>> {
    val ink = ThemeManager.colors
    val batchSize = (20_000 / (longest + 1)).coerceIn(1, 64)
    // Avoid hashing the entire row list as a composition key on every update.
    val session = remember(rows, language, list, ink) { Any() }
    return key(session) {
        produceState<Map<Int, AnnotatedString>>(emptyMap()) {
            snapshotFlow {
                val visible = list.layoutInfo.visibleItemsInfo
                val first = visible.firstOrNull()?.index ?: 0
                val last = visible.lastOrNull()?.index ?: first
                (first / batchSize)..(last / batchSize)
            }.collectLatest { batches ->
                value = withContext(Dispatchers.Default) {
                    buildMap {
                        for (batch in batches) {
                            val start = batch * batchSize
                            val end = minOf(start + batchSize, rows.size)
                            if (start >= end) continue
                            val text = rows.subList(start, end).joinToString("\n")
                            val code = CodeBlockCache.getOrCompute(text, language, ink).fullText
                            var offset = 0
                            for (i in start until end) {
                                val stop = offset + rows[i].length
                                put(i, code.subSequence(offset, stop))
                                offset = stop + 1
                            }
                        }
                    }
                }
            }
        }
    }
}
