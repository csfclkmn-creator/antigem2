package ai.antigem.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.i18n.L

private sealed interface PreviewRow {
    class Bubble(val message: ChatMessage) : PreviewRow
    class Block(val block: MarkdownBlock) : PreviewRow
    class Plain(val text: String) : PreviewRow
    class Footer(val message: ChatMessage) : PreviewRow
}

private class PreviewPage(val count: Int, val rows: List<PreviewRow>)

private suspend fun SharedConversationData.renderPage(index: Int): PreviewPage {
    val messages = withContext(Dispatchers.IO) { readPage(index) }
    return withContext(Dispatchers.Default) {
        val rows = mutableListOf<PreviewRow>()
        for (message in messages) {
            currentCoroutineContext().ensureActive()
            val text = message.content
            val bubble = message.role == MessageRole.USER || message.role == MessageRole.SUMMARY
            if (!bubble) {
                message.thoughtText?.takeIf { it.isNotEmpty() }?.let {
                    rows.add(PreviewRow.Block(MarkdownBlock.AgentThought(it, message.thoughtDurationMs)))
                }
            }
            // One giant line, log or table can exceed Compose's layout limits even in a lazy list.
            // Preserve all text and the original reply copy action without building a huge Markdown tree.
            if (text.length > 64 * 1024 || text.count { it == '\n' } > 1000) {
                var start = 0
                while (start < text.length) {
                    var end = minOf(text.length, start + 2048)
                    if (end < text.length && text[end - 1].isHighSurrogate()) end--
                    rows.add(PreviewRow.Plain(text.substring(start, end)))
                    start = end
                }
                for (tool in message.toolCalls) rows.add(PreviewRow.Block(MarkdownBlock.AgentTool(tool)))
            } else if (bubble) {
                rows.add(PreviewRow.Bubble(message))
            } else {
                for (block in parseMarkdownBlocks(text, message.toolCalls)) rows.add(PreviewRow.Block(block))
            }
            if (!bubble && text.isNotBlank()) rows.add(PreviewRow.Footer(message))
        }
        PreviewPage(messages.size, rows)
    }
}

@Composable
fun SharedChatViewerModal(
    data: SharedConversationData,
    onDismiss: () -> Unit
) {
    var page by remember(data) { mutableIntStateOf(0) }
    var rendered by remember(data, page) { mutableStateOf<PreviewPage?>(null) }
    var failed by remember(data, page) { mutableStateOf(false) }
    val oversized = data.oversized(page)
    LaunchedEffect(data, page) {
        if (oversized) return@LaunchedEffect
        try {
            rendered = data.renderPage(page)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("SharedChatViewer", "Could not read preview page", e)
            failed = true
        }
    }
    val content = rendered
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                // Header Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 2.dp,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = data.title.ifBlank { L.components.sharedChatViewerModal.sharedConversation },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                ) {
                                    Text(
                                        text = L.components.sharedChatViewerModal.readOnly,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }

                            Text(
                                text = when {
                                    data.pageCount > 1 -> "${page + 1} / ${data.pageCount}"
                                    content == null -> if (failed || oversized) L.components.sharedChatViewerModal.readOnly else L.common.loading
                                    else -> L.components.sharedChatViewerModal.messagescountMessagesAntigemShared(content.count)
                                },
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = L.common.close,
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                if (data.pageCount > 1) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { page = (page - 1).coerceAtLeast(0) }, enabled = page > 0) {
                            Text(L.components.sharedChatViewerModal.previousPage)
                        }
                        TextButton(onClick = { page = (page + 1).coerceAtMost(data.pageCount - 1) }, enabled = page + 1 < data.pageCount) {
                            Text(L.components.sharedChatViewerModal.nextPage)
                        }
                    }
                }
                if (content == null || content.rows.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        when {
                            oversized -> Text(L.components.sharedChatViewerModal.oversizedRecord, Modifier.padding(horizontal = 20.dp))
                            failed -> Text(L.chat.viewModel.failedToLoadSharedChatFile)
                            content == null -> CircularProgressIndicator()
                            else -> Text(L.components.sharedChatViewerModal.noMessagesFoundInThisTrajectory)
                        }
                    }
                } else {
                    LazyColumn(
                        state = rememberLazyListState(),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 12.dp)
                    ) {
                        items(content.rows.size) { index ->
                            val padding = Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                            when (val row = content.rows[index]) {
                                is PreviewRow.Bubble -> if (row.message.role == MessageRole.USER) {
                                    UserMessageBubble(message = row.message, canEdit = false, canRetry = false)
                                } else MessageBubble(message = row.message)
                                is PreviewRow.Footer -> AssistantMessageFooter(message = row.message, canRetry = false)
                                is PreviewRow.Plain -> SelectionContainer { Text(row.text, modifier = padding) }
                                is PreviewRow.Block -> {
                                    val previous = content.rows.getOrNull(index - 1) as? PreviewRow.Block
                                    val modifier = padding.padding(top = blockGap(previous?.block, row.block))
                                    if (row.block.isSelectableText) {
                                        SelectionContainer { MarkdownBlockView(row.block, modifier) }
                                    } else MarkdownBlockView(row.block, modifier)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SharedChatLoadingDialog(
    bytes: Long = 0L,
    onCancel: () -> Unit = {}
) {
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            shadowElevation = 16.dp,
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(ClaudeTerracotta.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ChatBubbleOutline,
                        contentDescription = null,
                        tint = ClaudeTerracotta,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = L.components.sharedChatViewerModal.openingSharedChat,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = L.components.sharedChatViewerModal.readingTrajectoryStepsAndConversation,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 18.sp
                )

                if (bytes > 0) {
                    Text(android.text.format.Formatter.formatShortFileSize(LocalContext.current, bytes),
                        style = MaterialTheme.typography.labelMedium)
                }
                Spacer(modifier = Modifier.height(18.dp))

                OutlinedButton(
                    onClick = onCancel,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = L.components.sharedChatViewerModal.dontOpen,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
