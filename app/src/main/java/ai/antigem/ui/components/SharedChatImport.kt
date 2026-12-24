package ai.antigem.ui.components

import ai.antigem.domain.chat.TrajectoryEngine
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import android.util.Base64
import exa.language_server_pb.Step
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.buffer
import okio.source
import org.json.JSONObject

private const val MAX_ARCHIVE_BYTES = 2L shl 30 // bridge restore limit
private const val MAX_RECORD_BYTES = 8L shl 20
private const val PAGE_BYTES = 512L shl 10
private const val PAGE_RECORDS = 120

/** Read only the beginning before consent. The exporting bridge puts manifest.json first. */
internal fun archiveTitle(prefix: ByteArray): String? = runCatching {
    ZipInputStream(prefix.inputStream()).use { zip ->
        if (zip.nextEntry?.name != "manifest.json") return@use null
        val source = zip.source().buffer()
        if (source.request(64L * 1024)) return@use null
        JSONObject(source.readUtf8()).optString("title").trim().take(80).ifBlank { null }
    }
}.getOrNull()

/** Copy once so even a one-shot content URI supports page seeks, retries and replacement. */
internal suspend fun stageSharedChat(input: InputStream, file: File, progress: (Long) -> Unit) {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    var reported = 0L
    file.outputStream().use { output ->
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            require(total <= MAX_ARCHIVE_BYTES) { "Chat exceeds the bridge restore limit" }
            output.write(buffer, 0, n)
            if (total - reported >= 1024 * 1024) {
                progress(total)
                reported = total
            }
        }
    }
    require(total > 0)
    progress(total)
}

/** A read-only JSONL preview retains file offsets, never the complete transcript or raw steps. */
class SharedConversationData private constructor(
    val title: String,
    private val file: File,
    private val offsets: List<Long>
) {
    val pageCount get() = offsets.size - 1
    internal fun oversized(page: Int) = offsets[page + 1] - offsets[page] > MAX_RECORD_BYTES
    internal fun discard() { file.delete() }

    companion object {
        internal suspend fun index(file: File, fallback: String): SharedConversationData {
            val offsets = mutableListOf(0L)
            var title = fallback
            var records = 0
            var position = 0L
            file.source().buffer().use { source ->
                while (!source.exhausted()) {
                    currentCoroutineContext().ensureActive()
                    // Seek past very large records in bounded chunks. Isolate them on their
                    // own pages so an oversized record cannot prevent reading the rest.
                    val start = position
                    do {
                        currentCoroutineContext().ensureActive()
                        val newline = source.indexOf('\n'.code.toByte(), 0L, 64L * 1024)
                        val size = if (newline < 0) minOf(source.buffer.size, 64L * 1024) else newline + 1
                        if (position == 0L && newline >= 0) {
                            val header = runCatching { JSONObject(source.peek().readUtf8(size)) }.getOrNull()
                            if (header != null && (header.optString("format") == "antigem_trajectory" || header.has("version"))) {
                                title = header.optString("title").take(256).ifBlank { fallback }
                                offsets[0] = size
                            }
                        }
                        source.skip(size)
                        position += size
                    } while (newline < 0 && !source.exhausted())
                    if (position == offsets[0]) continue
                    if (records > 0 && (records >= PAGE_RECORDS || position - offsets.last() > PAGE_BYTES)) {
                        offsets.add(start)
                        records = 0
                    }
                    records++
                }
            }
            require(records > 0) { "Empty shared chat" }
            offsets.add(position)
            return SharedConversationData(title, file, offsets)
        }
    }

    internal suspend fun readPage(page: Int): List<ChatMessage> {
        require(!oversized(page)) { "Shared chat record too large" }
        val start = offsets[page]
        val end = offsets[page + 1]
        val id = "shared_${file.name}_$page"
        val steps = mutableListOf<Step>()
        val messages = mutableListOf<ChatMessage>()
        file.inputStream().use { input ->
            input.channel.position(start)
            val source = input.source().buffer()
            var position = start
            while (position < end) {
                currentCoroutineContext().ensureActive()
                val newline = source.indexOf('\n'.code.toByte(), 0L, end - position)
                val bytes = if (newline < 0) end - position else newline
                val line = source.readUtf8(bytes).trim()
                if (newline >= 0) source.skip(1)
                position += bytes + if (newline < 0) 0 else 1
                if (line.isEmpty()) continue
                val json = try {
                    JSONObject(line)
                } catch (_: org.json.JSONException) {
                    // A damaged record must not hide the remaining messages on this page.
                    continue
                }
                when {
                    json.optString("type") == "proto_step" -> {
                        val data = Base64.decode(json.getString("data"), Base64.NO_WRAP)
                        steps.add(Step.ADAPTER.decode(data))
                    }
                    json.optString("type") == "chat_message" || json.has("role") -> {
                        val role = runCatching { MessageRole.valueOf(json.optString("role")) }.getOrDefault(MessageRole.ASSISTANT)
                        messages.add(ChatMessage(
                            id = "${id}_$position",
                            conversationId = id,
                            role = role,
                            content = json.optString("content", json.optString("text", "")),
                            createdAt = json.optLong("createdAt", json.optLong("timestamp", System.currentTimeMillis()))
                        ))
                    }
                }
            }
        }
        return if (steps.isEmpty()) messages else TrajectoryEngine().ingestStepsDirect(steps, id)
    }
}
