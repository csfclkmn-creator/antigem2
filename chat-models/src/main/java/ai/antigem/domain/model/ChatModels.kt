package ai.antigem.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

enum class MessageRole {
    USER,
    ASSISTANT,
    TOOL,
    SYSTEM,
    SUMMARY
}

enum class ToolType {
    BASH,
    VIEW_FILE,
    EDIT_FILE,
    LIST_DIR,
    GREP_SEARCH,
    FIND,
    SEARCH_WEB,
    READ_URL,
    GENERATE_IMAGE,
    MCP,
    ASK_CHOICE,
    MATH,
    SYSTEM_NOTIFICATION,
    UNKNOWN
}

@Serializable
data class ToolCall(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "bash",
    val toolType: ToolType = ToolType.BASH,
    val command: String,
    val status: String = "RUNNING", // RUNNING, SUCCESS, FAILED, TERMINATED
    val output: String = "",
    val exitCode: Int? = null,
    val durationMs: Long? = null,
    val stepIndex: Int? = null,
    val trajectoryId: String? = null,
    val interactionType: String? = null,
    val questionnaire: ChoiceQuestionnaire? = null,
    /** Pictures the tool returned (an image read, a screenshot), drawn under the card's header. */
    val images: List<ChatAttachment> = emptyList(),
    /** A file edit that made a new file: the card says "Created file" instead of "Edited file". */
    val createdFile: Boolean = false,
    /** The chat a subagent call ran in (Claude "agent-<id>", an OpenCode child session, an Antigravity subagent conversation). */
    val linkedConversationId: String? = null,
    /** How the call was allowed or denied, when the agent records it ("Allowed · config · classifier"). */
    val permission: String? = null,
    /** The file or folder the tool worked on, as a full path (the card shows it shortened under its header). */
    val filePath: String? = null,
    /** A file read: the number of the first line of [output] (the card draws line numbers from it). */
    val firstLine: Int? = null,
    /**
     * Antigravity: the live stream sent this step without its detail (an edit's diff, a read file's text, a picture).
     * Opening the card reads that one step in full ([ToolDetailRequests]); nothing is read for cards never opened.
     */
    val detailPending: Boolean = false
)

/**
 * Cards whose full step is read only when they are opened ([ToolCall.detailPending]). The Antigravity backend sets
 * [handler]; a card calls [request] once it is open and still pending. Repeated calls for one card are cheap: the
 * backend asks for each step once.
 */
object ToolDetailRequests {
    @Volatile
    var handler: ((ToolCall) -> Unit)? = null

    fun request(toolCall: ToolCall) {
        if (toolCall.detailPending) handler?.invoke(toolCall)
    }
}

@Serializable
data class TokenUsage(
    val promptTokens: Int = 0,
    val outputTokens: Int = 0,
    val cachedTokens: Int = 0,
    val cacheCreationTokens: Int = 0,
    val totalTokens: Int = 0,
    val durationMs: Long = 0L,
    val isEstimated: Boolean = false,
    val costUsd: Double? = null,
    /** The model that produced the reply, when the agent reports it (Claude). */
    val model: String? = null,
    /** Thinking tokens, when the agent counts them apart (OpenCode; already part of [outputTokens]). */
    val reasoningTokens: Int = 0,
    /** Why the model stopped ("end_turn", "tool_use", "max_tokens"…), when known. */
    val stopReason: String? = null,
    /** The API requests that made the reply (Claude history). */
    val requestIds: List<String> = emptyList(),
    /** The permission mode the prompt was sent in (Claude: "auto", "acceptEdits", "plan"…). */
    val permissionMode: String? = null,
    /** What each API call of the reply used, in order, when the reply took more than one. */
    val apiCalls: List<ApiCallUsage> = emptyList()
)

/** One API call of a reply: its tokens (input without the cache, output, cache read and written). */
@Serializable
data class ApiCallUsage(
    val input: Int = 0,
    val output: Int = 0,
    val cacheRead: Int = 0,
    val cacheWrite: Int = 0,
    val requestId: String? = null,
    /** What the call cost, when the agent says (OpenCode). */
    val cost: Double? = null
)

@Serializable
data class ArtifactSnapshot(
    val name: String = "",
    val absoluteUri: String = "",
    val lastEdited: String = "",
    val summary: String = "",
    val requestFeedback: Boolean = false,
    val userFacing: Boolean = false
)

@Serializable
data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val role: MessageRole,
    val content: String,
    val thoughtText: String? = null,
    val thoughtDurationMs: Long? = null,
    val toolCalls: List<ToolCall> = emptyList(),
    val isStreaming: Boolean = false,
    val tokenUsage: TokenUsage? = null,
    val rawPayload: String? = null,
    val rawContent: String? = null,
    val contextSummary: String? = null,
    val stepIndex: Int? = null,
    val attachments: List<ChatAttachment> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    /** The model that wrote this reply, as the agent reports it (null when unknown). */
    val modelId: String? = null,
    /** A request an Antigravity voice call sent: [content] is what was said (the full prompt is in [rawContent]). */
    val viaVoice: Boolean = false,
    /** What the voice said while handing that request to the agent. */
    val voiceLine: String? = null,
    /** A user message: the id its project checkpoint was saved under, when the agent's transcript knows it. */
    val checkpointKey: String? = null,
    /** A user message whose [content] the chat shows collapsed (hidden parts removed): the text as it was sent. */
    val sentContent: String? = null
)

@Serializable
data class ChatAttachment(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val path: String,
    val isImage: Boolean = false,
    val isAudio: Boolean = false,
    val localUri: String? = null,
    val size: Long = 0L,
    val url: String? = null,
    val durationSeconds: Int = 0,
    val mimeType: String? = null,
    val base64: String? = null,
    /**
     * A file the agent opens in place: [path] is its real path on the agent's machine and it goes to the agent only as a
     * line in the message's hidden `<attached-files>` list (see AttachedFiles). An image may also carry [base64], a
     * shrunk copy the model sees directly. Never uploaded or inlined by the backends, except for an Antigravity cloud
     * chat (the path means nothing in Google's cloud): there the hub copies the file and sends it with the message.
     */
    val reference: Boolean = false
)
