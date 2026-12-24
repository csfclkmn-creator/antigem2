package ai.antigem.desktop.render

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.Proxy
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.Base64
import java.util.zip.CRC32
import javax.imageio.ImageIO

class DesktopImageLoaderTest {

    @Before
    fun setUp() {
        DesktopImageCache.clear()
    }

    @After
    fun tearDown() {
        DesktopImageCache.clear()
    }

    private fun makePngBytes(width: Int, height: Int): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color(0x3B, 0x82, 0xF6)
        g.fillRect(0, 0, width, height)
        g.dispose()
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        return out.toByteArray()
    }

    /** Builds a tiny valid PNG header claiming absurd dimensions (pixel bomb) to test pre-decode bounds. */
    private fun makePixelBombPng(width: Int, height: Int): ByteArray {
        val base = makePngBytes(2, 2)
        // PNG layout: 8-byte signature, 4-byte length (13), 4-byte "IHDR", 4-byte width, 4-byte height, 5-byte rest, 4-byte CRC
        val copy = base.copyOf()
        val bb = ByteBuffer.wrap(copy)
        bb.putInt(16, width)
        bb.putInt(20, height)
        val crc = CRC32()
        crc.update(copy, 12, 17)
        bb.putInt(29, crc.value.toInt())
        return copy
    }

    @Test
    fun decodesRealPngAndDownscalesOversizedImage() = runTest {
        val png = makePngBytes(200, 100)
        val b64 = Base64.getEncoder().encodeToString(png)
        val res = DesktopImageLoader.load(
            source = "data:image/png;base64,$b64",
            maxWidth = 80,
            maxHeight = 80,
        )
        assertTrue("Expected Ready, got $res", res is DesktopImageResult.Ready)
        val ready = res as DesktopImageResult.Ready
        assertEquals(200, ready.sourceWidth)
        assertEquals(100, ready.sourceHeight)
        assertEquals(80, ready.bitmap.width)
        assertEquals(40, ready.bitmap.height)
        assertEquals("png", ready.format)
    }

    @Test
    fun sanitizesAndRendersSvgWhileRejectingXxeAndStrippingScripts() = runTest {
        val dirtySvg = """
            <svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 60" onload="alert(1)">
              <script>alert('xss')</script>
              <foreignObject><body xmlns="http://www.w3.org/1999/xhtml"><script>bad()</script></body></foreignObject>
              <a href="javascript:alert(1)"><rect x="0" y="0" width="120" height="60" fill="#22c55e" onclick="steal()"/></a>
              <image href="https://evil.example/track.png" width="10" height="10"/>
            </svg>
        """.trimIndent()
        val sanitized = DesktopImageDecoder.sanitizeSvg(dirtySvg)
        assertNotNull(sanitized)
        assertFalse(sanitized!!.contains("<script", ignoreCase = true))
        assertFalse(sanitized.contains("<foreignObject", ignoreCase = true))
        assertFalse(sanitized.contains("onload=", ignoreCase = true))
        assertFalse(sanitized.contains("onclick=", ignoreCase = true))
        assertFalse(sanitized.contains("javascript:", ignoreCase = true))
        assertFalse(sanitized.contains("https://evil.example", ignoreCase = true))

        val b64 = Base64.getEncoder().encodeToString(dirtySvg.toByteArray(Charsets.UTF_8))
        val res = DesktopImageLoader.load("data:image/svg+xml;base64,$b64")
        assertTrue("Expected SVG Ready, got $res", res is DesktopImageResult.Ready)
        val ready = res as DesktopImageResult.Ready
        assertEquals("svg", ready.format)
        assertEquals(120, ready.bitmap.width)
        assertEquals(60, ready.bitmap.height)

        // XXE entity declaration must be rejected outright
        val xxeSvg = """<!DOCTYPE svg [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><svg viewBox="0 0 10 10">&xxe;</svg>"""
        assertNull(DesktopImageDecoder.sanitizeSvg(xxeSvg))
        val xxeRes = DesktopImageDecoder.decodeBytes(xxeSvg.toByteArray(), "image/svg+xml")
        assertTrue(xxeRes is DesktopImageResult.Failed)
    }

    @Test
    fun rejectsHugeBase64AndPixelBombBeforeFullDecode() = runTest {
        val hugeDataUri = "data:image/png;base64," + "A".repeat(DesktopImageLimits.MAX_BASE64_CHARS + 128)
        val hugeRes = DesktopImageLoader.load(hugeDataUri)
        assertTrue(hugeRes is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.TOO_LARGE, (hugeRes as DesktopImageResult.Failed).kind)

        val bombBytes = makePixelBombPng(20_000, 20_000)
        val bombRes = DesktopImageDecoder.decodeBytes(bombBytes)
        assertTrue("Expected pixel bomb to fail, got $bombRes", bombRes is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.TOO_LARGE, (bombRes as DesktopImageResult.Failed).kind)
    }

    @Test
    fun handlesMissingFilesUnsupportedBytesHtmlPayloadsAndBlockedSchemes() = runTest {
        val missing = DesktopImageLoader.load("/definitely/does/not/exist/missing.png")
        assertTrue(missing is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.MISSING, (missing as DesktopImageResult.Failed).kind)

        val corrupted = DesktopImageDecoder.decodeBytes("not a valid image payload".toByteArray())
        assertTrue(corrupted is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.UNSUPPORTED, (corrupted as DesktopImageResult.Failed).kind)

        val htmlDisguised = DesktopImageDecoder.decodeBytes("<!DOCTYPE html><html><script>alert(1)</script></html>".toByteArray())
        assertTrue(htmlDisguised is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.UNSUPPORTED, (htmlDisguised as DesktopImageResult.Failed).kind)

        val jsScheme = DesktopImageLoader.load("javascript:alert(1)")
        assertTrue(jsScheme is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.BLOCKED, (jsScheme as DesktopImageResult.Failed).kind)

        val offline = DesktopImageLoader.load(
            source = "https://example.com/pic.png",
            mediaContext = DesktopMediaContext(allowRemoteNetwork = false),
        )
        assertTrue(offline is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.OFFLINE, (offline as DesktopImageResult.Failed).kind)
    }

    @Test
    fun loadsLocalWorkspaceFileAndHttpMediaAndRejectsHtmlMime() = runTest {
        val tempDir = Files.createTempDirectory("antigem-img-test").toFile()
        try {
            val file = File(tempDir, "sample.png")
            val png = makePngBytes(24, 24)
            file.writeBytes(png)

            val localRes = DesktopImageLoader.load(
                source = "sample.png",
                mediaContext = DesktopMediaContext(workspaceUri = tempDir.absolutePath),
            )
            assertTrue(localRes is DesktopImageResult.Ready)
            assertEquals(24, (localRes as DesktopImageResult.Ready).bitmap.width)

            MockWebServer().use { server ->
                server.start()
                val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build()
                val mediaCtx = DesktopMediaContext(allowRemoteNetwork = true, remoteHttpClient = client)

                // 1. Valid PNG response -> Ready + cached
                server.enqueue(
                    MockResponse.Builder()
                        .addHeader("Content-Type", "image/png")
                        .body(Buffer().write(png))
                        .build()
                )
                val url = server.url("/ok.png").toString()
                val httpOk = DesktopImageLoader.load(url, mediaContext = mediaCtx)
                assertTrue(httpOk is DesktopImageResult.Ready)
                assertEquals(1, server.requestCount)

                // Second call hits bounded LRU cache (no second HTTP request)
                val httpCached = DesktopImageLoader.load(url, mediaContext = mediaCtx)
                assertTrue(httpCached is DesktopImageResult.Ready)
                assertEquals(1, server.requestCount)

                // 2. HTML disguised at an image URL -> UNSUPPORTED
                server.enqueue(
                    MockResponse.Builder()
                        .addHeader("Content-Type", "text/html; charset=utf-8")
                        .body("<html><body><script>alert(1)</script></body></html>")
                        .build()
                )
                val httpHtml = DesktopImageLoader.load(server.url("/fake.png").toString(), mediaContext = mediaCtx)
                assertTrue(httpHtml is DesktopImageResult.Failed)
                assertEquals(DesktopImageFailureKind.UNSUPPORTED, (httpHtml as DesktopImageResult.Failed).kind)

                // 3. 404 -> MISSING
                server.enqueue(MockResponse.Builder().code(404).build())
                val http404 = DesktopImageLoader.load(server.url("/missing.png").toString(), mediaContext = mediaCtx)
                assertTrue(http404 is DesktopImageResult.Failed)
                assertEquals(DesktopImageFailureKind.MISSING, (http404 as DesktopImageResult.Failed).kind)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun recoveryPolicyAndFaultInjectionDisableOrFailCleanly() = runTest {
        val png = makePngBytes(16, 16)
        val dataUri = "data:image/png;base64," + Base64.getEncoder().encodeToString(png)

        val disabled = DesktopImageLoader.load(
            source = dataUri,
            policy = DesktopRendererPolicy(enableImageDecode = false),
        )
        assertTrue(disabled is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.DISABLED, (disabled as DesktopImageResult.Failed).kind)

        val injected = DesktopImageLoader.load(
            source = dataUri,
            policy = DesktopRendererPolicy(injectFailure = { key -> if (key == "image") RuntimeException("decode crash") else null }),
        )
        assertTrue(injected is DesktopImageResult.Failed)
        assertEquals(DesktopImageFailureKind.ERROR, (injected as DesktopImageResult.Failed).kind)

        // Cache key must be compact SHA-256 rather than retaining raw megabyte data URIs
        val key = DesktopImageCache.keyFor("data:image/png;base64," + "B".repeat(200_000), 1280, 960)
        assertTrue("Expected compact cache key, got length ${key.length}", key.length < 128)
    }
}
