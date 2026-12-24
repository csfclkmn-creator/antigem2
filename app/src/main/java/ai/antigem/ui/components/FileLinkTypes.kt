package ai.antigem.ui.components

import ai.antigem.data.remote.HostFileUri
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import java.io.File
import java.net.URI

data class FileLinkHandler(
    val onOpenFile: (path: String) -> Unit = {},
    val onShowDetails: (path: String) -> Unit = {},
    val onOpenConversation: (conversationId: String) -> Unit = {}
)

object ActiveFileLinkHandlerHolder {
    @Volatile
    var current: FileLinkHandler? = null
}

val LocalFileLinkHandler = staticCompositionLocalOf {
    FileLinkHandler()
}

/** The project folder of the chat on screen (cards show paths inside it relative to it); null when unknown. */
val LocalChatWorkspace = compositionLocalOf<String?> { null }

/**
 * A file link from a chat as a full path: a relative one ([Foo.kt](src/Foo.kt), as VS Code chats write them) is a file
 * in the chat's project folder (on the phone, or on the PC / server the bridge runs on). A Windows one (`/c:/x` once
 * `file://` is cut off, or `c:\x`) becomes `c:/x`, which the bridge on Windows reads (`/c:/x` it takes as relative).
 */
fun resolveWorkspaceFileLink(path: String, workspaceUri: String?): String {
    if (HostFileUri.isWindowsPath(path)) return normalizeResolvedPath(HostFileUri.toPath(path))
    if (path.startsWith("/")) return normalizeResolvedPath(path)
    if (path.isBlank()) return path
    val base = workspaceUri?.let { HostFileUri.toPath(it) }?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return path
    val drive = base.takeIf { HostFileUri.isWindowsPath(it) }?.substringBefore('/')
    val parts = ArrayDeque((if (drive != null) base.removePrefix(drive) else base).split('/').filter { it.isNotEmpty() })
    for (seg in if (drive != null) path.split('/', '\\') else path.split('/')) {
        when (seg) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeLast()
            else -> parts.addLast(seg)
        }
    }
    return (drive ?: "") + "/" + parts.joinToString("/")
}

private fun normalizeResolvedPath(path: String): String {
    val clean = path.replace('\\', '/')
    val drive = clean.takeIf { HostFileUri.isWindowsPath(it) }?.substringBefore('/')
    val body = if (drive != null) clean.removePrefix(drive) else clean
    val absolute = drive != null || body.startsWith("/")
    val parts = ArrayDeque<String>()
    for (seg in body.split('/')) {
        when (seg) {
            "", "." -> {}
            ".." -> if (parts.isNotEmpty()) parts.removeLast()
            else -> parts.addLast(seg)
        }
    }
    return when {
        drive != null -> "$drive/" + parts.joinToString("/")
        absolute -> "/" + parts.joinToString("/")
        else -> parts.joinToString("/")
    }
}

/** Strict URL & link classifier shared across chat rendering, media cards, exports, shared chats and help. */
object SafeLinkPolicy {
    enum class LinkKind { WEB, FILE, CONVERSATION, BLOCKED }

    data class ClassifiedLink(
        val kind: LinkKind,
        val target: String,
        val reason: String? = null
    )

    private val SCHEME_PREFIX = Regex("^([A-Za-z][A-Za-z0-9+.\\-]*):")
    private val YOUTUBE_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")
    private val CONVERSATION_ID_REGEX = Regex("^[A-Za-z0-9._:-]{1,200}$")
    private val BIDI_CONTROL_REGEX = Regex("[\u200E\u200F\u061C\u202A-\u202E\u2066-\u2069]")

    /** Strips BiDi override/isolate controls so link titles cannot spoof extensions or domains. */
    fun sanitizeDisplayLabel(label: String): String = BIDI_CONTROL_REGEX.replace(label, "")

    fun hasControlChars(s: String): Boolean = s.any { it.code < 0x20 || it.code == 0x7F }

    fun classify(raw: String): ClassifiedLink {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ClassifiedLink(LinkKind.BLOCKED, "", "Empty link")
        if (hasControlChars(trimmed)) return ClassifiedLink(LinkKind.BLOCKED, trimmed, "Control characters in link")
        if (trimmed.contains("%00", ignoreCase = true)) {
            return ClassifiedLink(LinkKind.BLOCKED, trimmed, "Null byte in link")
        }

        // Windows drive paths (C:\foo or C:/foo) are file paths, not URI schemes.
        if (HostFileUri.isWindowsPath(trimmed)) {
            return ClassifiedLink(LinkKind.FILE, trimmed)
        }

        val schemeMatch = SCHEME_PREFIX.find(trimmed)
        if (schemeMatch != null) {
            val scheme = schemeMatch.groupValues[1].lowercase()
            return when (scheme) {
                "http", "https" -> validateHttpUrl(trimmed)
                "file" -> if (trimmed.startsWith("file://", ignoreCase = true)) {
                    ClassifiedLink(LinkKind.FILE, trimmed)
                } else {
                    ClassifiedLink(LinkKind.BLOCKED, trimmed, "Malformed file URI")
                }
                "conversation" -> {
                    if (!trimmed.startsWith("conversation://", ignoreCase = true)) {
                        ClassifiedLink(LinkKind.BLOCKED, trimmed, "Malformed conversation URI")
                    } else {
                        val id = trimmed.substring("conversation://".length).substringBefore('#').trim()
                        if (id.isNotEmpty() && id != "." && !id.contains("..") && CONVERSATION_ID_REGEX.matches(id)) {
                            ClassifiedLink(LinkKind.CONVERSATION, id)
                        } else {
                            ClassifiedLink(LinkKind.BLOCKED, trimmed, "Invalid conversation ID")
                        }
                    }
                }
                else -> ClassifiedLink(LinkKind.BLOCKED, trimmed, "Blocked URI scheme: $scheme")
            }
        }

        // Reject protocol-relative links (//evil.example/...)
        if (trimmed.startsWith("//")) {
            return ClassifiedLink(LinkKind.BLOCKED, trimmed, "Protocol-relative URL is not allowed")
        }
        if (trimmed.startsWith("/") || trimmed.contains('/') || trimmed.contains('.')) {
            return ClassifiedLink(LinkKind.FILE, trimmed)
        }
        return ClassifiedLink(LinkKind.BLOCKED, trimmed, "Unrecognized link format")
    }

    private fun validateHttpUrl(raw: String): ClassifiedLink {
        if (!raw.startsWith("http://", ignoreCase = true) && !raw.startsWith("https://", ignoreCase = true)) {
            return ClassifiedLink(LinkKind.BLOCKED, raw, "Malformed web URL")
        }
        if (raw.any { it.isWhitespace() || it == '<' || it == '>' || it == '"' || it == '\'' }) {
            return ClassifiedLink(LinkKind.BLOCKED, raw, "Unsafe characters in web URL")
        }
        val uri = runCatching { URI(raw) }.getOrNull()
            ?: return ClassifiedLink(LinkKind.BLOCKED, raw, "Invalid web URL")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return ClassifiedLink(LinkKind.BLOCKED, raw, "Unsupported web scheme")
        }
        val host = uri.host?.takeIf { it.isNotBlank() }
            ?: return ClassifiedLink(LinkKind.BLOCKED, raw, "Missing host in web URL")
        if (uri.rawUserInfo != null) {
            return ClassifiedLink(LinkKind.BLOCKED, raw, "Embedded credentials in URL are not allowed")
        }
        if (host.any { it.code < 0x20 || it.code == 0x7F }) {
            return ClassifiedLink(LinkKind.BLOCKED, raw, "Invalid host")
        }
        return ClassifiedLink(LinkKind.WEB, uri.toASCIIString())
    }

    fun isSafeExternalWebUrl(raw: String): Boolean = classify(raw).kind == LinkKind.WEB

    fun isSafeYouTubeVideoId(id: String): Boolean = YOUTUBE_ID_REGEX.matches(id)

    /** Returns a strictly validated YouTube https URL for deliberate external browser opening, or null. */
    fun canonicalYouTubeUrl(video: MarkdownBlock.YouTubeVideo): String? {
        val original = classify(video.originalUrl)
        if (original.kind == LinkKind.WEB) {
            val host = runCatching { URI(original.target).host?.lowercase() }.getOrNull().orEmpty()
            if (host == "youtube.com" || host == "youtu.be" || host.endsWith(".youtube.com")) {
                return original.target
            }
        }
        return if (isSafeYouTubeVideoId(video.videoId)) "https://www.youtube.com/watch?v=${video.videoId}" else null
    }

    /** Formats a file link label so a crafted title cannot hide the real target path. */
    fun safeFileDisplayLabel(linkTitle: String, linkUrl: String): String {
        val cleanTitle = sanitizeDisplayLabel(linkTitle).trim()
        val cleanPath = sanitizeDisplayLabel(linkUrl.removePrefix("file://").substringBefore('#'))
        val fileName = cleanPath.replace('\\', '/').trimEnd('/').substringAfterLast('/').ifBlank { cleanPath }
        val shortPath = cleanPath.replace('\\', '/').trimEnd('/').split('/').filter { it.isNotEmpty() }
            .takeLast(2).joinToString("/").ifBlank { cleanPath }
        return when {
            cleanTitle.isBlank() || cleanTitle.startsWith("file://", ignoreCase = true) || cleanTitle.startsWith("/") -> fileName
            cleanTitle == fileName -> cleanTitle
            else -> "$cleanTitle · $shortPath"
        }
    }
}

sealed class ScopedFileRoute {
    data class InScope(
        val resolvedPath: String,
        val relativePath: String,
        val lineFragment: String?
    ) : ScopedFileRoute()

    data class OutOfScope(
        val resolvedPath: String,
        val workspaceRoot: String?,
        val reason: String
    ) : ScopedFileRoute()

    data class Invalid(
        val raw: String,
        val reason: String
    ) : ScopedFileRoute()
}

/**
 * Resolves chat file links against the active workspace and enforces root containment
 * (including symlink escape checks when local files exist). Never executes or auto-opens files.
 */
object ScopedFileLinkRouter {
    fun route(rawLink: String, workspaceUri: String?, checkSymlinks: Boolean = true): ScopedFileRoute {
        val classified = SafeLinkPolicy.classify(rawLink)
        if (classified.kind != SafeLinkPolicy.LinkKind.FILE) {
            return ScopedFileRoute.Invalid(rawLink, classified.reason ?: "Not a file link")
        }
        val trimmed = classified.target
        val fragment = trimmed.substringAfter('#', "").takeIf { it.isNotBlank() }
        val withoutFragment = trimmed.substringBefore('#')
        val decoded = if (withoutFragment.startsWith("file://", ignoreCase = true)) {
            HostFileUri.toPath(withoutFragment)
        } else {
            decodePercentOnly(withoutFragment)
        }
        if (decoded.isBlank() || SafeLinkPolicy.hasControlChars(decoded)) {
            return ScopedFileRoute.Invalid(rawLink, "Invalid decoded file path")
        }

        val resolved = resolveWorkspaceFileLink(decoded, workspaceUri)
        val rootPath = workspaceUri?.takeIf { it.isNotBlank() }?.let { normalizeResolvedPath(HostFileUri.toPath(it)) }
        if (rootPath.isNullOrBlank()) {
            return ScopedFileRoute.OutOfScope(resolved, null, "No active workspace is open")
        }

        val rootKey = HostFileUri.folderKey(rootPath)
        val resolvedKey = HostFileUri.folderKey(resolved)
        val inLogicalScope = resolvedKey == rootKey || resolvedKey.startsWith("$rootKey/")
        if (!inLogicalScope) {
            return ScopedFileRoute.OutOfScope(resolved, rootPath, "Path is outside the active workspace")
        }

        if (checkSymlinks) {
            val rootFile = File(rootPath)
            val targetFile = File(resolved)
            if (rootFile.exists() && targetFile.exists()) {
                val canonicalRoot = runCatching { rootFile.canonicalFile }.getOrNull()
                val canonicalTarget = runCatching { targetFile.canonicalFile }.getOrNull()
                if (canonicalRoot != null && canonicalTarget != null) {
                    val cr = HostFileUri.folderKey(canonicalRoot.path)
                    val ct = HostFileUri.folderKey(canonicalTarget.path)
                    if (ct != cr && !ct.startsWith("$cr/")) {
                        return ScopedFileRoute.OutOfScope(
                            resolvedPath = canonicalTarget.path,
                            workspaceRoot = canonicalRoot.path,
                            reason = "Symlink resolves outside the active workspace"
                        )
                    }
                }
            }
        }

        val relative = if (resolvedKey == rootKey) "." else resolved.drop(rootPath.trimEnd('/').length).trimStart('/')
        return ScopedFileRoute.InScope(resolvedPath = resolved, relativePath = relative, lineFragment = fragment)
    }

    private fun decodePercentOnly(s: String): String {
        if ('%' !in s) return s
        val out = java.io.ByteArrayOutputStream(s.length)
        var i = 0
        while (i < s.length) {
            val hi = if (s[i] == '%' && i + 2 < s.length) Character.digit(s[i + 1], 16) else -1
            val lo = if (hi >= 0) Character.digit(s[i + 2], 16) else -1
            if (hi >= 0 && lo >= 0) {
                out.write(hi * 16 + lo)
                i += 3
            } else {
                val end = if (Character.isHighSurrogate(s[i]) && i + 1 < s.length) i + 2 else i + 1
                out.write(s.substring(i, end).toByteArray(Charsets.UTF_8))
                i = end
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }
}
