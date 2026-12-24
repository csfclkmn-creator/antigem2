package ai.antigem.desktop.render

import ai.antigem.data.media.DesktopInlineMediaCache
import ai.antigem.data.media.InlineMediaCache
import ai.antigem.domain.chat.TrajectoryProcessor
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.components.ChatActionIcons
import ai.antigem.ui.components.ConversationExportCore
import ai.antigem.ui.components.FileLinkHandler
import ai.antigem.ui.components.LocalFileLinkHandler
import ai.antigem.ui.components.messagePanel
import ai.antigem.ui.components.parseMarkdownBlocks
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import exa.language_server_pb.Step
import okio.ByteString
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Base64
import java.util.Date

internal data class DesktopSharedConversationData(
    val title: String,
    val conversationId: String,
    val exportedAt: String = "",
    val messages: List<ChatMessage> = emptyList(),
)

/**
 * Browser-free desktop conversation export wrapper using shared [ConversationExportCore].
 * Agent HTML and inline scripts are always escaped and never executed.
 */
internal object DesktopConversationExporter {
    fun exportMarkdown(
        title: String,
        conversationId: String,
        messages: List<ChatMessage>,
        now: Date = Date(),
    ): String = ConversationExportCore.generateMarkdown(title, conversationId, messages, now)

    fun exportStaticHtml(
        title: String,
        conversationId: String,
        messages: List<ChatMessage>,
        now: Date = Date(),
    ): String = ConversationExportCore.generateHtml(title, conversationId, messages, now)
}

private const val MAX_SHARED_CHAT_LINES = 50_000
private const val MAX_SHARED_CHAT_LINE_CHARS = 4 * 1024 * 1024

/**
 * Read-only in-memory no-op media cache for viewing imported `.antigem` / `.jsonl` shared chats
 * without touching disk or sharing any active profile's cache.
 */
private object ReadOnlyNoOpMediaCache : InlineMediaCache() {
    override val dir: File? = null
    override val maxFileBytes: Long = 0L
    override fun decode(source: InputStream): InputStream = source
    override fun otherExtension(mime: String): String? = null
    override fun publish(part: File, file: File) {}
    override fun report(error: IOException) {}
    override fun fileForBytes(bytes: ByteString, mime: String?): File? = null
}

/**
 * Parses an `.antigem` or `.jsonl` shared conversation stream with strict line and size bounds.
 */
internal fun parseDesktopSharedChat(
    inputStream: InputStream,
    inlineMediaCache: DesktopInlineMediaCache? = null,
): DesktopSharedConversationData {
    val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
    var title = L.components.conversationShareHelper.sharedConversation
    var conversationId = "shared_${System.currentTimeMillis()}"
    var exportedAt = ""
    val steps = ArrayList<Step>()
    val fallbackMessages = ArrayList<ChatMessage>()
    var linesRead = 0

    reader.use { br ->
        while (linesRead < MAX_SHARED_CHAT_LINES) {
            val line = br.readLine() ?: break
            linesRead++
            if (line.length > MAX_SHARED_CHAT_LINE_CHARS) continue
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            runCatching {
                val json = JSONObject(trimmed)
                if (json.optString("format") == "antigem_trajectory" || json.has("version")) {
                    title = json.optString("title", title)
                    conversationId = json.optString("conversation_id", conversationId)
                    exportedAt = json.optString("exported_at", "")
                    return@runCatching
                }
                val type = json.optString("type")
                if (type == "proto_step" && json.has("data")) {
                    val bytes = Base64.getDecoder().decode(json.getString("data"))
                    steps.add(Step.ADAPTER.decode(bytes))
                } else if (type == "chat_message" || json.has("role")) {
                    val id = json.optString("id", "msg_${linesRead}_${fallbackMessages.size}")
                    val role = runCatching { MessageRole.valueOf(json.optString("role", "ASSISTANT")) }
                        .getOrDefault(MessageRole.ASSISTANT)
                    val content = json.optString("content", json.optString("text", ""))
                    val thought = json.optString("thoughtText", "").takeIf { it.isNotBlank() }
                    val createdAt = json.optLong("createdAt", json.optLong("timestamp", 0L))
                    fallbackMessages.add(
                        ChatMessage(
                            id = id,
                            conversationId = conversationId,
                            role = role,
                            content = content,
                            thoughtText = thought,
                            createdAt = createdAt,
                        )
                    )
                }
            }
        }
    }

    val messages = if (steps.isNotEmpty()) {
        val processor = object : TrajectoryProcessor(toolPreviews = false, cache = inlineMediaCache ?: ReadOnlyNoOpMediaCache) {
            override fun resolveCloudModel(name: String): String? = null
            override fun formatSize(bytes: Long): String = formatDesktopBytes(bytes)
            override fun attachedFiles(text: String, idPrefix: String): List<ChatAttachment> = emptyList()
        }
        processor.ingestStepsDirect(steps, conversationId)
    } else {
        fallbackMessages
    }

    return DesktopSharedConversationData(
        title = title,
        conversationId = conversationId,
        exportedAt = exportedAt,
        messages = messages,
    )
}

/**
 * Browser-free Markdown document surface used for help documents, guides, and in-scope `.md` previews.
 * Enforces the exact same link safety, scoped file routing, and non-execution rules as chat messages.
 */
@Composable
internal fun DesktopMarkdownDocumentView(
    markdown: String,
    documentKey: String = "doc",
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val uiState = remember(documentKey) { DesktopBlockUiState() }
    val externalOpener = LocalDesktopExternalUrlOpener.current
    val fileLinkHandler = LocalFileLinkHandler.current
    val onBlocked = LocalDesktopBlockedLinkObserver.current
    val safeUriHandler = remember(externalOpener, fileLinkHandler, onBlocked) {
        DesktopSafeUriHandler(externalOpener, fileLinkHandler, onBlocked)
    }
    var fullOutput by remember { mutableStateOf<Pair<String, String>?>(null) }

    CompositionLocalProvider(
        LocalUriHandler provides safeUriHandler,
        LocalChatType provides ChatType.answer,
    ) {
        LocalUiSelectionHost.current.Selectable {
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .testTag("desktop-markdown-document"),
            ) {
                DesktopMarkdownBlocks(
                    blocks = blocks,
                    messageKey = documentKey,
                    uiState = uiState,
                    onOpenFullOutput = { title, out -> fullOutput = title to out },
                )
            }
        }
    }

    fullOutput?.let { (title, out) ->
        DesktopFullOutputDialog(title = title, output = out, onDismiss = { fullOutput = null })
    }
}

@Composable
internal fun DesktopMarkdownDocDialog(
    title: String,
    markdown: String,
    onDismiss: () -> Unit,
) {
    val selectionHost = LocalUiSelectionHost.current
    var copied by remember(markdown) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(0.88f),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title.ifBlank { L.desktopRender.helpTitle },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { copied = selectionHost.copyText(title, markdown) }) {
                        Icon(if (copied) ChatActionIcons.Check else ChatActionIcons.Copy, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (copied) L.common.copied else L.common.copy, fontSize = 12.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close)
                    }
                }
                HorizontalDivider()
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    DesktopMarkdownDocumentView(markdown = markdown, documentKey = "doc_$title")
                }
            }
        }
    }
}

/**
 * Browser-free read-only shared chat viewer for `.antigem` / `.jsonl` archives on Desktop.
 * Uses the same browser-free Markdown, media, and safe link rules as the live Codex feed.
 */
@Composable
internal fun DesktopSharedChatViewer(
    data: DesktopSharedConversationData,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val selectionHost = LocalUiSelectionHost.current
    val externalOpener = LocalDesktopExternalUrlOpener.current
    val fileLinkHandler = LocalFileLinkHandler.current
    val onBlocked = LocalDesktopBlockedLinkObserver.current
    val safeUriHandler = remember(externalOpener, fileLinkHandler, onBlocked) {
        DesktopSafeUriHandler(externalOpener, fileLinkHandler, onBlocked)
    }
    val uiState = remember(data.conversationId) { DesktopBlockUiState() }
    var copiedMd by remember(data) { mutableStateOf(false) }
    var fullOutput by remember { mutableStateOf<Pair<String, String>?>(null) }

    val parsedRows = remember(data.messages) {
        data.messages.map { msg ->
            val contentToParse = buildMessageContentForMarkdown(msg)
            msg to if (msg.role == MessageRole.USER) emptyList() else parseMarkdownBlocks(contentToParse, msg.toolCalls)
        }
    }

    CompositionLocalProvider(
        LocalUriHandler provides safeUriHandler,
        LocalChatType provides ChatType.answer,
    ) {
        Surface(
            modifier = modifier.fillMaxSize().testTag("desktop-shared-chat-viewer"),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = data.title.ifBlank { L.components.sharedChatViewerModal.sharedConversation },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${L.components.sharedChatViewerModal.readOnly} · ${data.messages.size} messages",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val md = DesktopConversationExporter.exportMarkdown(data.title, data.conversationId, data.messages)
                            copiedMd = selectionHost.copyText(data.title, md)
                        }
                    ) {
                        Text(if (copiedMd) L.common.copied else L.desktopRender.exportMarkdown, fontSize = 12.sp)
                    }
                    if (onDismiss != null) {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = L.common.close)
                        }
                    }
                }
                HorizontalDivider()
                selectionHost.Selectable {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(parsedRows, key = { it.first.id }) { (msg, blocks) ->
                            val colors = MaterialTheme.colorScheme
                            val bg = if (msg.role == MessageRole.USER) AppColors.userBubble else colors.surfaceContainer
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .messagePanel(bg, colors.outlineVariant)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = msg.role.name,
                                    style = ChatType.subtitle,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary,
                                )
                                if (msg.role == MessageRole.USER) {
                                    Text(msg.content, style = ChatType.user, color = colors.onSurface)
                                } else {
                                    DesktopMarkdownBlocks(
                                        blocks = blocks,
                                        messageKey = "shared_${msg.id}",
                                        uiState = uiState,
                                        onOpenFullOutput = { title, out -> fullOutput = title to out },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fullOutput?.let { (title, out) ->
        DesktopFullOutputDialog(title = title, output = out, onDismiss = { fullOutput = null })
    }
}

/**
 * Formats a non-user [ChatMessage] for [parseMarkdownBlocks] using the same thought-wrapping convention
 * as Android's `ChatFeedCache`, preserving inline thoughts without duplicating embedded tags.
 */
internal fun buildMessageContentForMarkdown(msg: ChatMessage): String {
    val durTag = msg.thoughtDurationMs?.takeIf { it > 0 }?.let { ":$it" }.orEmpty()
    val thought = msg.thoughtText
    return if (!thought.isNullOrEmpty() && !msg.content.contains("<!-- thought") && !msg.content.contains("<thought")) {
        "<!-- thought$durTag -->\n$thought\n<!-- /thought -->\n${msg.content}"
    } else {
        msg.content
    }
}
