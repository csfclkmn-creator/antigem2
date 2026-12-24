package ai.antigem.data.agent

import ai.antigem.data.agent.queue.MessageQueueManager
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation
import ai.antigem.domain.model.ToolCall
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * State of the chat on screen, shared between ChatViewModel and the agent backend that owns the active conversation.
 */
class ChatSessionStore {
    /** Terminal events for the app-managed queue. Other sessions (Teams, Jarvis) have no listener. */
    var onTurnEnded: (AgentKind, String, Boolean, Boolean) -> Unit = { _, _, _, _ -> }
    var onThreadMoved: (AgentKind, String, String) -> Unit = { _, _, _ -> }

    val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    val currentConversation = MutableStateFlow<Conversation?>(null)
    /** The unsent conversation using the shared New Chat draft. */
    val newChatDraftId = MutableStateFlow<String?>(null)
    val messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val conversationError = MutableStateFlow<String?>(null)
    val userEmail = MutableStateFlow<String?>(null)
    val attachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    /** Copies across all drafts, including the one left when opening a saved chat. */
    val attachmentProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val terminatedToolDialog = MutableStateFlow<Pair<ToolCall, String>?>(null)

    fun activeAgent(scope: CoroutineScope, fallback: AgentKind) = currentConversation
        .map { it?.agent ?: fallback }
        .stateIn(scope, SharingStarted.Eagerly, fallback)

    /** Pause first so an immediate terminal callback cannot release the next row. */
    fun stop(queue: MessageQueueManager, backend: AgentChatBackend) {
        currentConversation.value?.let { queue.finished(it.agent, it.id, stopped = true, userStop = true) }
        backend.stopStreaming()
    }

    /** Bind once at the main chat composition root. Auxiliary sessions keep the no-op callbacks. */
    fun bindQueue(
        scope: CoroutineScope,
        ended: (AgentKind, String, Boolean, Boolean) -> Unit,
        moved: (AgentKind, String, String) -> Unit,
    ) {
        onTurnEnded = { agent, id, failed, stopped ->
            scope.launch { ended(agent, id, failed, stopped) }
        }
        onThreadMoved = { agent, from, to ->
            scope.launch { moved(agent, from, to) }
        }
    }
}
