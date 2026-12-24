package ai.antigem.data.media

import ai.antigem.domain.model.ChatAttachment
import android.content.Context
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import okio.ByteString

/**
 * Pictures and voice notes that arrive inside a chat as base64 (an image pasted in a Claude / Codex / OpenCode chat,
 * an Antigravity attachment or generated image) are written once to the app cache, and the message keeps only the
 * file's path. A long chat full of screenshots then holds paths, not megabytes of text, in memory; Coil loads the file
 * on its own thread and keeps the decoded picture in its size-limited cache.
 *
 * - Same data, same file: the name is a hash of the bytes, so a chat reopened (or rebuilt) reuses its files.
 * - Recognising data seen before is cheap: its length, `hashCode()` and both ends are remembered, so the bytes are
 *   only decoded and hashed the first time in this process.
 * - Files are only trimmed when the app starts (oldest first, down to [MAX_BYTES]), never while a chat may show them;
 *   a file is marked as used whenever it is handed out again, so the ones in use are trimmed last.
 * - Small inline previews survive a failed write. Uploads keep their original data.
 */
object InlineMediaStore : InlineMediaCache() {
    const val DIR = "inline-media"
    private const val TAG = "InlineMediaStore"
    /** What the folder may hold after the trim at app start. */
    private const val MAX_BYTES = 256L * 1024 * 1024
    override val maxFileBytes = MAX_BYTES
    @Volatile override var dir: File? = null
        private set

    override fun decode(source: InputStream) = android.util.Base64InputStream(source, Base64.DEFAULT)
    override fun otherExtension(mime: String): String? =
        android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)

    override fun report(error: IOException) {
        Log.w(TAG, "Cannot store inline media: ${error.message}")
    }

    override fun publish(part: File, file: File) {
        if (file.isFile && file.length() == part.length()) file.setLastModified(System.currentTimeMillis())
        else if (!part.renameTo(file) && !file.isFile) throw IOException("Cannot publish inline media")
    }

    override fun fileForBytes(bytes: ByteString, mime: String?): File? =
        if (dir == null || bytes.size > maxFileBytes) null else fileForBytes(bytes.toByteArray(), mime)

    /** Sets the folder and trims it, off the main thread. Called once from the Application. */
    fun init(context: Context) {
        val d = File(context.cacheDir, DIR)
        dir = d
        Thread({ runCatching { d.mkdirs(); trim(d) } }, "inline-media-trim").start()
    }

    /**
     * The file holding [bytes] (written on first use; named after their hash), or null when it cannot be stored. For
     * data that arrives as bytes (a protobuf field), so it is never turned into base64 text at all.
     */
    fun fileForBytes(bytes: ByteArray, mime: String?): File? {
        val d = dir ?: return null
        if (bytes.isEmpty()) return null
        val file = File(d, "${sha1(bytes)}.${extensionOf(mime)}")
        return try {
            if (file.isFile && file.length() == bytes.size.toLong()) {
                file.setLastModified(System.currentTimeMillis())
            } else {
                d.mkdirs()
                val part = File(d, file.name + "." + Thread.currentThread().id + ".part")
                part.writeBytes(bytes)
                if (!part.renameTo(file)) {
                    part.delete()
                    if (!file.isFile) return null
                }
            }
            file
        } catch (e: Exception) {
            Log.w(TAG, "Cannot store inline media: ${e.message}")
            null
        }
    }

    /** A display copy only. Keep the caller's upload (including a reference image's shrunk data) intact. */
    fun forDisplay(att: ChatAttachment): ChatAttachment {
        val data = att.base64
        val uri = att.localUri
        if (data.isNullOrBlank()) return att
        if (!uri.isNullOrBlank() && !uri.startsWith("data:")) return att.copy(base64 = null)
        val file = fileFor(data, att.mimeType) ?: return previewFallback(att)
        return att.copy(base64 = null, localUri = "file://$file")
    }

    /**
     * The base64 of [attachment] to send it again: its own data, or the data of the file it was stored in. Null when
     * it has neither.
     */
    fun base64Of(attachment: ChatAttachment): String? {
        attachment.base64?.takeIf { it.isNotBlank() }?.let { return it }
        val uri = attachment.localUri?.takeIf { it.startsWith("file://") } ?: return null
        val file = File(uri.removePrefix("file://"))
        if (file.parentFile?.name != DIR || !file.isFile) return null
        return runCatching { Base64.encodeToString(file.readBytes(), Base64.NO_WRAP) }.getOrNull()
    }

    private fun sha1(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Unfinished writes go; then the oldest files until the folder fits [MAX_BYTES]. */
    private fun trim(d: File) {
        val files = d.listFiles()?.filter { it.isFile } ?: return
        files.filter { it.name.endsWith(".part") }.forEach { it.delete() }
        var total = 0L
        files.filter { !it.name.endsWith(".part") }.sortedByDescending { it.lastModified() }.forEach { f ->
            total += f.length()
            if (total > MAX_BYTES) f.delete()
        }
    }
}
