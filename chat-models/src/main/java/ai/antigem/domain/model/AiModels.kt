package ai.antigem.domain.model

import ai.antigem.i18n.L
import kotlinx.serialization.Serializable

/** A message sent while the agent was working, waiting to be delivered (shown in the queued-messages card). */
data class QueuedMessage(
    val id: String,
    val text: String,
    val attachmentCount: Int = 0,
    /** "Send now" is offered (interrupts the current work and delivers this message). */
    val canSendNow: Boolean = true,
    /** "Delete" is offered (the message is removed from the queue). */
    val canDelete: Boolean = true,
    /** Not confirmed by the agent yet (just sent from this app). */
    val isPending: Boolean = false
)

enum class ModelFamily {
    CLAUDE,
    GEMINI,
    OTHER
}

@Serializable
data class AiModel(
    val id: String,
    val displayName: String,
    val family: ModelFamily = when {
        id.contains("claude", ignoreCase = true) || displayName.contains("claude", ignoreCase = true) -> ModelFamily.CLAUDE
        else -> ModelFamily.GEMINI
    },
    val supportsThinking: Boolean = id.contains("thinking", ignoreCase = true) || id.contains("flash", ignoreCase = true) || id.contains("pro", ignoreCase = true) || id.contains("high", ignoreCase = true) || id.contains("medium", ignoreCase = true) || id.contains("low", ignoreCase = true),
    val description: String = "",
    val isDefault: Boolean = false,
    val key: String = "",
    val baseName: String = "",
    val tier: String? = null,
    /** Whether the model reads images: false = text only (the chat warns about attached images), null = not known. */
    val supportsImages: Boolean? = null,
    /** Antigravity: the hub's family of this model when it groups it by thinking level ("gemini-4-hydrogen"), else blank. */
    val groupKey: String = "",
    /** That thinking level's id ("xhigh"); [tier] is its name ("Extra High"). */
    val levelKey: String = "",
    /**
     * Antigravity: the most context a chat with this model may use before it is compacted (the hub's `max_token_limit`,
     * e.g. 256k for a model that takes 1M); 0 = not known.
     */
    val contextLimit: Int = 0
) {
    companion object {
        val DEFAULT_MODELS = emptyList<AiModel>()

        fun fromApi(id: String, displayName: String?, description: String? = null): AiModel {
            val name = displayName?.takeIf { it.isNotBlank() } ?: formatModelName(id)
            val family = when {
                id.contains("claude", ignoreCase = true) || name.contains("claude", ignoreCase = true) -> ModelFamily.CLAUDE
                else -> ModelFamily.GEMINI
            }
            val thinking = id.contains("thinking", ignoreCase = true) || id.contains("flash", ignoreCase = true) || id.contains("pro", ignoreCase = true) || id.contains("high", ignoreCase = true) || id.contains("medium", ignoreCase = true) || id.contains("low", ignoreCase = true)
            val desc = description ?: when (family) {
                ModelFamily.CLAUDE -> L.model.models.anthropicClaudeViaAntigravity
                ModelFamily.GEMINI -> L.model.models.googleGeminiViaAntigravity
                ModelFamily.OTHER -> L.model.models.otherModelViaAntigravity
            }
            var baseName = name
            var tier: String? = null
            val tierMatch = Regex("^(.*?)\\s*\\((High|Medium|Low|Med|Thinking)\\)$", RegexOption.IGNORE_CASE).find(name)
            if (tierMatch != null) {
                baseName = tierMatch.groupValues[1].trim()
                tier = tierMatch.groupValues[2].replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
            return AiModel(
                id = id,
                displayName = name,
                family = family,
                supportsThinking = thinking,
                description = desc,
                key = id,
                baseName = baseName,
                tier = tier
            )
        }

        private fun formatModelName(id: String): String {
            if (id.startsWith("MODEL_", ignoreCase = true)) {
                return "Gemini"
            }
            return id.split("-", "_").joinToString(" ") { part ->
                part.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        }

        fun findInList(models: List<AiModel>, id: String, fallbackDisplayName: String? = null): AiModel {
            val found = models.find { it.id == id || (it.key.isNotBlank() && it.key.equals(id, ignoreCase = true)) }
            if (found != null) return found
            if (!fallbackDisplayName.isNullOrBlank()) {
                return fromApi(id.ifBlank { "gemini" }, fallbackDisplayName)
            }
            if (id.isNotBlank() && !id.startsWith("MODEL_", ignoreCase = true)) {
                return fromApi(id, null)
            }
            return if (models.isNotEmpty()) models.first() else AiModel("gemini", "Gemini")
        }
    }
}
