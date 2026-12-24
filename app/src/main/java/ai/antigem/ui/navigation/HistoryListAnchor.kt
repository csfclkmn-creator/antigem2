package ai.antigem.ui.navigation

import ai.antigem.ui.drawer.HistoryFilter
import ai.antigem.ui.drawer.HistoryListState

/**
 * Pure in-memory scroll and filter position for a [HistoryListState] and optional search copy.
 * Never serialized into Android Bundle or desktop preference files.
 */
internal class HistoryListAnchor(
    history: HistoryListState,
    search: HistoryListState? = null,
) {
    private class Position(state: HistoryListState) {
        val filter: HistoryFilter = state.filter
        val query: String = state.query
        val groups: Set<String> = state.groups
        val parents: Set<String> = state.parents
        val archived: Boolean? = state.archiveOverride
        val grouped: Boolean? = state.groupedOverride
        val target: String? = state.lastTarget
        val index: Int = state.list.firstVisibleItemIndex
        val offset: Int = state.list.firstVisibleItemScrollOffset

        fun applyTo(state: HistoryListState) {
            state.filter = filter
            state.query = query
            state.groups = groups
            state.parents = parents
            state.archiveOverride = archived
            state.groupedOverride = grouped
            state.lastTarget = target
            if (state.list.firstVisibleItemIndex != index || state.list.firstVisibleItemScrollOffset != offset) {
                state.list.requestScrollToItem(index, offset)
            }
        }
    }

    private val historyPosition = Position(history)
    private val searchPosition = search?.let { Position(it) }

    fun restore(
        history: HistoryListState,
        currentSearch: HistoryListState?,
        setSearch: (HistoryListState?) -> Unit,
    ) {
        historyPosition.applyTo(history)
        setSearch(
            searchPosition?.let { position ->
                (currentSearch ?: history.search()).also { position.applyTo(it) }
            }
        )
    }
}
