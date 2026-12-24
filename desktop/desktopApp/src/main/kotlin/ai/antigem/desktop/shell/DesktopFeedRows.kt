package ai.antigem.desktop.shell

import ai.antigem.data.agent.PromptText
import ai.antigem.desktop.render.buildMessageContentForMarkdown
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.ui.chat.FeedRow
import ai.antigem.ui.chat.FeedWindow
import ai.antigem.ui.chat.OLDER_LOADER_KEY
import ai.antigem.ui.components.MarkdownBlock
import ai.antigem.ui.components.MemoryBlocks
import ai.antigem.ui.components.parseMarkdownBlocks
import androidx.compose.runtime.Immutable

private val THOUGHT_BLOCK = Regex("""<!-- thought(?::streaming)? -->[\s\S]*?<!-- /thought -->""")
private val TOOL_MARKER = Regex("""<!-- tool_call:[^>]+ -->""")
private val ERROR_BLOCK = Regex("""<!-- error -->\s*([\s\S]*?)\s*<!-- /error -->""")

/** Parsed desktop feed row: rich Markdown blocks are computed once per changed message on the row worker. */
@Immutable
internal class DesktopMessageRow(val message: ChatMessage) : FeedRow {
    override val key = "message_${message.id}"
    override val contentType = message.role.name
    val inUse = message.isStreaming || message.toolCalls.any {
        it.status == "RUNNING" || it.status == "PENDING_APPROVAL" || it.status == "AWAITING_CHOICE"
    }
    val text = if (message.role == MessageRole.USER) PromptText.collapse(message.content) else message.content
        .replace(THOUGHT_BLOCK, "")
        .replace(TOOL_MARKER, "")
        .replace(ERROR_BLOCK) { match -> "Error: " + match.groupValues[1] }
        .trim()
    val copyableText: String = if (message.role == MessageRole.USER) text else MemoryBlocks.strip(text).trim()
    val blocks: List<MarkdownBlock> = if (message.role == MessageRole.USER) {
        emptyList()
    } else {
        parseMarkdownBlocks(buildMessageContentForMarkdown(message), message.toolCalls)
    }
}

internal object DesktopOlderLoader : FeedRow {
    override val key = OLDER_LOADER_KEY
    override val contentType = "OLDER_LOADER"
}

/** Never chain snapshots. Successive tokens share one immutable prefix and replace just the live row. */
internal class DesktopFeedRows(
    val prefix: List<FeedRow>,
    val last: DesktopMessageRow,
    private val prefixInUse: Boolean = prefix.any { it is DesktopMessageRow && it.inUse },
) : AbstractList<FeedRow>() {
    val inUse get() = prefixInUse || last.inUse
    override val size = prefix.size + 1
    override fun get(index: Int): FeedRow = if (index == prefix.size) last else prefix[index]

    private fun unchangedPrefix(messages: List<ChatMessage>, from: Int, loader: Boolean): Boolean {
        val offset = if (loader) 1 else 0
        if (size != messages.size - from + offset || (first() === DesktopOlderLoader) != loader ||
            last.message.id != messages.last().id) return false
        // A late tool detail or approval can change an earlier message at the same size.
        for (i in from until messages.lastIndex) {
            if ((prefix[i - from + offset] as DesktopMessageRow).message !== messages[i]) return false
        }
        return true
    }

    companion object {
        fun build(
            messages: List<ChatMessage>,
            top: String?,
            older: Boolean,
            previous: DesktopFeedRows? = null,
        ): DesktopFeedRows {
            val from = if (top == null) 0 else messages.indexOfLast { it.id == top }.coerceAtLeast(0)
            val loader = from > 0 || older
            if (previous != null && previous.unchangedPrefix(messages, from, loader)) {
                return if (previous.last.message === messages.last()) previous
                else DesktopFeedRows(previous.prefix, DesktopMessageRow(messages.last()), previous.prefixInUse)
            }
            val parsed = previous?.filterIsInstance<DesktopMessageRow>()?.associateBy { it.message.id }.orEmpty()
            val rows = ArrayList<FeedRow>(messages.size - from + 1)
            if (loader) rows.add(DesktopOlderLoader)
            val seen = HashSet<String>()
            // In an overlapping page the newer copy is authoritative.
            for (i in messages.lastIndex downTo from) {
                val msg = messages[i]
                if (!seen.add(msg.id)) continue
                rows.add(parsed[msg.id]?.takeIf { it.message == msg } ?: DesktopMessageRow(msg))
            }
            rows.subList(if (loader) 1 else 0, rows.size).reverse()
            val last = rows.removeAt(rows.lastIndex) as DesktopMessageRow
            return DesktopFeedRows(rows, last)
        }
    }
}

/** Window-local warm reentry. Never retain the full list via subList, an active decision or a live stream. */
internal class DesktopFeedTails {
    private val kept = LinkedHashMap<String, DesktopFeedRows>()

    fun take(id: String) = kept.remove(id)

    fun keep(id: String, rows: DesktopFeedRows) {
        if (rows.inUse) return
        var chars = 0L
        val newest = ArrayList<DesktopMessageRow>()
        for (i in rows.indices.reversed()) {
            val row = rows[i] as? DesktopMessageRow ?: break
            val m = row.message
            if (m.conversationId != id || m.attachments.any { it.base64 != null }) return
            chars += m.content.length.toLong() + (m.thoughtText?.length ?: 0) +
                (m.rawContent?.length ?: 0) + (m.rawPayload?.length ?: 0)
            for (tool in m.toolCalls) {
                if (tool.images.isNotEmpty()) return
                chars += tool.command.length.toLong() + tool.output.length
            }
            if (chars > (1L shl 20)) return
            newest.add(row)
            if (newest.size >= FeedWindow.START_MESSAGES && m.role == MessageRole.USER) break
        }
        newest.reverse()
        val last = newest.removeAt(newest.lastIndex)
        kept[id] = DesktopFeedRows(newest, last)
        while (kept.size > 3) kept.remove(kept.keys.first())
    }
}
