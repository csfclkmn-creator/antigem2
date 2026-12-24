package ai.antigem.domain.model

import kotlinx.serialization.Serializable
import ai.antigem.i18n.L

enum class ThinkingLevel(private val labelText: () -> String, val tokens: Int, private val descriptionText: () -> String) {
    OFF({ L.model.models.off }, 0, { L.model.models.n0TokensDirectResponseNoReasoning }),
    LOW({ L.model.models.low }, 1024, { L.model.models.n1024Tokens4000Chars }),
    MEDIUM({ L.model.models.med }, 4096, { L.model.models.n4096Tokens16000Chars }),
    HIGH({ L.model.models.high }, 8192, { L.model.models.n8192Tokens32000Chars }),
    CUSTOM({ L.model.models.custom }, 0, { L.model.models.customTokenBudget });
    val label: String get() = labelText()
    val description: String get() = descriptionText()
}

data class ThinkingPreference(
    val level: ThinkingLevel = ThinkingLevel.MEDIUM,
    val customTokens: Int = 4096
) {
    val activeTokens: Int
        get() = if (level == ThinkingLevel.CUSTOM) customTokens else level.tokens

    val isEnabled: Boolean
        get() = level != ThinkingLevel.OFF && activeTokens > 0

    val displaySummary: String
        get() = when (level) {
            ThinkingLevel.OFF -> L.model.models.thinkingOff
            ThinkingLevel.LOW -> L.model.models.thinkingLow1k
            ThinkingLevel.MEDIUM -> L.model.models.thinkingMed4k
            ThinkingLevel.HIGH -> L.model.models.thinkingHigh8k
            ThinkingLevel.CUSTOM -> L.model.models.thinkingCustomTokens(activeTokens)
        }
}

@Serializable
data class QuotaWindowInfo(
    val window: String = "5h",
    val displayName: String = "",
    val remainingFraction: Float = 1.0f,
    val remainingPct: String = "100.0%",
    val usedPct: String = "0.0%",
    val resetTime: String? = null,
    val countdown: String = "",
    val description: String = ""
)

@Serializable
data class ModelQuotaGroup(
    val groupId: String = "",
    val groupName: String = "",
    val description: String = "",
    val fiveHour: QuotaWindowInfo? = null,
    val weekly: QuotaWindowInfo? = null
)

@Serializable
data class QuotaSummaryResponse(
    val groups: List<ModelQuotaGroup> = emptyList(),
    val lastUpdated: String? = null
)

@Serializable
data class ModelQuota(
    val modelId: String,
    val remainingFraction: Float? = null,
    val resetTime: String? = null,
    val usedPercentage: String? = null,
    val resetCountdown: String? = null,
    val weeklyRemainingFraction: Float? = null,
    val weeklyUsedPercentage: String? = null,
    val weeklyResetCountdown: String? = null,
    /** Share left of the window the chat pill shows (5h or 7d, the user's choice; 7d when there is no 5h limit). */
    val pillFraction: Float? = null,
    val pillIsWeekly: Boolean = false,
    /** The window comes with decimals (Antigravity), shown as "48.8%". */
    val pillOneDecimal: Boolean = false
) {
    val percentage: Int
        get() = remainingFraction?.let { (it * 100).toInt() } ?: 0

    /** Share left the chat pill shows, or null when this model has no limit to show. */
    val pillRemaining: Float?
        get() = pillFraction ?: remainingFraction

    /** The chat pill's text, formatted exactly like the model picker's meters ("48.8%" for Antigravity, "75%" for Claude). */
    val pillText: String?
        get() = pillRemaining?.let { quotaPercentText(it, pillOneDecimal) }
}

@Serializable
data class McpToolInfo(
    val name: String,
    val description: String = "",
    val inputSchema: String = ""
)

@Serializable
data class McpServerSpec(
    val serverName: String,
    val command: String = "",
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val serverUrl: String = "",
    val headers: Map<String, String> = emptyMap(),
    val disabled: Boolean = false,
    val disabledTools: List<String> = emptyList(),
    val cwd: String = ""
)

@Serializable
data class McpServerState(
    val name: String,
    val spec: McpServerSpec? = null,
    val status: String = "MCP_SERVER_STATUS_UNKNOWN",
    val error: String? = null,
    val tools: List<McpToolInfo> = emptyList(),
    val instructions: String? = null,
    val isEnabled: Boolean = true
)
