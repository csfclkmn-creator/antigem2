package ai.antigem.ui.chat

import ai.antigem.domain.model.ChatMessage
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collectLatest

/** One backend emission belongs to one conversation. Don't copy or compare the transcript on each update. */
class ScreenFeed(val chatId: String?, messages: List<ChatMessage>, val loading: Boolean) {
    val messages = messages.forConversation(chatId)

    fun loadingFor(selected: String?): Boolean = if (selected == chatId) loading else selected != null
}

/** Selection and the previous list can arrive a frame apart. A newly created thread can still carry its draft ID. */
internal fun List<ChatMessage>.forConversation(id: String?, otherId: String? = null): List<ChatMessage> = when {
    isEmpty() || (first().conversationId == id && last().conversationId == id) -> this
    id != null && otherId != null && all { it.conversationId == otherId } -> map { it.copy(conversationId = id) }
    else -> emptyList()
}

@Immutable
interface FeedRow {
    val key: String
    val contentType: String
}

internal const val OLDER_LOADER_KEY = "older_loader"
internal const val BOTTOM_ANCHOR_KEY = "bottom_anchor"

/**
 * Build only the latest pending input while a parse runs. Keep displaying the last complete snapshot
 * until its successor is ready. A switch or clear drops both the result and the worker that owns it.
 * Inputs use identity equality, so a new token never hashes the loaded history.
 */
@Composable
internal fun <I : Any, S : Any> rememberFeedSnapshot(
    window: FeedWindowState,
    empty: Boolean,
    input: I,
    build: (I, S?) -> S?,
): S? {
    val latest by rememberUpdatedState(input)
    var shown by remember(window, empty) { mutableStateOf<S?>(null, referentialEqualityPolicy()) }
    LaunchedEffect(window, empty) {
        snapshotFlow { latest }.conflate().collect { next ->
            val previous = shown
            val result = withContext(Dispatchers.Default) { build(next, previous) }
            if (result != null) shown = result
        }
    }
    return shown
}

/** A window belongs to one session and selection. Start at the end when the first actual rows arrive. */
@Composable
internal fun rememberFeedListState(window: FeedWindowState, rows: List<FeedRow>): LazyListState {
    val state = remember(window, rows.isNotEmpty()) { LazyListState(firstVisibleItemIndex = rows.size) }
    window.anchorFor(rows)?.let { (index, offset) -> SideEffect { state.requestScrollToItem(index, offset) } }
    return state
}

/** Request one page near the boundary. Cursor-driven agents handle their own remote retries. */
@Composable
internal fun FeedPrefetch(
    state: LazyListState,
    window: FeedWindowState,
    messages: List<ChatMessage>,
    enabled: Boolean,
    hasOlder: () -> Boolean,
    loadOlder: () -> Unit,
    waitForScroll: Boolean = false,
) {
    val latest by rememberUpdatedState(messages)
    val available by rememberUpdatedState(hasOlder)
    val request by rememberUpdatedState(loadOlder)
    LaunchedEffect(state, window, enabled, waitForScroll) {
        if (!enabled) return@LaunchedEffect
        var askedAtTotal = -1
        var askedAt = 0L
        snapshotFlow {
            // A desktop message can be taller than the viewport. Don't page on every cold open.
            val atEnd = waitForScroll && !state.canScrollForward && state.canScrollBackward
            (if (atEnd) Int.MAX_VALUE else state.firstVisibleItemIndex) to state.layoutInfo.totalItemsCount
        }.collect { (first, total) ->
            if (total == 0 || first > FeedWindow.PREFETCH_ROWS) {
                askedAtTotal = -1
                if (first > FeedWindow.PREFETCH_ROWS * 3) window.dropAnchor()
                return@collect
            }
            val now = System.nanoTime() / 1_000_000
            if (total == askedAtTotal && now - askedAt < FeedWindow.ASK_AGAIN_MS) {
                window.keepInPlace(state)
                return@collect
            }
            askedAtTotal = total
            askedAt = now
            if (window.hasAbove) {
                window.olderStopped = false
                window.loadEarlier(latest, state)
            } else if (available()) {
                window.requestOlder(latest, state, request)
            }
        }
    }
}

/** The host vetoes trim during loading, live work, selection or an open interaction. */
@Composable
internal fun FeedTrim(
    state: LazyListState,
    window: FeedWindowState,
    messages: List<ChatMessage>,
    idle: () -> Boolean,
    trim: () -> Unit,
) {
    val latest by rememberUpdatedState(messages)
    val allowed by rememberUpdatedState(idle)
    val release by rememberUpdatedState(trim)
    LaunchedEffect(state, window) {
        snapshotFlow { allowed() && !state.canScrollForward && !state.isScrollInProgress }.collectLatest { idleAtEnd ->
            if (!idleAtEnd) return@collectLatest
            delay(FeedWindow.TRIM_AFTER_MS)
            if (!allowed() || state.canScrollForward || state.isScrollInProgress) return@collectLatest
            window.shrink(latest)
            release()
        }
    }
}

/**
 * Keep the platform's row renderer, selection layer and scroll effects outside the list contract.
 * The last item is a stable target even when the last answer is taller than the viewport.
 */
@Composable
internal fun <R : FeedRow> WindowedChatFeed(
    rows: List<R>,
    state: LazyListState,
    modifier: Modifier,
    contentPadding: PaddingValues,
    userScrollEnabled: Boolean = true,
    overscrollEffect: OverscrollEffect? = null,
    afterRows: LazyListScope.() -> Unit = {},
    row: @Composable LazyItemScope.(Int, R) -> Unit,
) {
    LazyColumn(
        state = state,
        modifier = modifier,
        contentPadding = contentPadding,
        userScrollEnabled = userScrollEnabled,
        overscrollEffect = overscrollEffect,
    ) {
        itemsIndexed(rows, key = { _, item -> item.key }, contentType = { _, item -> item.contentType }, itemContent = row)
        afterRows()
        item(key = BOTTOM_ANCHOR_KEY) { Spacer(Modifier.height(1.dp)) }
    }
}
