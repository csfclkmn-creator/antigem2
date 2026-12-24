package ai.antigem.ui.chat

import ai.antigem.domain.model.ChatMessage
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

// DeepSeek exposes the actual older-page boundary. A change in the number of
// rendered rows (e.g. expanding a tool) need not mean a page arrived.
@Composable
internal fun rememberCursorPaging(
    before: Long?,
    failures: Int,
    listState: LazyListState,
    window: FeedWindowState,
    messages: List<ChatMessage>,
    ready: Boolean,
    request: () -> Unit
): (() -> Unit)? {
    if (!ready || before == null) return null
    val load by rememberUpdatedState<() -> Unit> {
        if (!window.hasAbove) window.requestOlder(messages, listState, request)
    }
    if (failures >= 2) return load
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(listState, window, before, failures, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // Let the new rows and the reading anchor settle before deciding
            // whether the reader is still close to the top.
            withFrameNanos { }
            snapshotFlow {
                listState.layoutInfo.totalItemsCount > 0 &&
                    listState.firstVisibleItemIndex <= FeedWindow.PREFETCH_ROWS
            }.collectLatest { nearTop ->
                if (nearTop) {
                    // A real timer also fires when the reader stays still at the top.
                    // Leaving the prefetch region or switching chats cancels the wait.
                    if (failures == 1) delay(FeedWindow.ASK_AGAIN_MS)
                    load()
                }
            }
        }
    }
    return null
}
