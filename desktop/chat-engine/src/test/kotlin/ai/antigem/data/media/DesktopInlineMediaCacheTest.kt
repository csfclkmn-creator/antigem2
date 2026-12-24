package ai.antigem.data.media

import ai.antigem.domain.chat.JsonTrajectoryParser
import ai.antigem.domain.chat.TrajectoryEngine
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.MessageRole
import exa.language_server_pb.CortexStepStatus
import exa.language_server_pb.CortexStepType
import exa.language_server_pb.CortexStepUserInput
import exa.language_server_pb.Media
import exa.language_server_pb.Step
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URI
import java.util.Base64
import java.util.concurrent.CancellationException

class DesktopInlineMediaCacheTest {
    @get:Rule val temp = TemporaryFolder()
    private val root get() = temp.root.toPath()
    private val cacheDir get() = temp.root.resolve("inline-media")

    @Test fun dataAndWireBytesShareTheSameContentAddressWithinOneOwner() {
        val cache = DesktopInlineMediaCache(root.resolve("owner one"))
        val bytes = ByteArray(3 * 1024 * 1024) { it.toByte() }
        val encoded = Base64.getMimeEncoder().encodeToString(bytes)
        val data = "data:image/png;base64,$encoded"
        val file = File(URI(cache.storedDataUri(data)))
        assertArrayEquals(bytes, file.readBytes())
        assertEquals(file, cache.fileForBytes(bytes.toByteString(), "image/png"))
        assertEquals(file, cache.fileFor(encoded, "image/png"))
        assertEquals(file.name, bytes.toByteString().sha1().hex() + ".png")
        assertEquals(1, file.parentFile.listFiles()!!.size)
        val another = DesktopInlineMediaCache(root.resolve("owner two"))
        assertNotEquals(file, File(URI(another.storedDataUri(data))))
        val attachment = cache.stored(ChatAttachment(name = "p", path = "", base64 = encoded, mimeType = "image/png"))
        assertNull(attachment.base64)
        assertEquals(file, File(URI(attachment.localUri!!)))
        assertEquals(bytes.size.toLong(), attachment.size)
    }

    @Test fun failedWritesRetainOnlySmallPreviewsAndLeaveUploadsIntact() {
        val cache = DesktopInlineMediaCache(temp.newFile().toPath())
        val data = "data:image/png;base64,YWJj"
        assertEquals(data, cache.storedDataUri(data))
        val parser = JsonTrajectoryParser(cache) { _, error -> throw error }
        val preview = parser.parseStepsToChatMessages(
            """{"steps":[{"userInput":{"media":[{"uri":"$data"}]}}]}""", "conv"
        ) { _, _ -> emptyList() }.single().attachments.single()
        assertTrue(preview.isImage)
        assertEquals(data, preview.localUri)
        assertEquals("", preview.path)
        assertFalse(preview.name.contains("base64"))
        val large = "YWJj".repeat(100_000)
        assertEquals("", cache.storedDataUri("data:image/png;base64,$large"))
        assertEquals("", cache.imageUri(large.encodeUtf8(), "image/png"))
        val attachment = ChatAttachment(name = "p", path = "/p", base64 = large)
        assertEquals(attachment.copy(base64 = null), cache.stored(attachment))
        val upload = attachment.copy(reference = true)
        assertSame(upload, cache.stored(upload))
    }

    @Test fun oldestIsEvictedAndMissingMemoizedFileCanBeRebuilt() {
        val cache = DesktopInlineMediaCache(root, budget = 6)
        val oldest = cache.fileFor("YWJj", "image/png")!!
        assertTrue(oldest.setLastModified(1000))
        val next = cache.fileFor("ZGVm", "image/png")!!
        val other = cacheDir.resolve("unrelated").apply { writeText("keep") }
        val newest = cache.fileFor("Z2hp", "image/png")!!
        assertFalse(oldest.exists())
        assertTrue(next.isFile && newest.isFile && other.isFile)
        assertEquals("abc", cache.fileFor("YWJj", "image/png")!!.readText())
        assertNull(cache.fileFor("YWJjZGVmZ2hp", "image/png"))
        assertNull(cache.fileFor("??", "image/png"))
        assertFalse(cacheDir.listFiles()!!.any { it.name.endsWith(".part") })
    }

    @Test fun cancelledDecodeLeavesNeitherPartNorPublishedFile() {
        val cache = DesktopInlineMediaCache(root) {
            if (cacheDir.listFiles()?.any { it.length() > 0 } == true) throw CancellationException()
        }
        try {
            cache.fileFor("YWJj".repeat(40_000), "image/png")
            fail("Expected cancellation during decode")
        } catch (_: CancellationException) {
            assertTrue(cacheDir.listFiles()!!.isEmpty())
        }
    }

    @Test fun jsonParserPreservesMediaAndToolStepIds() {
        val parser = JsonTrajectoryParser(DesktopInlineMediaCache(root)) { _, error -> throw error }
        val messages = parser.parseStepsToChatMessages("""
            {"steps":[
              {"stepIndex":3,"userInput":{"content":"go","media":[{"mimeType":"image/png","inlineData":"YWJj"}]}},
              {"stepIndex":4,"status":"CORTEX_STEP_STATUS_DONE","generateImage":{
                "prompt":"draw","generatedMedia":{"mimeType":"image/png","inlineData":"YWJj"}}}
            ]}
        """, "conv") { _, _ -> emptyList() }
        assertEquals(listOf(MessageRole.USER, MessageRole.ASSISTANT), messages.map { it.role })
        val attachment = messages.first().attachments.single()
        assertEquals("att_conv_3_0", attachment.id)
        assertNull(attachment.base64)
        val tool = messages.last().toolCalls.single()
        assertEquals("4", tool.id)
        assertEquals(attachment.localUri, tool.output)
        assertEquals("abc", File(URI(tool.output)).readText())
    }

    @Test fun wireAndJsonUseTheSameCacheAndKeepRemotePathsVerbatim() {
        val cache = DesktopInlineMediaCache(root.resolve("project #1"))
        val engine = TrajectoryEngine(cache, { null }, { "$it B" }, { _, _ -> emptyList() })
        val data = "data:image/png;base64,YWJj"
        val prompt = Step(
            type = CortexStepType.CORTEX_STEP_TYPE_USER_INPUT,
            status = CortexStepStatus.CORTEX_STEP_STATUS_DONE,
            user_input = CortexStepUserInput(query = "go", media = listOf(
                Media(uri = data),
                Media(mime_type = "image/png", inline_data = "abc".encodeUtf8()),
                Media(uri = "file:///remote/%20.png")
            ))
        )
        val wire = engine.ingestStepsDirect(listOf(prompt), "conv").single().attachments
        val json = engine.parser.parseStepsToChatMessages(
            """{"steps":[{"userInput":{"content":"go","media":[{"uri":"$data"}]}}]}""", "conv"
        ) { _, _ -> emptyList() }.single().attachments.single()
        assertEquals(wire[0].localUri, wire[1].localUri)
        assertEquals(json.localUri, wire[0].localUri)
        assertEquals(File(URI(json.localUri!!)).absolutePath, wire[0].path)
        assertEquals(json.path, wire[0].path)
        assertEquals("/remote/%20.png", wire[2].path)
        assertNull(wire[2].localUri)
    }
}
