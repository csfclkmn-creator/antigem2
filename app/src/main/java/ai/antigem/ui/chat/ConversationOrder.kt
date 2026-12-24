package ai.antigem.ui.chat

import ai.antigem.domain.model.Conversation
import ai.antigem.ui.drawer.HistoryRef
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Providers normally publish newest first. A refresh can briefly return an unordered
 * page, so repair just that provider before merging. Preserve source order on ties. */
internal fun mergeAgentConversations(sources: List<List<Conversation>>): List<Conversation> {
    val lists = sources.filter { it.isNotEmpty() }.map { chats ->
        if ((1 until chats.size).any { chats[it - 1].updatedAt < chats[it].updatedAt }) {
            chats.sortedByDescending { it.updatedAt }
        } else chats
    }
    if (lists.isEmpty()) return emptyList()
    val next = IntArray(lists.size)
    val total = lists.sumOf { it.size }
    val seen = HashSet<String>(total)
    val result = ArrayList<Conversation>(total)
    // At most six sorted streams. Taking the first occurrence keeps the newest
    // copy of an ID even if a conversation is listed by more than one provider.
    while (true) {
        var winner = -1
        for (i in lists.indices) {
            val chat = lists[i].getOrNull(next[i]) ?: continue
            if (winner < 0 || chat.updatedAt > lists[winner][next[winner]].updatedAt) winner = i
        }
        if (winner < 0) return result
        val chat = lists[winner][next[winner]++]
        if (seen.add(chat.id)) result.add(chat)
    }
}

/** Only Claude's controls need the descendant list. Key the result by chat so
 * a menu can never briefly offer the previous chat's children. */
@Composable
internal fun rememberChatSubagents(root: String?, chats: List<Conversation>): List<Conversation> {
    if (root == null) return emptyList()
    return key(root) {
        produceState<List<Conversation>>(emptyList(), HistoryRef(chats)) {
            value = withContext(Dispatchers.Default) {
                val children = chats.filter { it.parentConversationId != null }.groupBy { it.parentConversationId }
                val seen = hashSetOf(root)
                val out = ArrayList<Conversation>()
                fun collect(id: String) {
                    for (child in children[id].orEmpty()) if (seen.add(child.id)) {
                        out.add(child)
                        collect(child.id)
                    }
                }
                collect(root)
                out.sortedByDescending { it.createdAt }
            }
        }.value
    }
}
