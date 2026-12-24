package ai.antigem.ui.drawer

import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Snapshot the filtered IDs only on request. A streaming title refresh must not restart a scan. */
private class MessageScan(val chats: List<Conversation>) {
    val snippets = mutableStateMapOf<String, String>()
    var read by mutableIntStateOf(0)
    var unavailable by mutableIntStateOf(0)
    var stopped by mutableStateOf(false)
    val running get() = !stopped && read < chats.size
}

@Composable
internal fun SearchChatsDialog(
    conversations: List<Conversation>,
    currentConversationId: String?,
    query: String,
    onQuery: (String) -> Unit,
    folders: HistoryFolders,
    loadMessages: (suspend (Conversation) -> List<ChatMessage>)?,
    onSelectConversation: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var days by remember { mutableIntStateOf(0) }
    var project by remember { mutableStateOf<String?>(null) }
    val period = days
    val folder = project
    val scope by produceState<HistorySearchScope?>(null, HistoryRef(conversations), period, folder, folders) {
        value = withContext(Dispatchers.Default) {
            filterHistorySearchCandidates(conversations, folders, period, folder)
        }
    }
    val workspaces = scope?.workspaces.orEmpty()
    val currentScope = scope?.takeIf { it.days == period && it.folder == folder }
    val candidates = currentScope?.candidates.orEmpty()
    val term = query.trim()
    var scan by remember(term, days, project) { mutableStateOf<MessageScan?>(null) }
    val job = scan
    LaunchedEffect(job, job?.stopped) {
        if (job == null || !job.running || loadMessages == null) return@LaunchedEffect
        for (chat in job.chats) {
            ensureActive()
            // One transcript at a time. Keep only a short matching preview, never an index of chat text.
            try {
                val hit = withContext(Dispatchers.IO) {
                    findFirstMessageMatch(loadMessages(chat), term)
                }
                if (hit != null) job.snippets[chat.id] = hit
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                job.unavailable++
            }
            job.read++
        }
    }
    // toMap snapshots the persistent backing map without copying each snippet.
    val hits = job?.snippets?.toMap().orEmpty()
    var matches by remember(term, period, folder) {
        mutableStateOf<List<Conversation>?>(null, referentialEqualityPolicy())
    }
    LaunchedEffect(currentScope, term, period, folder, job, hits.size) {
        if (currentScope == null) return@LaunchedEffect
        matches = withContext(Dispatchers.Default) {
            candidates.filter { chat -> matchesHistorySearch(chat, term, hits.keys) }
        }
    }
    val results = matches.orEmpty()
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(.94f).fillMaxHeight(.86f),
            shape = RoundedCornerShape(22.dp), color = colors.surface
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query, onValueChange = onQuery, singleLine = true,
                        label = { Text(L.drawer.chatHistoryDrawer.searchConversations, maxLines = 1) },
                        placeholder = { Text(L.drawer.chatHistoryDrawer.searchByTitleTopicOrModel, maxLines = 1) },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(16.dp)
                    )
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, L.common.close) }
                }
                key(term, days, project) {
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (duration in listOf(0, 1, 7, 30)) {
                                    val label = when (duration) {
                                        1 -> L.drawer.chatHistoryDrawer.today
                                        7 -> L.drawer.chatHistoryDrawer.past7d
                                        30 -> L.drawer.chatHistoryDrawer.past30d
                                        else -> L.drawer.chatHistoryDrawer.all
                                    }
                                    FilterChip(selected = days == duration, onClick = { days = duration }, label = { Text(label) })
                                }
                            }
                            if (workspaces.isNotEmpty()) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    item {
                                        FilterChip(selected = project == null, onClick = { project = null },
                                            label = { Text(L.common.allProjects) })
                                    }
                                    items(workspaces, key = { it }) { path ->
                                        FilterChip(selected = project == path, onClick = { project = path },
                                            label = { Text(folders.labels[path] ?: path) })
                                    }
                                }
                            }
                            if (loadMessages != null) {
                                TextButton(
                                    enabled = term.isNotEmpty() && candidates.isNotEmpty(),
                                    onClick = {
                                        if (job?.running == true) job.stopped = true
                                        else scan = MessageScan(candidates)
                                    }
                                ) {
                                    Text(if (job?.running == true) "${L.common.stop}  ${job.read}/${job.chats.size}"
                                        else L.drawer.chatHistoryDrawer.searchMessages)
                                }
                                if (job?.running == true) LinearProgressIndicator(Modifier.fillMaxWidth())
                                if (job != null && job.unavailable > 0) {
                                    Text(L.drawer.chatHistoryDrawer.unavailableChats(job.unavailable), style = ChatType.subtitle, color = colors.error)
                                }
                            }
                            if (matches != null) Text(L.drawer.chatHistoryDrawer.chatsFound(results.size),
                                Modifier.padding(vertical = 8.dp), style = ChatType.section, color = colors.onSurfaceVariant)
                            if (matches != null && results.isEmpty() && job?.running != true) {
                                Text(if (term.isBlank()) L.drawer.chatHistoryDrawer.noChatsInThisCategory
                                    else L.drawer.chatHistoryDrawer.noChatsMatchQueryTryDifferent(term))
                            }
                        }
                        items(results, key = { it.id }) { chat ->
                            val preview = job?.snippets?.get(chat.id) ?: chat.summary
                            Surface(
                                onClick = { onDismiss(); onSelectConversation(chat.id) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (currentConversationId == chat.id) colors.secondaryContainer else colors.surfaceContainer
                            ) {
                                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(chat.title.ifBlank { L.drawer.chatHistoryDrawer.noTitle },
                                        style = ChatType.history, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (!preview.isNullOrBlank()) Text(preview, style = ChatType.subtitle, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis, color = colors.onSurfaceVariant)
                                    val details = listOfNotNull(
                                        folders.labels[folders.key(chat)], chat.modelId.substringAfterLast('/').takeIf { it.isNotBlank() },
                                        formatRelativeTime(chat.updatedAt).takeIf { it.isNotBlank() }
                                    )
                                    if (details.isNotEmpty()) Text(details.joinToString(" · "), style = ChatType.subtitle,
                                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
