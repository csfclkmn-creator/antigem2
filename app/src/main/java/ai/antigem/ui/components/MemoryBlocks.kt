package ai.antigem.ui.components

/** Agent memory: the ```antigem-memory blocks agents write in their replies (the bridge saves them, the chat shows a chip). */
object MemoryBlocks {
    const val LANG = "antigem-memory"

    private val block = Regex("(?m)^[ \\t]*```$LANG[^\\n]*\\n[\\s\\S]*?^[ \\t]*```[ \\t]*$\\n?")

    /** A reply without its memory blocks. */
    fun strip(text: String): String = if (!text.contains(LANG)) text else block.replace(text, "").replace(Regex("\\n{3,}"), "\n\n")

    data class Info(
        val file: String,
        val description: String,
        val delete: Boolean,
        /** always | passive | "" (not given) */
        val mode: String = "",
        /** global | project | "" (not given) */
        val scope: String = "",
        /** The memory's text (after "---"). */
        val text: String = ""
    )

    private val knownKeys = setOf("file", "name", "mode", "scope", "description", "delete")

    /** What the block asks for, read the way the bridge reads it ("key: value" lines, then "---", then the text). */
    fun parse(body: String): Info {
        var file = ""
        var description = ""
        var delete = false
        var mode = ""
        var scope = ""
        val lines = body.replace("\r", "").trim().lines()
        var textFrom = lines.size
        for ((i, raw) in lines.withIndex()) {
            val line = raw.trim()
            if (line == "---") { textFrom = i + 1; break }
            if (line.isEmpty()) continue
            val k = line.substringBefore(':', "").trim().lowercase()
            if (k !in knownKeys) { textFrom = i; break }
            val v = line.substringAfter(':', "").trim()
            when (k) {
                "file", "name" -> file = v
                "description" -> description = v
                "delete" -> delete = v.equals("true", true) || v.equals("yes", true)
                "mode" -> mode = when (v.lowercase()) {
                    "always", "pinned", "default", "always-on" -> "always"
                    "passive", "on-demand", "on demand", "relevant" -> "passive"
                    else -> ""
                }
                "scope" -> scope = when (v.lowercase()) {
                    "global", "all", "all projects", "user", "everywhere" -> "global"
                    "project", "this project", "local" -> "project"
                    else -> ""
                }
            }
        }
        val text = if (textFrom < lines.size) lines.drop(textFrom).joinToString("\n").trim() else ""
        return Info(file.removeSuffix(".md"), description, delete, mode, scope, text)
    }
}
