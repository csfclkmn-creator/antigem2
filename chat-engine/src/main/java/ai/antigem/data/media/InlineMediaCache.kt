package ai.antigem.data.media

import ai.antigem.domain.model.ChatAttachment
import okio.ByteString
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.Collections

/** One cache per owner. Conversion runs on the owner's worker, never on the UI thread. */
abstract class InlineMediaCache {
    protected abstract val dir: File?
    protected abstract fun decode(source: InputStream): InputStream
    protected abstract fun otherExtension(mime: String): String?
    protected abstract fun publish(part: File, file: File)
    protected abstract fun report(error: IOException)
    protected open fun checkActive() {}
    abstract fun fileForBytes(bytes: ByteString, mime: String?): File?
    open fun uri(file: File) = "file://${file.absolutePath}"

    /** Only decode URIs produced by this cache. Bridge file paths belong to the remote host. */
    internal open fun path(original: String, resolved: String) =
        if (resolved.startsWith("data:")) "" else resolved.removePrefix("file://")

    internal fun mimeOf(uri: String): String =
        if (uri.startsWith("data:")) uri.take(128).substringAfter("data:").substringBefore(';') else ""

    protected abstract val maxFileBytes: Long
    private companion object {
        const val EDGE = 48
        const val MAX_FALLBACK_CHARS = 256 * 1024
    }

    private class Known(val head: String, val tail: String, val file: File)

    private val known = Collections.synchronizedMap(object : LinkedHashMap<Long, Known>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Known>?) = size > 1024
    })

    fun fileFor(base64: String, mime: String?): File? = fileFor(base64, 0, mime)

    private fun fileFor(text: String, start: Int, mime: String?): File? {
        val root = dir ?: return null
        val length = text.length - start
        if (length <= 0 || length > maxFileBytes * 2 + 4) return null
        checkActive()
        val key = (text.length.toLong() shl 32) or (text.hashCode().toLong() and 0xffffffffL)
        val head = text.substring(start, minOf(start + EDGE, text.length))
        val tail = text.takeLast(EDGE)
        val extension = extensionOf(mime)
        known[key]?.let {
            if (it.head == head && it.tail == tail && it.file.extension == extension && it.file.isFile) return it.file
        }
        val file = store(root, extension) { decode(EncodedInput(text, start)) } ?: return null
        known[key] = Known(head, tail, file)
        return file
    }

    /** Decode and hash in one pass. The final name is visible only after a complete write. */
    protected fun store(root: File, extension: String, source: () -> InputStream): File? {
        try {
            checkActive()
            root.mkdirs()
            val part = File.createTempFile("inline-", ".part", root)
            try {
                val digest = MessageDigest.getInstance("SHA-1")
                var size = 0L
                source().use { input ->
                    part.outputStream().use { output ->
                        val chunk = ByteArray(16 * 1024)
                        while (true) {
                            checkActive()
                            val n = input.read(chunk)
                            if (n < 0) break
                            size += n
                            if (size > maxFileBytes) return null
                            digest.update(chunk, 0, n)
                            output.write(chunk, 0, n)
                        }
                    }
                }
                if (size == 0L) return null
                checkActive()
                val hash = digest.digest().joinToString("") { "%02x".format(it) }
                val file = File(root, "$hash.$extension")
                publish(part, file)
                return file
            } finally {
                part.delete()
            }
        } catch (e: IOException) {
            report(e)
        } catch (_: SecurityException) {
            // Cache access is optional.
        }
        return null
    }

    /** Avoid a full substring and byte array for data URIs. */
    private class EncodedInput(private val text: String, private var index: Int) : InputStream() {
        override fun read(): Int {
            while (index < text.length) {
                val c = text[index++]
                if (c != '\r' && c != '\n' && c != ' ' && c != '\t') return c.code
            }
            return -1
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            for (i in 0 until len) {
                val c = read()
                if (c < 0) return if (i == 0) -1 else i
                b[off + i] = c.toByte()
            }
            return len
        }
    }

    internal fun fallback(bytes: ByteString): String? =
        if (bytes.size <= MAX_FALLBACK_CHARS * 3 / 4) bytes.base64() else null

    internal fun imageUri(bytes: ByteString, mime: String): String =
        fileForBytes(bytes, mime)?.let(::uri) ?: fallback(bytes)?.let { "data:$mime;base64,$it" }.orEmpty()

    internal fun imageUri(data: String, mime: String): String =
        fileFor(data, mime)?.let(::uri) ?: if (data.length <= MAX_FALLBACK_CHARS) "data:$mime;base64,$data" else ""

    fun storedDataUri(dataUri: String): String {
        if (!dataUri.startsWith("data:")) return dataUri
        val comma = dataUri.take(264).indexOf(";base64,")
        if (comma in 5..256) {
            fileFor(dataUri, comma + 8, dataUri.substring(5, comma))?.let { return uri(it) }
        }
        return dataUri.takeIf { it.length <= MAX_FALLBACK_CHARS }.orEmpty()
    }

    protected fun previewFallback(attachment: ChatAttachment): ChatAttachment {
        val data = attachment.base64
        val uri = attachment.localUri
        if ((data?.length ?: 0) <= MAX_FALLBACK_CHARS && (uri?.length ?: 0) <= MAX_FALLBACK_CHARS) return attachment
        return attachment.copy(base64 = null, localUri = uri?.takeUnless { it.startsWith("data:") })
    }

    /** Preserve outgoing file references. Large uncacheable previews keep their metadata only. */
    fun stored(attachment: ChatAttachment): ChatAttachment {
        val data = attachment.base64
        if (data.isNullOrEmpty() || attachment.reference) return attachment
        val file = fileFor(data, attachment.mimeType)
            ?: return previewFallback(attachment)
        return attachment.copy(base64 = null, localUri = uri(file),
            size = if (attachment.size > 0) attachment.size else file.length())
    }

    fun stored(attachments: List<ChatAttachment>): List<ChatAttachment> {
        if (attachments.none { !it.base64.isNullOrEmpty() && !it.reference }) return attachments
        return attachments.map { stored(it) }
    }

    protected fun extensionOf(mime: String?): String {
        val m = mime?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when (m) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/gif" -> "gif"
            "image/svg+xml" -> "svg"
            "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac" -> "m4a"
            "audio/mpeg" -> "mp3"
            "audio/wav", "audio/x-wav" -> "wav"
            "audio/ogg" -> "ogg"
            "application/pdf" -> "pdf"
            else -> otherExtension(m)?.takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) } ?: "bin"
        }
    }
}
