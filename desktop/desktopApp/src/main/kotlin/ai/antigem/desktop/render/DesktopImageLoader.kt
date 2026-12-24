package ai.antigem.desktop.render

import ai.antigem.data.media.DesktopInlineMediaCache
import ai.antigem.data.remote.HostFileUri
import ai.antigem.i18n.L
import ai.antigem.ui.components.ByteLruCache
import ai.antigem.ui.components.ChatActionIcons
import ai.antigem.ui.components.SafeLinkPolicy
import ai.antigem.ui.components.blockMargin
import ai.antigem.ui.components.messageInk
import ai.antigem.ui.components.resolveWorkspaceFileLink
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Session-scoped media context supplied by desktop hosts (Codex session, shared chat viewer, docs).
 * Never shares another profile/session's cache or authenticated bridge client.
 */
@Immutable
internal data class DesktopMediaContext(
    val inlineMediaCache: DesktopInlineMediaCache? = null,
    val bridgeBaseUrl: String? = null,
    val bridgeHttpClient: OkHttpClient? = null,
    val workspaceUri: String? = null,
    val allowRemoteNetwork: Boolean = true,
    val remoteHttpClient: OkHttpClient? = null,
)

internal val LocalDesktopMediaContext = compositionLocalOf { DesktopMediaContext() }

internal object DesktopImageLimits {
    const val MAX_ENCODED_BYTES = 12 * 1024 * 1024
    const val MAX_BASE64_CHARS = 16 * 1024 * 1024
    const val MAX_SVG_BYTES = 2 * 1024 * 1024
    const val MAX_SOURCE_DIMENSION = 16_384
    const val MAX_SOURCE_PIXELS = 64_000_000L
    const val DEFAULT_MAX_WIDTH = 1280
    const val DEFAULT_MAX_HEIGHT = 960
    const val LIGHTBOX_MAX_DIM = 2048
    const val CACHE_MAX_BYTES = 32 * 1024 * 1024
}

internal enum class DesktopImageFailureKind {
    MISSING, OFFLINE, TOO_LARGE, UNSUPPORTED, BLOCKED, DISABLED, ERROR
}

internal sealed class DesktopImageResult {
    data class Ready(
        val bitmap: ImageBitmap,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val format: String,
    ) : DesktopImageResult()

    data class Failed(
        val kind: DesktopImageFailureKind,
        val message: String,
    ) : DesktopImageResult()
}

/**
 * Bounded byte-budgeted LRU cache for decoded desktop [ImageBitmap] instances.
 * Keys are compact SHA-256 digests so megabyte Base64 strings are never retained in map keys.
 */
internal object DesktopImageCache {
    private val cache = ByteLruCache<String, DesktopImageResult.Ready>(DesktopImageLimits.CACHE_MAX_BYTES) { _, value ->
        val pxBytes = value.bitmap.width.toLong() * value.bitmap.height.toLong() * 4L
        (pxBytes + 128L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

    internal fun keyFor(source: String, maxWidth: Int, maxHeight: Int): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(source.toByteArray(Charsets.UTF_8))
        val digest = md.digest().joinToString("") { "%02x".format(it) }
        return "$digest:${source.length}:${maxWidth}x$maxHeight"
    }

    fun get(key: String): DesktopImageResult.Ready? = cache.get(key)
    fun put(key: String, ready: DesktopImageResult.Ready) { cache.put(key, ready) }
    fun trim(fraction: Float) { cache.trimToSize((DesktopImageLimits.CACHE_MAX_BYTES * fraction).toInt()) }
    fun clear() { cache.evictAll() }
    internal fun sizeBytes(): Long = cache.sizeBytes()
    internal fun count(): Int = cache.count()
}

/**
 * Native Skia/Skiko raster + sanitized SVG image decoder with strict byte, pixel and decompression-bomb bounds.
 */
internal object DesktopImageDecoder {
    private val ENTITY_DECL = Regex("<!\\s*ENTITY\\b", RegexOption.IGNORE_CASE)
    private val SCRIPT_BLOCK = Regex("(?is)<script\\b.*?</script\\s*>")
    private val SCRIPT_SELF = Regex("(?is)<script\\b[^>]*/?>")
    private val FOREIGN_BLOCK = Regex("(?is)<foreignObject\\b.*?</foreignObject\\s*>")
    private val FOREIGN_SELF = Regex("(?is)<foreignObject\\b[^>]*/?>")
    private val EVENT_ATTR = Regex("(?i)\\son[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)")
    private val JS_HREF = Regex("(?i)((?:xlink:)?href\\s*=\\s*[\"']?)\\s*(?:javascript|vbscript|data:text/html):", RegexOption.IGNORE_CASE)
    private val EXTERNAL_HREF = Regex("(?i)((?:xlink:)?href\\s*=\\s*[\"'])\\s*https?://[^\"']*([\"'])")

    /**
     * Strips executable or external-fetch constructs from SVG markup before passing it to Skia [SVGDOM].
     * Rejects XXE entity declarations and non-SVG payloads.
     */
    internal fun sanitizeSvg(raw: String): String? {
        if (raw.length > DesktopImageLimits.MAX_SVG_BYTES) return null
        if (ENTITY_DECL.containsMatchIn(raw)) return null
        if (!raw.contains("<svg", ignoreCase = true)) return null
        return raw
            .replace(SCRIPT_BLOCK, "")
            .replace(SCRIPT_SELF, "")
            .replace(FOREIGN_BLOCK, "")
            .replace(FOREIGN_SELF, "")
            .replace(EVENT_ATTR, "")
            .replace(JS_HREF, "$1#blocked:")
            .replace(EXTERNAL_HREF, "$1#$2")
    }

    internal fun computeBoundedDimensions(srcW: Int, srcH: Int, maxW: Int, maxH: Int): Pair<Int, Int> {
        if (srcW <= maxW && srcH <= maxH) return srcW to srcH
        val scale = min(maxW.toFloat() / srcW.toFloat(), maxH.toFloat() / srcH.toFloat())
        return (srcW * scale).roundToInt().coerceAtLeast(1) to (srcH * scale).roundToInt().coerceAtLeast(1)
    }

    fun decodeBytes(
        bytes: ByteArray,
        mimeHint: String? = null,
        maxWidth: Int = DesktopImageLimits.DEFAULT_MAX_WIDTH,
        maxHeight: Int = DesktopImageLimits.DEFAULT_MAX_HEIGHT,
    ): DesktopImageResult {
        if (bytes.isEmpty()) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        }
        if (bytes.size > DesktopImageLimits.MAX_ENCODED_BYTES) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
        }
        val head = String(bytes, 0, min(bytes.size, 512), Charsets.UTF_8).trimStart()
        val isSvg = mimeHint?.contains("svg", ignoreCase = true) == true ||
            head.startsWith("<svg", ignoreCase = true) ||
            (head.startsWith("<?xml", ignoreCase = true) && head.contains("<svg", ignoreCase = true))
        if (isSvg) {
            return decodeSvg(bytes, maxWidth, maxHeight)
        }
        if (head.startsWith("<!doctype html", ignoreCase = true) ||
            head.startsWith("<html", ignoreCase = true) ||
            head.startsWith("<script", ignoreCase = true)
        ) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        }
        return decodeRaster(bytes, maxWidth, maxHeight)
    }

    private fun decodeSvg(bytes: ByteArray, maxWidth: Int, maxHeight: Int): DesktopImageResult {
        if (bytes.size > DesktopImageLimits.MAX_SVG_BYTES) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
        }
        val sanitized = sanitizeSvg(String(bytes, Charsets.UTF_8))
            ?: return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        return try {
            Data.makeFromBytes(sanitized.toByteArray(Charsets.UTF_8)).use { data ->
                SVGDOM(data).use { dom ->
                    val root = dom.root
                        ?: return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
                    val vb = root.viewBox
                    val rawW = when {
                        vb != null && vb.width > 0f -> vb.width
                        root.width.value > 0f -> root.width.value
                        else -> 512f
                    }
                    val rawH = when {
                        vb != null && vb.height > 0f -> vb.height
                        root.height.value > 0f -> root.height.value
                        else -> 384f
                    }
                    if (rawW > DesktopImageLimits.MAX_SOURCE_DIMENSION || rawH > DesktopImageLimits.MAX_SOURCE_DIMENSION) {
                        return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
                    }
                    val (w, h) = computeBoundedDimensions(
                        rawW.roundToInt().coerceAtLeast(1),
                        rawH.roundToInt().coerceAtLeast(1),
                        maxWidth,
                        maxHeight,
                    )
                    dom.setContainerSize(w.toFloat(), h.toFloat())
                    Surface.makeRasterN32Premul(w, h).use { surface ->
                        dom.render(surface.canvas)
                        surface.makeImageSnapshot().use { snapshot ->
                            DesktopImageResult.Ready(snapshot.toComposeImageBitmap(), w, h, "svg")
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        }
    }

    private fun decodeRaster(bytes: ByteArray, maxWidth: Int, maxHeight: Int): DesktopImageResult {
        return try {
            val (srcW, srcH, format) = Data.makeFromBytes(bytes).use { data ->
                Codec.makeFromData(data).use { codec ->
                    val info = codec.imageInfo
                    Triple(info.width, info.height, codec.encodedImageFormat.name.lowercase())
                }
            }
            if (srcW <= 0 || srcH <= 0) {
                return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
            }
            if (srcW > DesktopImageLimits.MAX_SOURCE_DIMENSION ||
                srcH > DesktopImageLimits.MAX_SOURCE_DIMENSION ||
                srcW.toLong() * srcH.toLong() > DesktopImageLimits.MAX_SOURCE_PIXELS
            ) {
                return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
            }
            val (targetW, targetH) = computeBoundedDimensions(srcW, srcH, maxWidth, maxHeight)
            SkiaImage.makeFromEncoded(bytes).use { decoded ->
                val composeBitmap = if (targetW == decoded.width && targetH == decoded.height) {
                    decoded.toComposeImageBitmap()
                } else {
                    Surface.makeRasterN32Premul(targetW, targetH).use { surface ->
                        surface.canvas.drawImageRect(decoded, Rect.makeWH(targetW.toFloat(), targetH.toFloat()))
                        surface.makeImageSnapshot().use { scaled -> scaled.toComposeImageBitmap() }
                    }
                }
                DesktopImageResult.Ready(composeBitmap, srcW, srcH, format)
            }
        } catch (_: Throwable) {
            DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        }
    }
}

internal object DesktopImageLoader {
    private val defaultRemoteClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun load(
        source: String,
        base64: String? = null,
        mimeType: String? = null,
        mediaContext: DesktopMediaContext = DesktopMediaContext(),
        policy: DesktopRendererPolicy = DesktopRendererPolicy(),
        maxWidth: Int = DesktopImageLimits.DEFAULT_MAX_WIDTH,
        maxHeight: Int = DesktopImageLimits.DEFAULT_MAX_HEIGHT,
    ): DesktopImageResult {
        if (!policy.enableImageDecode) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.DISABLED, L.desktopRender.rendererFallback)
        }
        policy.injectFailure?.invoke("image")?.let {
            return DesktopImageResult.Failed(DesktopImageFailureKind.ERROR, it.message ?: L.desktopRender.imageUnsupported)
        }

        val effectiveSource = when {
            source.isNotBlank() -> source.trim()
            !base64.isNullOrBlank() -> "data:${mimeType ?: "image/png"};base64,$base64"
            else -> return DesktopImageResult.Failed(DesktopImageFailureKind.MISSING, L.desktopRender.imageMissing)
        }

        val cacheKey = DesktopImageCache.keyFor(effectiveSource, maxWidth, maxHeight)
        DesktopImageCache.get(cacheKey)?.let { return it }

        val loaded = withContext(Dispatchers.IO) {
            coroutineContext.ensureActive()
            loadUncached(effectiveSource, mediaContext, policy, maxWidth, maxHeight)
        }
        if (loaded is DesktopImageResult.Ready) {
            DesktopImageCache.put(cacheKey, loaded)
        }
        return loaded
    }

    private suspend fun loadUncached(
        source: String,
        mediaContext: DesktopMediaContext,
        policy: DesktopRendererPolicy,
        maxWidth: Int,
        maxHeight: Int,
    ): DesktopImageResult {
        // 1. Inline data: URI
        if (source.startsWith("data:", ignoreCase = true)) {
            return loadDataUri(source, mediaContext, maxWidth, maxHeight)
        }

        // 2. HTTP / HTTPS (authenticated bridge or public remote)
        if (source.startsWith("http://", ignoreCase = true) || source.startsWith("https://", ignoreCase = true)) {
            val classified = SafeLinkPolicy.classify(source)
            if (classified.kind != SafeLinkPolicy.LinkKind.WEB) {
                return DesktopImageResult.Failed(DesktopImageFailureKind.BLOCKED, classified.reason ?: L.desktopRender.blockedLink)
            }
            val bridgeBase = mediaContext.bridgeBaseUrl?.trimEnd('/')
            val isBridge = bridgeBase != null && classified.target.startsWith("$bridgeBase/")
            if (isBridge && mediaContext.bridgeHttpClient != null) {
                return fetchHttp(mediaContext.bridgeHttpClient, classified.target, maxWidth, maxHeight)
            }
            if (!mediaContext.allowRemoteNetwork || !policy.allowRemoteMediaFetch) {
                return DesktopImageResult.Failed(DesktopImageFailureKind.OFFLINE, L.desktopRender.imageOffline)
            }
            val client = mediaContext.remoteHttpClient ?: defaultRemoteClient
            return fetchHttp(client, classified.target, maxWidth, maxHeight)
        }

        // 3. Reject dangerous/unsupported URI schemes (javascript:, vbscript:, content:, etc.)
        val classified = SafeLinkPolicy.classify(source)
        if (classified.kind != SafeLinkPolicy.LinkKind.FILE) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.BLOCKED, classified.reason ?: L.desktopRender.blockedLink)
        }

        // 4. Local file path (or workspace-relative image path)
        val rawPath = if (source.startsWith("file://", ignoreCase = true)) {
            HostFileUri.toPath(source)
        } else {
            resolveWorkspaceFileLink(source.substringBefore('#'), mediaContext.workspaceUri)
        }
        val file = File(rawPath)
        if (!file.exists() || !file.isFile || !file.canRead()) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.MISSING, L.desktopRender.imageMissing)
        }
        if (file.length() > DesktopImageLimits.MAX_ENCODED_BYTES) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
        }
        val bytes = runCatching { file.inputStream().use { readBounded(it, DesktopImageLimits.MAX_ENCODED_BYTES) } }.getOrNull()
            ?: return DesktopImageResult.Failed(DesktopImageFailureKind.MISSING, L.desktopRender.imageMissing)
        if (bytes === TOO_LARGE_SENTINEL) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
        }
        val mimeHint = if (file.extension.equals("svg", ignoreCase = true)) "image/svg+xml" else null
        return DesktopImageDecoder.decodeBytes(bytes, mimeHint, maxWidth, maxHeight)
    }

    private fun loadDataUri(
        dataUri: String,
        mediaContext: DesktopMediaContext,
        maxWidth: Int,
        maxHeight: Int,
    ): DesktopImageResult {
        if (!dataUri.startsWith("data:image/", ignoreCase = true)) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        }
        if (dataUri.length > DesktopImageLimits.MAX_BASE64_CHARS) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
        }
        val headerEnd = dataUri.indexOf(',').takeIf { it in 5..256 }
            ?: return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        val header = dataUri.substring(5, headerEnd)
        val isBase64 = header.endsWith(";base64", ignoreCase = true)
        val mime = header.substringBefore(';').trim().lowercase()

        // Spool large valid inline base64 into the owner's private media cache when available.
        if (isBase64 && mediaContext.inlineMediaCache != null) {
            val spooled = runCatching { mediaContext.inlineMediaCache.storedDataUri(dataUri) }.getOrNull()
            if (!spooled.isNullOrBlank() && spooled.startsWith("file:")) {
                val path = runCatching { File(java.net.URI(spooled)) }.getOrNull()
                if (path != null && path.isFile && path.length() <= DesktopImageLimits.MAX_ENCODED_BYTES) {
                    val bytes = runCatching { path.readBytes() }.getOrNull()
                    if (bytes != null) return DesktopImageDecoder.decodeBytes(bytes, mime, maxWidth, maxHeight)
                }
            }
        }

        val bytes = if (isBase64) {
            runCatching {
                val payload = dataUri.substring(headerEnd + 1)
                if (payload.length > DesktopImageLimits.MAX_BASE64_CHARS) return@runCatching TOO_LARGE_SENTINEL
                val decoded = Base64.getMimeDecoder().decode(payload)
                if (decoded.size > DesktopImageLimits.MAX_ENCODED_BYTES) TOO_LARGE_SENTINEL else decoded
            }.getOrNull() ?: return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        } else if (mime == "image/svg+xml") {
            val rawSvg = runCatching { URLDecoder.decode(dataUri.substring(headerEnd + 1), "UTF-8") }
                .getOrDefault(dataUri.substring(headerEnd + 1))
            val utf8 = rawSvg.toByteArray(Charsets.UTF_8)
            if (utf8.size > DesktopImageLimits.MAX_SVG_BYTES) TOO_LARGE_SENTINEL else utf8
        } else {
            return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
        }

        if (bytes === TOO_LARGE_SENTINEL) {
            return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
        }
        return DesktopImageDecoder.decodeBytes(bytes, mime, maxWidth, maxHeight)
    }

    private suspend fun fetchHttp(
        client: OkHttpClient,
        url: String,
        maxWidth: Int,
        maxHeight: Int,
    ): DesktopImageResult {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "image/png,image/jpeg,image/webp,image/gif,image/svg+xml,image/*;q=0.8")
                .build()
            client.newCall(req).execute().use { resp ->
                coroutineContext.ensureActive()
                if (!resp.isSuccessful) {
                    return DesktopImageResult.Failed(DesktopImageFailureKind.MISSING, L.desktopRender.imageMissing)
                }
                val contentType = resp.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
                if (contentType != null && (contentType.startsWith("text/html") || contentType.contains("xhtml") || contentType.contains("javascript"))) {
                    return DesktopImageResult.Failed(DesktopImageFailureKind.UNSUPPORTED, L.desktopRender.imageUnsupported)
                }
                val body = resp.body
                if (body.contentLength() > DesktopImageLimits.MAX_ENCODED_BYTES) {
                    return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
                }
                val bytes = body.byteStream().use { readBounded(it, DesktopImageLimits.MAX_ENCODED_BYTES) }
                if (bytes === TOO_LARGE_SENTINEL) {
                    return DesktopImageResult.Failed(DesktopImageFailureKind.TOO_LARGE, L.desktopRender.imageTooLarge)
                }
                DesktopImageDecoder.decodeBytes(bytes, contentType, maxWidth, maxHeight)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            DesktopImageResult.Failed(DesktopImageFailureKind.OFFLINE, L.desktopRender.imageOffline)
        } catch (_: Throwable) {
            DesktopImageResult.Failed(DesktopImageFailureKind.ERROR, L.components.markdown.imageCouldNotBeLoaded)
        }
    }

    private val TOO_LARGE_SENTINEL = ByteArray(0)

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(min(65_536, maxBytes))
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > maxBytes) return TOO_LARGE_SENTINEL
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

@Composable
internal fun DesktopMarkdownImageView(
    source: String,
    alt: String = "",
    base64: String? = null,
    mimeType: String? = null,
    maxHeight: Dp = 320.dp,
    modifier: Modifier = Modifier,
) {
    val mediaContext = LocalDesktopMediaContext.current
    val policy = LocalDesktopRendererPolicy.current
    val selectionHost = LocalUiSelectionHost.current
    val externalOpener = LocalDesktopExternalUrlOpener.current
    val onBlockedLink = LocalDesktopBlockedLinkObserver.current
    val ink = messageInk()

    var result by remember(source, base64, mimeType, policy.enableImageDecode, mediaContext.allowRemoteNetwork) {
        mutableStateOf<DesktopImageResult?>(null)
    }
    var lightbox by remember { mutableStateOf(false) }

    LaunchedEffect(source, base64, mimeType, mediaContext, policy) {
        result = DesktopImageLoader.load(
            source = source,
            base64 = base64,
            mimeType = mimeType,
            mediaContext = mediaContext,
            policy = policy,
        )
    }

    val current = result
    Column(
        modifier = modifier.fillMaxWidth().blockMargin(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when (current) {
            null -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, ink?.border ?: MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().height(100.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
            }
            is DesktopImageResult.Ready -> {
                val shape = RoundedCornerShape(12.dp)
                Surface(
                    shape = shape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                    modifier = Modifier
                        .clip(shape)
                        .border(BorderStroke(1.dp, ink?.border ?: MaterialTheme.colorScheme.outlineVariant), shape)
                        .clickable(role = Role.Image) { lightbox = true }
                        .testTag("desktop-image-ready"),
                ) {
                    Image(
                        bitmap = current.bitmap,
                        contentDescription = alt.ifBlank { L.components.a11y.image },
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp, max = maxHeight),
                    )
                }
            }
            is DesktopImageResult.Failed -> {
                DesktopImageFallbackCard(
                    alt = alt,
                    source = source,
                    failure = current,
                    onCopy = { selectionHost.copyText("Image source", source.ifBlank { alt }) },
                    onOpenExternal = if (SafeLinkPolicy.isSafeExternalWebUrl(source)) {
                        {
                            if (!externalOpener.open(source)) {
                                onBlockedLink(source, L.desktopRender.blockedLink)
                            }
                        }
                    } else null,
                )
            }
        }

        if (alt.isNotBlank() && current is DesktopImageResult.Ready) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = alt,
                fontSize = 11.5.sp,
                fontStyle = if (ink == null) FontStyle.Italic else FontStyle.Normal,
                color = ink?.secondary ?: MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }

    if (lightbox && current is DesktopImageResult.Ready) {
        DesktopImageLightboxDialog(
            bitmap = current.bitmap,
            title = alt.ifBlank { source.substringAfterLast('/').take(60).ifBlank { L.components.a11y.image } },
            dimensions = "${current.sourceWidth} × ${current.sourceHeight} (${current.format.uppercase()})",
            onDismiss = { lightbox = false },
        )
    }
}

@Composable
private fun DesktopImageFallbackCard(
    alt: String,
    source: String,
    failure: DesktopImageResult.Failed,
    onCopy: () -> Boolean,
    onOpenExternal: (() -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    var copied by remember(source) { mutableStateOf(false) }
    val previewSource = if (source.startsWith("data:", ignoreCase = true) && source.length > 96) {
        source.take(64) + "… (${source.length} chars)"
    } else {
        source
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceContainerHigh.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("desktop-image-fallback"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.BrokenImage, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = alt.ifBlank { L.components.markdown.imageCouldNotBeLoaded },
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = failure.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (previewSource.isNotBlank()) {
                Text(
                    text = previewSource,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (source.isNotBlank() && !source.startsWith("data:", ignoreCase = true)) {
                    TextButton(
                        onClick = { copied = onCopy() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(if (copied) ChatActionIcons.Check else ChatActionIcons.Copy, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (copied) L.common.copied else L.desktopRender.copyLink, fontSize = 11.5.sp)
                    }
                }
                if (onOpenExternal != null) {
                    OutlinedButton(
                        onClick = onOpenExternal,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(L.desktopRender.openInBrowser, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun DesktopImageLightboxDialog(
    bitmap: ImageBitmap,
    title: String,
    dimensions: String,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(0.9f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(dimensions, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close)
                    }
                }
                HorizontalDivider()
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().background(Color.Black.copy(alpha = 0.85f)).padding(16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
