package ai.antigem.ui.drawer

import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.Conversation

/** Short single-line snippet around the first case-insensitive hit for [query]. */
internal fun messageMatch(text: String, query: String): String? {
    val index = text.indexOf(query, ignoreCase = true)
    if (index < 0 || query.isBlank()) return null
    val start = (index - 48).coerceAtLeast(0)
    val end = (index + 144).coerceAtMost(text.length)
    return (if (start > 0) "…" else "") + text.substring(start, end).replace('\n', ' ').trim() +
        (if (end < text.length) "…" else "")
}

internal fun findFirstMessageMatch(messages: List<ChatMessage>, query: String): String? {
    if (query.isBlank()) return null
    return messages.asReversed().firstNotNullOfOrNull { messageMatch(it.content, query) }
}

internal data class HistorySearchScope(
    val days: Int,
    val folder: String?,
    val workspaces: List<String>,
    val candidates: List<Conversation>,
)

internal fun filterHistorySearchCandidates(
    conversations: List<Conversation>,
    folders: HistoryFolders,
    days: Int,
    folder: String?,
    nowMillis: Long = System.currentTimeMillis(),
): HistorySearchScope {
    val paths = linkedSetOf<String>()
    val selected = conversations.filter { chat ->
        val path = folders.key(chat)
        if (path != NO_FOLDER) paths.add(path)
        (days == 0 || nowMillis - chat.updatedAt < days * 86_400_000L) && (folder == null || path == folder)
    }
    return HistorySearchScope(days, folder, paths.toList(), selected)
}

internal fun matchesHistorySearch(
    chat: Conversation,
    term: String,
    matchedMessageIds: Set<String>,
): Boolean {
    if (term.isEmpty()) return true
    return chat.title.contains(term, ignoreCase = true) ||
        chat.subagentRole?.contains(term, ignoreCase = true) == true ||
        chat.summary?.contains(term, ignoreCase = true) == true ||
        chat.modelId.contains(term, ignoreCase = true) ||
        chat.cloudProjectId?.contains(term, ignoreCase = true) == true ||
        chat.id in matchedMessageIds
}

internal fun formatRelativeTime(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    if (timestampMillis <= 0L) return ""
    val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    val months = days / 30L
    val years = days / 365L

    return when {
        minutes < 1 -> "now"
        hours < 1 -> "${minutes}m"
        days < 1 -> "${hours}h"
        days < 30 -> "${days}d"
        days < 365 -> "${months.coerceAtLeast(1)}mo"
        else -> "${years.coerceAtLeast(1)}y"
    }
}
