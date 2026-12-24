package ai.antigem.data.media

import okio.ByteString
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64
import java.util.concurrent.CancellationException

/**
 * One instance for a single host/profile/agent owner. The caller supplies its private cache
 * directory and worker lifetime. A null directory disables disk use (e.g. in parser fixtures).
 */
class DesktopInlineMediaCache(
    private val ownerRoot: Path?,
    private val budget: Long = 256L * 1024 * 1024,
    // Pass the owning coroutine context's ensureActive, including during synchronous parsing.
    private val ensureActive: () -> Unit = {},
) : InlineMediaCache() {
    override val maxFileBytes = minOf(32L * 1024 * 1024, budget)
    private val managed = Regex("[0-9a-f]{40}\\.[a-z0-9]+")

    override val dir: File?
        get() {
            checkActive()
            return if (ownerRoot == null || java.awt.EventQueue.isDispatchThread()) null else directory
        }

    private val directory: File? by lazy {
        val path = ownerRoot?.resolve("inline-media") ?: return@lazy null
        try {
            if ("posix" in path.fileSystem.supportedFileAttributeViews()) {
                val permissions = PosixFilePermissions.fromString("rwx------")
                Files.createDirectories(path, PosixFilePermissions.asFileAttribute(permissions))
                if (!Files.isDirectory(path, NOFOLLOW_LINKS)) return@lazy null
                Files.setPosixFilePermissions(path, permissions)
            } else {
                // Inherit the per-user directory's ACL on Windows.
                Files.createDirectories(path)
                if (!Files.isDirectory(path, NOFOLLOW_LINKS)) return@lazy null
            }
            path.toFile().also { directory ->
                val stale = System.currentTimeMillis() - 24L * 60 * 60 * 1000
                directory.listFiles()?.forEach {
                    if (it.name.startsWith("inline-") && it.name.endsWith(".part") && it.lastModified() < stale) it.delete()
                }
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    override fun checkActive() {
        ensureActive()
        if (Thread.currentThread().isInterrupted) throw CancellationException("Media write interrupted")
    }

    override fun decode(source: InputStream): InputStream = Base64.getDecoder().wrap(source)
    override fun otherExtension(mime: String): String? = when (mime) {
        "image/avif" -> "avif"
        "image/heic" -> "heic"
        "audio/flac" -> "flac"
        "audio/webm", "video/webm" -> "webm"
        "video/mp4" -> "mp4"
        else -> null
    }

    override fun report(error: IOException) {
        System.err.println("Inline media cache unavailable (${error.javaClass.simpleName})")
    }

    override fun uri(file: File): String = file.toPath().toUri().toASCIIString()

    override fun path(original: String, resolved: String): String =
        if (original.startsWith("data:") && resolved.startsWith("file:")) Path.of(java.net.URI(resolved)).toString()
        else super.path(original, resolved)

    override fun fileForBytes(bytes: ByteString, mime: String?): File? {
        if (bytes.size == 0 || bytes.size > maxFileBytes) return null
        val root = dir ?: return null
        return store(root, extensionOf(mime)) {
            val buffer = bytes.asByteBuffer()
            object : InputStream() {
                override fun read() = if (buffer.hasRemaining()) buffer.get().toInt() and 255 else -1
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (len == 0) return 0
                    if (!buffer.hasRemaining()) return -1
                    val n = minOf(len, buffer.remaining())
                    buffer.get(b, off, n)
                    return n
                }
            }
        }
    }

    /** Only evict completed entries owned by this cache. Never move across file systems. */
    @Synchronized
    override fun publish(part: File, file: File) {
        val target = file.toPath()
        val size = part.length()
        if (Files.isRegularFile(target, NOFOLLOW_LINKS) && file.length() == size) {
            file.setLastModified(System.currentTimeMillis())
            return
        }
        val entries = file.parentFile.listFiles() ?: throw IOException("Cannot list media cache")
        val stored = entries.filter { managed.matches(it.name) && Files.isRegularFile(it.toPath(), NOFOLLOW_LINKS) }
        var excess = stored.sumOf { it.length() } + size - budget
        if (excess > 0) {
            for (old in stored.sortedBy { it.lastModified() }) {
                checkActive()
                val length = old.length()
                if (old.delete()) excess -= length
                if (excess <= 0) break
            }
            if (excess > 0) throw IOException("Media cache full")
        }
        checkActive()
        Files.move(part.toPath(), target, ATOMIC_MOVE)
    }
}
