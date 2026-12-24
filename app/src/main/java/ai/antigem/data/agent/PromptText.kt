package ai.antigem.data.agent

import ai.antigem.domain.model.ChatAttachment

/** Pure text helpers shared by PromptExpansion, AttachedFiles and portable agent backends. */
internal object PromptText {
    private const val TAG = "antigem-expansion"
    private val BLOCK = Regex("<$TAG command=\"([^\"]*)\">[\\s\\S]*?</$TAG>")
    private val ATTACHED_FILES = Regex("<attached-files>[\\s\\S]*?</attached-files>")

    fun collapse(text: String): String =
        if (!text.contains("<$TAG ")) text else BLOCK.replace(text) { unescape(it.groupValues[1]) }

    fun cleanTitle(title: String): String {
        if (!title.contains("<$TAG") && !title.contains("<attached-files>")) return title
        return collapse(title)
            .replace(ATTACHED_FILES, "")
            .substringBefore("<$TAG")
            .substringBefore("<attached-files>")
            .trim()
    }

    fun escape(value: String): String =
        value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    fun unescape(value: String): String =
        value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
}

/** Portable parser for hidden `<attached-files>` blocks in user prompts. */
internal object AttachedFileBlocks {
    private const val OCTET = "application/octet-stream"
    private const val ORIGINAL_NOTE = "full-size original of an image attached above"

    class Ref(val path: String, val mimeType: String, val size: Long, val originalOfImage: Boolean = false)

    private val BLOCK = Regex("""\s*<attached-files>\n([\s\S]*?)\n?</attached-files>\s*""")
    private val LINE = Regex("""^- (?:`(.+)`|(/.+)) \(([^,()]+), (\d+) bytes(?:, ([^()]*))?\)$""")

    fun parse(text: String): List<Ref> {
        if (!text.contains("<attached-files>")) return emptyList()
        return BLOCK.findAll(text).flatMap { it.groupValues[1].lines() }.mapNotNull { line ->
            LINE.find(line.trim())?.let { m ->
                val path = m.groupValues[1].ifBlank { m.groupValues[2] }
                Ref(path, m.groupValues[3].trim(), m.groupValues[4].toLongOrNull() ?: 0, m.groupValues[5].contains(ORIGINAL_NOTE))
            }
        }.toList()
    }

    fun extract(text: String, idPrefix: String, rawUrl: (String) -> String): Pair<String, List<ChatAttachment>> {
        if (!text.contains("<attached-files>")) return text to emptyList()
        val cards = parse(text).filter { !it.originalOfImage }.mapIndexed { i, r ->
            ChatAttachment(
                id = "${idPrefix}_file_$i",
                name = r.path.trimEnd('/').substringAfterLast('/'),
                path = r.path,
                isImage = false,
                size = r.size,
                mimeType = r.mimeType,
                url = rawUrl(r.path),
                reference = true
            )
        }
        return BLOCK.replace(text, "\n\n").trim() to cards
    }

    fun fallbackMimeOf(name: String): String = when (name.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        "json" -> "application/json"
        "txt", "log" -> "text/plain"
        "md" -> "text/markdown"
        "html", "htm" -> "text/html"
        "csv" -> "text/csv"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        else -> OCTET
    }
}
