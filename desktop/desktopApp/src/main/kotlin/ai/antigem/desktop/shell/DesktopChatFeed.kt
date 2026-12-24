// Paging and bottom sentinel compared with Mangi-11/Eta 0fbbd4b, AgentChatBody.kt
// and ChatHistoryPaging.kt (GPL-3.0). Desktop keeps native wheel and selection handling.
package ai.antigem.desktop.shell

import ai.antigem.desktop.render.DesktopBlockUiState
import ai.antigem.ui.chat.*
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Keep user actions above recycled rows, scoped to this session and chat. */
internal class DesktopFeedInteractions {
    val expanded = mutableStateMapOf<String, Boolean>()
    val answers = mutableMapOf<String, QuestionDraft>()
    val blocks = DesktopBlockUiState()
}

internal class QuestionDraft {
    val selected = mutableStateMapOf<String, Set<String>>()
    val custom = mutableStateMapOf<String, String>()
}

private class RowRequest(val source: ScreenFeed, val top: String?, val older: Boolean)

@Composable
internal fun DesktopChatFeed(
    owner: Any,
    feed: ScreenFeed,
    older: Boolean,
    busy: Boolean,
    loadOlder: () -> Unit,
    trim: () -> Unit,
    loadFailed: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp, max = 460.dp),
    jumpToMessageKey: String? = null,
    onJumpHandled: () -> Unit = {},
    row: @Composable (DesktopMessageRow, DesktopFeedInteractions, Boolean) -> Unit,
) {
    val id = feed.chatId ?: return
    val tails = remember(owner) { DesktopFeedTails() }
    key(owner, id) {
        val window = remember { FeedWindowState(id) }
        val actions = remember { DesktopFeedInteractions() }
        val warm = remember { tails.take(id) }
        val messages = feed.messages
        val top = window.topFor(messages)
        val hasOlder = older && !feed.loading && messages.isNotEmpty()
        val request = remember(feed, top, hasOlder) { RowRequest(feed, top, hasOlder) }
        val built = if (messages.isEmpty()) null else {
            rememberFeedSnapshot<RowRequest, DesktopFeedRows>(window, false, request) { input, previous ->
                DesktopFeedRows.build(input.source.messages, input.top, input.older, previous ?: warm)
            }
        }
        // A kept tail is read-only until the fresh snapshot is ready, and discarded on an empty result.
        val rows = built ?: warm?.takeIf { feed.loading || messages.isNotEmpty() }
        val latest = remember { mutableStateOf<DesktopFeedRows?>(null, referentialEqualityPolicy()) }
        SideEffect { latest.value = rows }
        DisposableEffect(Unit) {
            onDispose { latest.value?.let { tails.keep(id, it) } }
        }
        if (rows == null) {
            if (messages.isNotEmpty() && !feed.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            val state = rememberFeedListState(window, rows)
            var focused by remember { mutableStateOf(false) }
            val readOnly = feed.loading || built == null
            FeedPrefetch(state, window, messages, enabled = !readOnly, hasOlder = { hasOlder },
                loadOlder = loadOlder, waitForScroll = true)
            FeedTrim(state, window, messages, idle = {
                !busy && !readOnly && !focused && actions.expanded.isEmpty() && !rows.inUse
            }, trim = trim)

            // Sample the previous layout before the replacement is measured. A scroll up, even
            // within one tall reply, suspends following until the reader returns to the end.
            val previous = remember { arrayOfNulls<DesktopMessageRow>(1) }
            SideEffect {
                if (previous[0] !== rows.last && !state.canScrollForward && !state.isScrollInProgress) {
                    state.requestScrollToItem(rows.size)
                }
                previous[0] = rows.last
            }

            LaunchedEffect(jumpToMessageKey, rows) {
                val targetKey = jumpToMessageKey ?: return@LaunchedEffect
                val index = rows.indexOfFirst { it is DesktopMessageRow && (it.message.id == targetKey || it.key == targetKey) }
                if (index >= 0) {
                    state.scrollToItem(index)
                }
                onJumpHandled()
            }

            BoxWithConstraints(modifier) {
                val side = ((maxWidth - MaxChatContentWidth) / 2).coerceAtLeast(0.dp)
                LocalUiSelectionHost.current.Selectable {
                    WindowedChatFeed(
                        rows, state,
                        modifier = Modifier.fillMaxWidth().testTag("chat-feed")
                            .onFocusChanged { focused = it.hasFocus }
                            .feedKeys(state).focusable(),
                        contentPadding = PaddingValues(start = side, top = 10.dp, end = side, bottom = 14.dp),
                    ) { _, item ->
                        when (item) {
                            DesktopOlderLoader -> FeedOlderLoaderRow(window.olderStopped, onRetry = if (!loadFailed || !hasOlder || window.hasAbove) null else {
                                { window.requestOlder(messages, state, loadOlder) }
                            })
                            is DesktopMessageRow -> Box(Modifier.padding(bottom = 10.dp)) {
                                row(item, actions, readOnly)
                            }
                            else -> error("Unknown desktop feed row")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.feedKeys(state: LazyListState): Modifier {
    val scope = rememberCoroutineScope()
    val line = with(LocalDensity.current) { 40.dp.toPx() }
    return onKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown || event.isShiftPressed || event.isAltPressed ||
            event.isCtrlPressed || event.isMetaPressed) return@onKeyEvent false
        val page = state.layoutInfo.viewportSize.height * .9f
        when (event.key) {
            Key.MoveHome -> scope.launch { state.scrollToItem(0) }
            Key.MoveEnd -> scope.launch { state.scrollToItem((state.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }
            Key.PageUp -> scope.launch { state.scrollBy(-page) }
            Key.PageDown -> scope.launch { state.scrollBy(page) }
            Key.DirectionUp -> scope.launch { state.scrollBy(-line) }
            Key.DirectionDown -> scope.launch { state.scrollBy(line) }
            else -> return@onKeyEvent false
        }
        true
    }
}
