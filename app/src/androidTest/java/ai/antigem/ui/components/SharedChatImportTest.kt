package ai.antigem.ui.components

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SharedChatImportTest {
    private fun temp(): File = File.createTempFile(
        "shared-test", ".part", ApplicationProvider.getApplicationContext<Context>().cacheDir
    )

    @Test fun headerAndPagesSurviveRepeatedIdsCrLfAndNoFinalNewline() = runBlocking {
        val file = temp()
        try {
            val lines = (1..241).map { """{"id":"same","role":"ASSISTANT","content":"reply $it ☀"}""" }
            val header = """{"format":"antigem_trajectory","title":"History"}"""
            val bytes = (listOf(header) + lines).joinToString("\r\n").toByteArray()
            var staged = 0L
            stageSharedChat(bytes.inputStream(), file) { staged = it }
            assertEquals(bytes.size.toLong(), staged)
            val data = SharedConversationData.index(file, "fallback")
            assertEquals("History", data.title)
            assertEquals(3, data.pageCount)
            assertEquals("reply 241 ☀", data.readPage(2).single().content)
            assertEquals("reply 121 ☀", data.readPage(1).first().content)
            assertEquals(120, data.readPage(0).distinctBy { it.id }.size)
            data.discard()
            assertFalse(file.exists())
        } finally {
            file.delete()
        }
    }

    @Test fun oneOversizedEntryDoesNotHideTheNextPage() = runBlocking {
        val file = temp()
        try {
            file.bufferedWriter().use { out ->
                val block = "x".repeat(65536)
                out.write("{\"role\":\"USER\",\"content\":\"")
                repeat(130) { out.write(block) }
                out.write("\"}\n")
                out.write("""{"role":"ASSISTANT","content":"still here"}""")
            }
            val data = SharedConversationData.index(file, "test")
            assertEquals(2, data.pageCount)
            assertTrue(data.oversized(0))
            assertEquals("still here", data.readPage(1).single().content)
        } finally {
            file.delete()
        }
    }

    @Test fun readsOnlyABoundedFirstManifest() {
        fun archive(first: String): ByteArray {
            val output = ByteArrayOutputStream()
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json"))
                zip.write(first.toByteArray())
            }
            return output.toByteArray()
        }
        assertEquals("hello", archiveTitle(archive("""{"title":"hello"}""")))
        assertNull(archiveTitle(archive("""{"title":"${"x".repeat(100_000)}"}""")))
    }
}
