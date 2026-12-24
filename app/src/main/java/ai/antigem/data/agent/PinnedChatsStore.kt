package ai.antigem.data.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pure portable store for pinned conversation/team-chat IDs.
 * Platform hosts supply their own persistence (Android SharedPreferences or desktop atomic preferences).
 */
internal class PinnedChatsStore(
    initial: Set<String> = emptySet(),
    private val onPersist: (Set<String>) -> Unit = {},
) {
    private val _ids = MutableStateFlow(initial.filterTo(LinkedHashSet()) { it.isNotBlank() }.toSet())
    val ids: StateFlow<Set<String>> = _ids.asStateFlow()

    fun isPinned(id: String): Boolean = id in _ids.value

    fun setPinned(id: String, pinned: Boolean) {
        if (id.isBlank()) return
        val current = _ids.value
        val next = if (pinned) current + id else current - id
        if (next == current) return
        _ids.value = next
        onPersist(next)
    }

    fun replaceAll(ids: Set<String>, persist: Boolean = false) {
        val clean = ids.filterTo(LinkedHashSet()) { it.isNotBlank() }.toSet()
        if (clean == _ids.value) return
        _ids.value = clean
        if (persist) onPersist(clean)
    }
}
