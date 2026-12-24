package ai.antigem.desktop.session

import ai.antigem.data.agent.AttachedFileBlocks
import ai.antigem.data.agent.queue.QueueLimits
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.i18n.L.desktopCodex as C
import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.Base64
import javax.imageio.ImageIO

/** One activation of a draft. Re-keying on first send keeps it alive. Reopening a thread replaces it. */
internal class DesktopComposer(editor: Editor) {
    var field by mutableStateOf(TextFieldValue(editor.message?.text.orEmpty(), TextRange(editor.anchor, editor.cursor)))
        private set
    var committed = field
        private set
    var saveScheduled = false
    var sending by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var pending by mutableStateOf<AttachmentBatch?>(null)
    var focusRequest by mutableIntStateOf(0)

    fun change(next: TextFieldValue): Boolean {
        if (sending) return false
        if (next.text.length > QueueLimits.MAX_TEXT) {
            error = C.draftLimit
            return false
        }
        field = next
        if (next.composition != null || committed == next) return false
        committed = next
        if (error == C.draftLimit || error == C.sendFailed) error = null
        return true
    }

    fun consumed() {
        sending = false
        change(TextFieldValue())
        focusRequest++
    }
}

/** A batch is staged atomically. No live path is persisted or handed to the agent. */
internal class AttachmentBatch(
    val files: List<File> = emptyList(),
    private val image: Image? = null,
) {
    var committing by mutableStateOf(false)
    @Volatile var cancelled = false
    fun read(existing: Int, encoded: Int): List<ChatAttachment> {
        require(files.size + existing + (if (image == null) 0 else 1) <= 32)
        var budget = 8 * 1024 * 1024 - encoded
        fun stage(name: String, bytes: ByteArray): ChatAttachment {
            require(!cancelled && bytes.isNotEmpty() && name.none { it.isISOControl() })
            budget -= (bytes.size + 2) / 3 * 4
            require(budget >= 0)
            val mime = AttachedFileBlocks.fallbackMimeOf(name)
            return ChatAttachment(name = name, path = "", size = bytes.size.toLong(), mimeType = mime,
                isImage = mime in setOf("image/png", "image/jpeg", "image/webp", "image/gif"),
                isAudio = mime.startsWith("audio/"), base64 = Base64.getEncoder().encodeToString(bytes))
        }
        if (image != null) {
            val w = image.getWidth(null)
            val h = image.getHeight(null)
            require(!cancelled && w in 1..8192 && h in 1..8192 && w.toLong() * h <= 12_000_000)
            val raster = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
            val g = raster.createGraphics()
            try { require(g.drawImage(image, 0, 0, null)) } finally { g.dispose() }
            val out = object : ByteArrayOutputStream() {
                override fun write(b: ByteArray, off: Int, len: Int) {
                    if (cancelled || size() + len > budget / 4 * 3) throw IOException()
                    super.write(b, off, len)
                }
            }
            require(ImageIO.write(raster, "png", out))
            return listOf(stage("clipboard.png", out.toByteArray()))
        }
        require(files.isNotEmpty())
        return files.map { file ->
            val path = file.toPath()
            val max = budget / 4 * 3
            require(!cancelled && Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.size(path) in 1..max.toLong())
            stage(file.name, Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readNBytes(max + 1) })
        }
    }
}
