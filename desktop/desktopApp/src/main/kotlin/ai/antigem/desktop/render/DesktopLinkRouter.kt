package ai.antigem.desktop.render

import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatMono
import ai.antigem.ui.components.FileLinkHandler
import ai.antigem.ui.components.SafeLinkPolicy
import ai.antigem.ui.components.ScopedFileLinkRouter
import ai.antigem.ui.components.ScopedFileRoute
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.io.File
import java.net.URI

/**
 * Explicit user-initiated system browser launcher.
 * Strictly validates that only safe http(s) web URLs are ever dispatched to the OS browser.
 */
internal fun interface DesktopExternalUrlOpener {
    fun open(url: String): Boolean
}

internal object SystemDesktopUrlOpener : DesktopExternalUrlOpener {
    override fun open(url: String): Boolean {
        val classified = SafeLinkPolicy.classify(url)
        if (classified.kind != SafeLinkPolicy.LinkKind.WEB) return false
        val uri = runCatching { URI(classified.target) }.getOrNull() ?: return false
        val opened = runCatching {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (opened) return true
        // Linux fallback when AWT Desktop.Action.BROWSE is unavailable (passes URI as a single argv, never a shell).
        val os = System.getProperty("os.name").orEmpty().lowercase()
        if ("linux" in os) {
            return runCatching {
                ProcessBuilder("xdg-open", classified.target).start()
                true
            }.getOrDefault(false)
        }
        return false
    }
}

internal val LocalDesktopExternalUrlOpener = staticCompositionLocalOf<DesktopExternalUrlOpener> {
    SystemDesktopUrlOpener
}

internal val LocalDesktopBlockedLinkObserver = staticCompositionLocalOf<(String, String) -> Unit> {
    { _, _ -> }
}

/**
 * Compose [UriHandler] for desktop chat, exports, shared chats and help:
 * - Normal http(s) web/video URLs open in the external OS browser only on deliberate user click.
 * - File links stay inside [fileLinkHandler] (scoped file router), never sent to the system web browser.
 * - Conversation links stay inside [fileLinkHandler.onOpenConversation].
 * - Malicious/unsupported schemes (javascript:, data:, vbscript:, intent:, etc.) are blocked safely.
 */
internal class DesktopSafeUriHandler(
    private val externalOpener: DesktopExternalUrlOpener,
    private val fileLinkHandler: FileLinkHandler,
    private val onBlocked: (url: String, reason: String) -> Unit = { _, _ -> },
) : UriHandler {
    override fun openUri(uri: String) {
        val classified = SafeLinkPolicy.classify(uri)
        when (classified.kind) {
            SafeLinkPolicy.LinkKind.WEB -> {
                if (!externalOpener.open(classified.target)) {
                    onBlocked(uri, L.desktopRender.blockedLink)
                }
            }
            SafeLinkPolicy.LinkKind.FILE -> fileLinkHandler.onOpenFile(classified.target)
            SafeLinkPolicy.LinkKind.CONVERSATION -> fileLinkHandler.onOpenConversation(classified.target)
            SafeLinkPolicy.LinkKind.BLOCKED -> onBlocked(uri, classified.reason ?: L.desktopRender.blockedLink)
        }
    }
}

private const val MAX_MARKDOWN_PREVIEW_BYTES = 2 * 1024 * 1024L

private data class DesktopScopedFileStats(
    val exists: Boolean,
    val isRegularFile: Boolean,
    val sizeBytes: Long,
    val isMarkdown: Boolean,
)

/**
 * In-window scoped file link inspector for desktop.
 * Never executes binaries, HTML, or scripts and never auto-opens files.
 * For in-scope Markdown documents, offers an explicit browser-free preview button.
 */
@Composable
internal fun DesktopFileLinkDialog(
    rawLink: String,
    workspaceUri: String?,
    onDismiss: () -> Unit,
    onPreviewMarkdown: (path: String, content: String) -> Unit,
) {
    val selectionHost = LocalUiSelectionHost.current
    val route = remember(rawLink, workspaceUri) { ScopedFileLinkRouter.route(rawLink, workspaceUri) }
    var copied by remember(rawLink) { mutableStateOf(false) }
    var previewError by remember(rawLink) { mutableStateOf<String?>(null) }

    val stats by produceState<DesktopScopedFileStats?>(null, route) {
        value = if (route is ScopedFileRoute.InScope) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(route.resolvedPath)
                    val ext = f.extension.lowercase()
                    DesktopScopedFileStats(
                        exists = f.exists(),
                        isRegularFile = f.isFile && f.canRead(),
                        sizeBytes = if (f.isFile) f.length() else 0L,
                        isMarkdown = ext == "md" || ext == "markdown",
                    )
                }.getOrNull()
            }
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (route) {
                    is ScopedFileRoute.InScope -> L.desktopRender.inWorkspaceScope
                    is ScopedFileRoute.OutOfScope -> L.desktopRender.outsideWorkspaceScope
                    is ScopedFileRoute.Invalid -> L.desktopRender.blockedLink
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val pathText = when (route) {
                    is ScopedFileRoute.InScope -> route.resolvedPath + (route.lineFragment?.let { "#$it" } ?: "")
                    is ScopedFileRoute.OutOfScope -> route.resolvedPath
                    is ScopedFileRoute.Invalid -> route.raw
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = pathText,
                        fontFamily = ChatMono,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        modifier = Modifier.padding(10.dp),
                    )
                }
                when (route) {
                    is ScopedFileRoute.InScope -> {
                        Text(
                            route.relativePath + (route.lineFragment?.let { " (#$it)" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                            color = AppColors.success,
                            fontWeight = FontWeight.Medium,
                        )
                        stats?.let { st ->
                            val detail = when {
                                !st.exists -> "File does not exist locally."
                                !st.isRegularFile -> "Path is not a readable regular file."
                                else -> "Readable local file (${formatDesktopBytes(st.sizeBytes)})"
                            }
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    is ScopedFileRoute.OutOfScope -> {
                        Text(route.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        route.workspaceRoot?.let {
                            Text("Workspace: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    is ScopedFileRoute.Invalid -> {
                        Text(route.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                previewError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val copyTarget = when (route) {
                    is ScopedFileRoute.InScope -> route.resolvedPath
                    is ScopedFileRoute.OutOfScope -> route.resolvedPath
                    is ScopedFileRoute.Invalid -> route.raw
                }
                TextButton(onClick = { copied = selectionHost.copyText("File Path", copyTarget) }) {
                    Text(if (copied) L.common.copied else L.components.fileLinkHandler.copyPath)
                }
                if (route is ScopedFileRoute.InScope && stats?.isRegularFile == true && stats?.isMarkdown == true) {
                    Button(onClick = {
                        val file = File(route.resolvedPath)
                        if (file.length() > MAX_MARKDOWN_PREVIEW_BYTES) {
                            previewError = "Markdown file exceeds 2 MB preview limit."
                        } else {
                            runCatching { file.readText(Charsets.UTF_8) }
                                .onSuccess { text ->
                                    onDismiss()
                                    onPreviewMarkdown(route.resolvedPath, text)
                                }
                                .onFailure { previewError = it.message ?: "Could not read file." }
                        }
                    }) {
                        Text(L.desktopRender.previewMarkdown)
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(L.common.close) }
        },
    )
}

internal fun formatDesktopBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.1f MB".format(mb)
}
