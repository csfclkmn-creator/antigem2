package ai.antigem.data.agent.queue

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
abstract class QueueFiles(private val dir: File) : QueueStorage {
    private val file = File(dir, "index.json")
    protected val json = Json { ignoreUnknownKeys = true }
    private val idPattern = Regex("[a-f0-9-]{36}")

    override suspend fun load(): List<ChatQueue> = withContext(Dispatchers.IO) {
        if (!settings().persist) {
            dir.deleteRecursively()
            return@withContext emptyList()
        }
        try {
            file.inputStream().use {
                if (it.channel.size() > 6L * 1024 * 1024) throw IOException("Oversized queue index")
                json.decodeFromStream<List<ChatQueue>>(it).also { queues ->
                    if (!QueueLimits.valid(queues)) throw IOException("Invalid queue index")
                }
            }
        } catch (_: FileNotFoundException) {
            emptyList()
        } catch (e: IllegalArgumentException) {
            throw IOException(e)
        }
    }

    private fun media(item: PendingMessage, index: Int): File {
        if (!item.id.matches(idPattern)) throw IOException("Invalid message id")
        return File(dir, "${item.id}-$index.b64")
    }

    override suspend fun read(item: PendingMessage): PendingMessage = withContext(Dispatchers.IO) {
        if (item.media.isEmpty()) return@withContext item
        val attachments = item.attachments.mapIndexed { i, a ->
            val size = item.media[i] ?: return@mapIndexed a
            val src = media(item, i)
            if (src.length() != size.toLong()) throw IOException("Missing queued attachment")
            a.copy(base64 = src.readText(Charsets.US_ASCII))
        }
        item.copy(attachments = attachments)
    }

    override suspend fun save(queues: List<ChatQueue>, persist: Boolean): List<PendingMessage> = withContext(Dispatchers.IO) {
        // Saving disabled: keep only the bounded in-memory payloads of new messages. Already
        // spooled files remain usable until delivery, removal or process restart.
        val batch = Batch()
        val snapshot = queues.map { queue ->
            queue.copy(items = queue.items.map { batch.stage(it, persist) })
        }
        if (!persist || snapshot.isEmpty()) {
            if (file.exists() && !file.delete()) throw IOException("Could not remove queue index")
        }
        else file.writeSafely { json.encodeToStream(snapshot, it) }
        batch.cleanup()
        batch.staged
    }

    /** A desktop session can commit the draft and queue references in one index. */
    protected inner class Batch {
        val staged = mutableListOf<PendingMessage>()
        private val keep = mutableSetOf<String>()

        fun stage(item: PendingMessage, persist: Boolean): PendingMessage {
            item.media.keys.forEach { keep += media(item, it).name }
            if (!persist || item.attachments.none { !it.base64.isNullOrEmpty() }) return item
            val sizes = mutableMapOf<Int, Int>()
            val attachments = item.attachments.mapIndexed { i, a ->
                val data = a.base64?.takeIf { it.isNotEmpty() } ?: return@mapIndexed a
                val dst = media(item, i)
                dst.writeSafely { out ->
                    val writer = out.bufferedWriter(Charsets.US_ASCII)
                    writer.write(data)
                    writer.flush()
                }
                sizes[i] = data.length
                keep += dst.name
                a.copy(base64 = null)
            }
            return item.copy(attachments = attachments, media = sizes).also { staged.add(it) }
        }

        // Old files are removed only after the new index is committed.
        fun cleanup() {
            dir.listFiles()?.forEach {
                if (it.name.endsWith(".tmp") || (it.name.endsWith(".b64") && it.name !in keep)) it.delete()
            }
        }
    }

    protected open fun replace(temp: File, target: File) {
        if (!temp.renameTo(target)) throw IOException("Cannot replace queue file")
    }

    /** Rename within the same private directory so a crash leaves the previous file intact. */
    private inline fun File.writeSafely(write: (java.io.FileOutputStream) -> Unit) {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create queue directory")
        val temp = File(dir, "$name.tmp")
        try {
            temp.outputStream().use {
                write(it)
                it.fd.sync()
            }
            replace(temp, this)
        } catch (e: Exception) {
            temp.delete()
            throw IOException(e)
        }
    }
}
