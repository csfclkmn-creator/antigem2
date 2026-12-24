package ai.antigem.ui.components

import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType

/** Presentation only. A subsequent success does not establish that the command was retried. */
internal enum class ToolOutcome { SUCCESS, NON_ZERO, FAILED, STOPPED, OTHER }

internal fun ToolCall.outcome(hasContinuation: Boolean): ToolOutcome {
    when (status) {
        "TERMINATED" -> return ToolOutcome.STOPPED
        "RUNNING", "PENDING_APPROVAL", "AWAITING_CHOICE", "REJECTED" -> return ToolOutcome.OTHER
    }
    val code = exitCode
    if (code != null && code != 0) {
        // Codex presents some shell commands as read, list or search tools.
        val shell = toolType == ToolType.BASH || (interactionType == "codex" && name == "shell" &&
            (toolType == ToolType.VIEW_FILE || toolType == ToolType.LIST_DIR || toolType == ToolType.GREP_SEARCH))
        if (shell && code > 0 && (hasContinuation || (code == 1 && SIMPLE_CHECK.matches(command)))) {
            return ToolOutcome.NON_ZERO
        }
        return ToolOutcome.FAILED
    }
    return when {
        status == "FAILED" -> ToolOutcome.FAILED
        status == "SUCCESS" || code == 0 -> ToolOutcome.SUCCESS
        else -> ToolOutcome.OTHER
    }
}

// A standalone search or predicate can legitimately finish a reply with no matches.
// With shell operators the exit could belong to another command.
private val SIMPLE_CHECK = Regex("""\s*(?:grep|rg|git[ \t]+grep|test|\[)[ \t]+[^;&|\n<>]+""")
