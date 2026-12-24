package ai.antigem.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "New Chat",
    val modelId: String = "",
    val sessionId: String = UUID.randomUUID().toString(),
    val summary: String? = null,
    val customSystemPrompt: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isRunning: Boolean = false,
    val notFullyIdle: Boolean = false,
    val hasActivity: Boolean = false,
    val runStatus: String = "CASCADE_RUN_STATUS_IDLE",
    val stepCount: Int = 0,
    val workspaceUri: String = "",
    val parentConversationId: String? = null,
    val subagentRole: String? = null,
    val subagentTypeName: String? = null,
    val nestingDepth: Int = 0,
    val agent: AgentKind = AgentKind.AGY,
    /** Archived: listed only in the sidebar's archive view. */
    val archived: Boolean = false,
    /** An Antigravity cloud chat (Remote Agents): the cloud project it runs in; null = runs on the hub's machine. */
    val cloudProjectId: String? = null,
    /** Can only be read: no sending, fork or rewind (a Claude Code subagent's transcript; the sidebar can still rename, export, share and delete it). */
    val readOnly: Boolean = false
) {
    val isCloud: Boolean get() = cloudProjectId != null
}
