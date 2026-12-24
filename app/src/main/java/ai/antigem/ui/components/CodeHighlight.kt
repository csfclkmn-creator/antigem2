package ai.antigem.ui.components

import ai.antigem.theme.SharedThemeState
import ai.antigem.theme.ThemeColors
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.util.regex.Pattern

/**
 * Thread-safe, byte-budgeted LRU cache shared between Android and Desktop without pulling Android's LruCache into JVM code.
 */
internal class ByteLruCache<K : Any, V : Any>(
    private val maxBytes: Int,
    private val sizeOf: (K, V) -> Int
) {
    private val map = LinkedHashMap<K, V>(32, 0.75f, true)
    private var currentBytes = 0L

    @Synchronized
    fun get(key: K): V? = map[key]

    @Synchronized
    fun put(key: K, value: V): V? {
        val entrySize = sizeOf(key, value).coerceAtLeast(1)
        val previous = map.remove(key)
        if (previous != null) {
            currentBytes -= sizeOf(key, previous).coerceAtLeast(1)
        }
        if (entrySize <= maxBytes) {
            map[key] = value
            currentBytes += entrySize
            trimLocked(maxBytes.toLong())
        }
        return previous
    }

    @Synchronized
    fun trimToSize(targetBytes: Int) {
        trimLocked(targetBytes.coerceAtLeast(0).toLong())
    }

    @Synchronized
    fun evictAll() {
        map.clear()
        currentBytes = 0L
    }

    @Synchronized
    fun sizeBytes(): Long = currentBytes

    @Synchronized
    fun count(): Int = map.size

    private fun trimLocked(limit: Long) {
        val iter = map.entries.iterator()
        while (currentBytes > limit && iter.hasNext()) {
            val eldest = iter.next()
            currentBytes -= sizeOf(eldest.key, eldest.value).coerceAtLeast(1)
            iter.remove()
        }
        if (map.isEmpty()) currentBytes = 0L
    }
}

const val CODE_PREVIEW_LINES = 10

/** A tagged html block shorter than this (and without a page's own parts) is a snippet: no Preview tab. */
const val PREVIEW_MIN_LINES = 8

/**
 * Checks whether a code block is runnable / previewable as an interactive Web/HTML/SVG Artifact (Android preview tab).
 */
fun isPreviewableCode(code: String, language: String): Boolean {
    val lang = language.lowercase().trim()
    val trimmed = code.trim()
    // a whole page or drawing, or markup with its own script or style: always worth a preview
    val whole = trimmed.startsWith("<!DOCTYPE html", ignoreCase = true) ||
            trimmed.startsWith("<html", ignoreCase = true) ||
            trimmed.startsWith("<svg", ignoreCase = true) ||
            (trimmed.contains("<script", ignoreCase = true) && trimmed.contains("</script>", ignoreCase = true)) ||
            (trimmed.contains("<style", ignoreCase = true) && trimmed.contains("</style>", ignoreCase = true))
    if (whole) return true
    // a drawing often starts with its xml header, a comment or a doctype before the <svg> tag
    if (lang == "svg") return trimmed.contains("<svg", ignoreCase = true)
    // a short snippet (a tag or two in an explanation) and plain xml (a config, a layout) stay plain code blocks
    if (lang in listOf("html", "htm", "xhtml", "web", "webapp")) {
        return trimmed.contains("<body", ignoreCase = true) || trimmed.count { it == '\n' } + 1 >= PREVIEW_MIN_LINES
    }
    return false
}

data class CachedCodeBlock(
    val fullText: AnnotatedString,
    val previewText: AnnotatedString,
    val lineCount: Int,
    val isLongCode: Boolean
)

object CodeBlockCache {
    /** Blocks longer than this are highlighted off the main thread (see CodeBlock). */
    const val ASYNC_HIGHLIGHT_CHARS = 40_000

    /** Room for highlighted blocks, in estimated bytes: hundreds of normal blocks, only a few giant ones. */
    private const val MAX_BYTES = 16 * 1024 * 1024

    /** The exact code and language (not a hash: two blocks whose hashes collide never share a result). */
    private data class Key(val code: String, val language: String, val ink: ThemeColors)

    private val cache = ByteLruCache<Key, CachedCodeBlock>(MAX_BYTES) { key, value -> estimateBytes(key, value) }

    private fun estimateBytes(key: Key, value: CachedCodeBlock): Int {
        // the key's text, the highlighted text and its preview (2 bytes a char at most), plus each colour span
        val chars = key.code.length.toLong() + value.fullText.length + (if (value.isLongCode) value.previewText.length else 0)
        val spans = value.fullText.spanStyles.size.toLong() + (if (value.isLongCode) value.previewText.spanStyles.size else 0)
        return (chars * 2 + spans * 48 + 64).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    private fun keyOf(code: String, language: String, ink: ThemeColors) = Key(code, language.lowercase().trim(), ink)

    fun prewarm(code: String, language: String) {
        getOrCompute(code, language)
    }

    /** The highlighted block when it is cached, without computing it. */
    fun getIfPresent(code: String, language: String, ink: ThemeColors = SharedThemeState.colors): CachedCodeBlock? = cache.get(keyOf(code, language, ink))

    /** [code] without colours (instant), shown while a very long block is highlighted in the background. */
    fun plain(code: String): CachedCodeBlock = split(AnnotatedString(code))

    fun getOrCompute(code: String, language: String, ink: ThemeColors = SharedThemeState.colors): CachedCodeBlock {
        val key = keyOf(code, language, ink)
        val hit = cache.get(key)
        if (hit != null) return hit
        val cached = split(highlightSyntax(code, key.language, ink))
        cache.put(key, cached)
        return cached
    }

    /** Drops part of the cache (Android/Desktop memory pressure): [fraction] of the room is kept. */
    fun trim(fraction: Float) {
        cache.trimToSize((MAX_BYTES * fraction).toInt())
    }

    private fun split(full: AnnotatedString): CachedCodeBlock {
        val raw = full.text
        var lines = 1
        var endOfPreview = raw.length
        var i = 0
        while (i < raw.length) {
            if (raw[i] == '\n') {
                lines++
                if (lines == CODE_PREVIEW_LINES + 1) {
                    endOfPreview = i
                }
            }
            i++
        }
        val isLong = lines > CODE_PREVIEW_LINES
        val preview = if (isLong) full.subSequence(0, endOfPreview) else full
        return CachedCodeBlock(full, preview, lines, isLong)
    }
}

private val COMMENT_PY_SH = Pattern.compile("#.*", Pattern.MULTILINE)
private val COMMENT_SQL = Pattern.compile("(--.*|/\\*[\\s\\S]*?\\*/)", Pattern.MULTILINE)
private val COMMENT_GENERIC = Pattern.compile("(//.*|/\\*[\\s\\S]*?\\*/|#.*)", Pattern.MULTILINE)

private val STRING_PATTERN = Pattern.compile("(\"(\\\\.|[^\"\\\\])*\"|'(\\\\.|[^'\\\\])*'|`(\\\\.|[^`\\\\])*`)")
private val NUMBER_PATTERN = Pattern.compile("\\b(0x[0-9a-fA-F]+|\\d+(\\.\\d+)?([eE][+-]?\\d+)?[fFL]?)\\b")
private val ANNOTATION_PATTERN = Pattern.compile("@[A-Za-z0-9_.]+")

private val KOTLIN_KW_PATTERN = Pattern.compile("\\b(package|import|fun|val|var|class|interface|object|enum|return|if|else|when|for|while|do|try|catch|finally|throw|override|private|public|protected|internal|abstract|data|sealed|open|const|suspend|inline|is|as|in|by|companion|lateinit|typealias|this|super|null|true|false)\\b")
private val PYTHON_KW_PATTERN = Pattern.compile("\\b(def|class|return|if|elif|else|for|while|try|except|finally|raise|import|from|as|with|lambda|async|await|yield|pass|break|continue|global|nonlocal|in|is|not|and|or|None|True|False|self|cls)\\b")
private val JS_KW_PATTERN = Pattern.compile("\\b(function|const|let|var|return|if|else|switch|case|default|for|while|do|try|catch|finally|throw|import|export|from|as|class|extends|interface|type|async|await|yield|new|this|super|null|undefined|true|false|typeof|instanceof|in|of|void)\\b")
private val SQL_KW_PATTERN = Pattern.compile("\\b(SELECT|FROM|WHERE|INSERT|INTO|UPDATE|DELETE|JOIN|LEFT|RIGHT|INNER|OUTER|FULL|ON|GROUP|BY|ORDER|HAVING|LIMIT|OFFSET|CREATE|TABLE|ALTER|DROP|INDEX|VIEW|AS|AND|OR|NOT|IN|IS|NULL|LIKE|BETWEEN|UNION|ALL|DISTINCT|COUNT|SUM|AVG|MIN|MAX|CASE|WHEN|THEN|ELSE|END)\\b", Pattern.CASE_INSENSITIVE)
private val GENERAL_KW_PATTERN = Pattern.compile("\\b(fun|val|var|class|interface|def|function|const|let|return|if|else|for|while|try|catch|finally|throw|import|package|public|private|protected|override|async|await|new|this|super|null|true|false|SELECT|FROM|WHERE)\\b")

private val TYPES_PATTERN = Pattern.compile("\\b(String|Int|Long|Float|Double|Boolean|Char|Byte|Short|List|Map|Set|Array|Any|Unit|Nothing|Throwable|Exception|Result|StateFlow|Flow|MutableStateFlow|Promise|Observable|void|int|float|double|bool|char|number|string|boolean|any|unknown|never|dict|tuple|str)\\b")
private val FUNCTION_PATTERN = Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)(?=\\s*\\()")

/**
 * Fast regex-based lexical tokenizer for syntax highlighting with precompiled patterns.
 */
internal fun highlightSyntax(code: String, lang: String, ink: ThemeColors): AnnotatedString {
    // a ```diff block: coloured like a file edit's card (added green, removed red)
    if (lang == "diff" || lang == "patch" || lang == "udiff") {
        return highlightDiff(code, DiffColors(
            addedText = ink.editorAddedText,
            addedBg = ink.editorAddedBg,
            removedText = ink.editorRemovedText,
            removedBg = ink.editorRemovedBg,
            hunk = ink.primary
        ), fileHeaders = true)
    }
    val builder = AnnotatedString.Builder(code)

    data class Span(val start: Int, val end: Int, val style: SpanStyle)
    val spans = mutableListOf<Span>()

    fun addMatches(pat: Pattern, style: SpanStyle) {
        try {
            val matcher = pat.matcher(code)
            while (matcher.find()) {
                spans.add(Span(matcher.start(), matcher.end(), style))
            }
        } catch (_: Exception) {}
    }

    // 1. Comments
    val commentPat = when (lang) {
        "python", "py", "bash", "sh", "shell", "yaml", "yml", "dockerfile" -> COMMENT_PY_SH
        "sql" -> COMMENT_SQL
        else -> COMMENT_GENERIC
    }
    addMatches(commentPat, SpanStyle(color = ink.syntaxComment, fontStyle = FontStyle.Italic))

    // 2. Strings
    addMatches(STRING_PATTERN, SpanStyle(color = ink.syntaxString))

    // 3. Numbers
    addMatches(NUMBER_PATTERN, SpanStyle(color = ink.syntaxNumber))

    // 4. Annotations
    addMatches(ANNOTATION_PATTERN, SpanStyle(color = ink.syntaxAnnotation, fontWeight = FontWeight.SemiBold))

    // 5. Keywords
    val kwPat = when (lang) {
        "kotlin", "kt" -> KOTLIN_KW_PATTERN
        "python", "py" -> PYTHON_KW_PATTERN
        "javascript", "js", "typescript", "ts", "jsx", "tsx" -> JS_KW_PATTERN
        "sql" -> SQL_KW_PATTERN
        else -> GENERAL_KW_PATTERN
    }
    addMatches(kwPat, SpanStyle(color = ink.syntaxKeyword, fontWeight = FontWeight.Bold))

    // 6. Types / Classes
    addMatches(TYPES_PATTERN, SpanStyle(color = ink.syntaxType, fontWeight = FontWeight.SemiBold))

    // 7. Function invocations
    try {
        val fnMatcher = FUNCTION_PATTERN.matcher(code)
        while (fnMatcher.find()) {
            spans.add(Span(fnMatcher.start(1), fnMatcher.end(1), SpanStyle(color = ink.syntaxFunction)))
        }
    } catch (_: Exception) {}

    // Apply default text color
    builder.addStyle(SpanStyle(color = ink.codeText), 0, code.length)

    // Apply all non-overlapping / prioritized spans
    spans.sortedWith(compareBy<Span> { it.start }.thenByDescending { it.end }).forEach { span ->
        val s = span.start.coerceIn(0, code.length)
        val e = span.end.coerceIn(0, code.length)
        if (s < e) {
            builder.addStyle(span.style, s, e)
        }
    }

    return builder.toAnnotatedString()
}
