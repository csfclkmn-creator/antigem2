package ai.antigem.desktop.session

import ai.antigem.data.agent.queue.PendingMessage
import ai.antigem.desktop.shell.attachmentBatch
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.util.Base64
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopComposerTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun compositionIsTransientAndRawMultilineTextKeepsSelection() {
        val input = DesktopComposer(Editor("A", message = PendingMessage(" abc ", emptyList()), anchor = 4, cursor = 1))
        val original = input.committed
        assertEquals(TextRange(4, 1), input.field.selection)
        val ime = TextFieldValue(" 東京 ", TextRange(3), TextRange(1, 3))
        assertFalse(input.change(ime))
        assertEquals(original, input.committed)
        assertTrue(input.change(ime.copy(composition = null)))
        assertEquals(" 東京 ", input.committed.text)
        val paste = "  1\n  2\n"
        assertTrue(input.change(TextFieldValue(paste, TextRange(paste.length))))
        assertEquals(paste, input.committed.text)
        assertFalse(input.change(TextFieldValue("a".repeat(100_001))))
        assertEquals(paste, input.field.text)
    }

    private fun transfer(flavor: DataFlavor, value: Any) = object : Transferable {
        override fun getTransferDataFlavors() = arrayOf(flavor)
        override fun isDataFlavorSupported(candidate: DataFlavor) = candidate == flavor
        override fun getTransferData(candidate: DataFlavor) = value
    }

    @Test fun clipboardAndPickerSnapshotTheSameBytesAndLeavePlainTextNative() {
        val file = temp.newFile("test.txt").apply { writeText("abc") }
        val picked = AttachmentBatch(listOf(file)).read(0, 0).single()
        val pasted = transfer(DataFlavor.javaFileListFlavor, listOf(file)).attachmentBatch()!!.read(0, 0).single()
        file.writeText("changed")
        assertEquals(picked, pasted.copy(id = picked.id))
        assertEquals("YWJj", pasted.base64)
        assertEquals("", pasted.path)
        assertNull(pasted.localUri)
        assertNull(StringSelection("a\nb").attachmentBatch())
        val image = transfer(DataFlavor.imageFlavor, BufferedImage(4, 5, BufferedImage.TYPE_INT_ARGB))
            .attachmentBatch()!!.read(0, 0).single()
        assertTrue(image.isImage)
        assertEquals("PNG", Base64.getDecoder().decode(image.base64).decodeToString(1, 4))
    }

    @Test fun cancelledInvalidOrOversizedBatchesFailAtomically() {
        val file = temp.newFile("file.txt").apply { writeText("abc") }
        fun rejected(batch: AttachmentBatch, count: Int = 0, encoded: Int = 0) {
            assertThrows(IllegalArgumentException::class.java) { batch.read(count, encoded) }
        }
        rejected(AttachmentBatch(listOf(file, temp.newFile("empty"))))
        rejected(AttachmentBatch(listOf(file, temp.root)))
        rejected(AttachmentBatch(listOf(file)), count = 32)
        rejected(AttachmentBatch(listOf(file)), encoded = 8 * 1024 * 1024 - 1)
        rejected(AttachmentBatch(listOf(file)).apply { cancelled = true })
    }
}
