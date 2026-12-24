package ai.antigem.ui.chat

import ai.antigem.ui.components.ChatAnchor
import ai.antigem.ui.components.ChatMenuKind
import ai.antigem.ui.components.ComposerDetailMenu
import ai.antigem.ui.components.LocalComposerChoices
import ai.antigem.ui.components.LocalMenuEntry
import ai.antigem.ui.components.chatAnchor
import ai.antigem.ui.components.rememberChatAnchor
import ai.antigem.ui.components.rememberChatConfirmation
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.navigationPillGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

/**
 * A jump to a prompt pauses "follow the reply" for its chat list ([FollowTail] checks it), so a reply that is still
 * streaming doesn't pull the chat back to the end. Released when the list is back at its end (the user scrolled
 * there, sent a message, or the jump itself landed there), when the next jump starts, or when the chat closes.
 */
internal object PromptJumpHold {
    private var held by mutableStateOf<LazyListState?>(null)

    fun holds(list: LazyListState): Boolean = held === list

    fun hold(list: LazyListState) {
        held = list
    }

    fun release(list: LazyListState) {
        if (held === list) held = null
    }
}

/**
 * The navigator's state, shared with the Prompts action in the composer menu. [PromptNavigator] sets [available] and resets it all when the chat changes or closes.
 */
internal class PromptNav {
    /** The chat on screen has rows: the chip shows only then. */
    var available by mutableStateOf(false)
    var listOpen by mutableStateOf(false)
    var arrowsOn by mutableStateOf(false)
    var fromCounter by mutableStateOf(false)
        private set

    fun openList(fromCounter: Boolean) {
        this.fromCounter = fromCounter
        listOpen = true
    }

    fun reset() {
        available = false
        listOpen = false
        arrowsOn = false
    }
}

// A partly visible last row can still extend underneath the measured footer.
private fun isAtEnd(list: LazyListState): Boolean = !list.canScrollForward

/** The row positions of the prompts in a chat's rows, worked out again only when the rows are a new list. */
private class PromptRows {
    private var rows: List<ChatFeedItem>? = null
    private var positions = IntArray(0)

    fun of(current: List<ChatFeedItem>): IntArray {
        if (current !== rows) {
            var n = 0
            for (r in current) if (r is ChatFeedItem.User) n++
            val out = IntArray(n)
            var j = 0
            current.forEachIndexed { i, r -> if (r is ChatFeedItem.User) out[j++] = i }
            rows = current
            positions = out
        }
        return positions
    }
}

private fun positionOf(prompts: IntArray, topIndex: Int, topOffset: Int): PromptPosition =
    promptRowPosition(prompts, topIndex, topOffset)

/** One prompt in the prompt menu. */
@Immutable
private class PromptEntry(val key: String, val number: Int, val text: String, val time: String)

private fun entriesOf(rows: List<ChatFeedItem>): List<PromptEntry> {
    val now = System.currentTimeMillis()
    val out = ArrayList<PromptEntry>()
    for (r in rows) {
        if (r !is ChatFeedItem.User) continue
        val msg = r.message
        // only the start is shown: a long pasted prompt is never scanned whole
        val text = promptPreviewText(msg.content, msg.attachments.isNotEmpty(), L.chat.promptNav.attachmentOnly)
        val time = if (msg.createdAt > 0) {
            android.text.format.DateUtils.formatSameDayTime(msg.createdAt, now, java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).toString()
        } else ""
        out.add(PromptEntry(r.key, out.size + 1, text, time))
    }
    return out
}

/** Codex and OpenCode load the newest part of a long chat: whether the chat on screen has older prompts not loaded. */
private fun olderPromptsNotLoaded(): Boolean {
    // the screen has no rows yet for the chat's older messages (they come as the list is scrolled up)
    if (FeedWindow.current?.hasAbove == true) return true
    val vm = ChatViewModelHolder.peek() ?: return false
    val conv = vm.currentConversation.value ?: return false
    return when (conv.agent) {
        ai.antigem.domain.model.AgentKind.CODEX -> vm.codexBackend.hasOlderHistory(conv.id)
        ai.antigem.domain.model.AgentKind.DSH -> vm.dshBackend.hasOlderHistory(conv.id)
        ai.antigem.domain.model.AgentKind.OPENCODE -> vm.openCodeBackend.hasOlderHistory(conv.id)
        else -> false
    }
}

/**
 * The chat's prompt navigator, for every agent (they all draw prompts as [ChatFeedItem.User] rows): the list of the
 * user's prompts and the previous / next arrows' pill. The composer menu opens them (tap: the
 * list, long press: the arrows).
 *
 * Costs nothing until used: the prompts are found only when the menu opens or the arrows are on screen, from the rows
 * already in memory. Its state is its own and [PromptNav]'s (ChatScreen's content lambda is at its capture limit).
 */
@Composable
fun PromptNavigator(
    listState: LazyListState,
    rows: List<ChatFeedItem>,
    arrowsModifier: Modifier
) {
    // the rows as they are now, read on a tap (this composable takes every new list, its parts don't)
    val nav = LocalComposerChoices.current?.prompts ?: return
    val counter = rememberChatAnchor(listState)
    val latestRows = rememberUpdatedState(rows)
    val hasRows = rows.isNotEmpty()
    val cache = remember(listState) { PromptRows() }
    val scope = rememberCoroutineScope()
    val jumpJob = remember(listState) { arrayOfNulls<Job>(1) }

    // leaving the chat (or a new list for it): its list must not stay held, the menu and arrows close
    DisposableEffect(listState, nav) {
        onDispose {
            PromptJumpHold.release(listState)
            nav.reset()
        }
    }
    // the Prompts chip shows while the chat has rows (runs only when that changes, after the reset above)
    LaunchedEffect(listState, hasRows, nav) { nav.available = hasRows }

    val jumpToRow: (Int) -> Unit = remember(listState) {
        { row: Int ->
            jumpJob[0]?.cancel()
            jumpJob[0] = scope.launch {
                PromptJumpHold.hold(listState)
                listState.scrollToItem(row)
                // after the jump is laid out: at the end already, or wait until the user gets back there
                withFrameNanos { }
                if (!isAtEnd(listState)) snapshotFlow { isAtEnd(listState) }.first { it }
                PromptJumpHold.release(listState)
            }
        }
    }

    // the arrows close once the user is back at the end of the chat (after having left it)
    if (nav.arrowsOn) {
        LaunchedEffect(listState) {
            snapshotFlow { isAtEnd(listState) }.dropWhile { it }.first { it }
            nav.arrowsOn = false
        }
    }

    if (nav.arrowsOn && hasRows) {
        PromptArrows(
            listState = listState,
            rows = latestRows,
            cache = cache,
            modifier = arrowsModifier,
            onJump = jumpToRow,
            anchor = counter,
            onOpenList = { nav.openList(fromCounter = true) },
            onClose = { nav.arrowsOn = false }
        )
    }

    val count = if (nav.listOpen) remember(listState) { cache.of(rows).size } else 0
    ComposerDetailMenu(
        expanded = nav.listOpen, onDismiss = { nav.listOpen = false },
        title = "${L.chat.promptNav.yourPrompts} · $count", icon = Icons.Filled.FormatListNumbered,
        kind = ChatMenuKind.Prompts, anchor = counter.takeIf { nav.fromCounter },
        maxHeight = 108.dp + 64.dp * count.coerceIn(1, 8)
    ) {
        val entry = LocalMenuEntry.current
        val confirm = rememberChatConfirmation()
        PromptList(listState, latestRows, cache, Modifier.weight(1f)) { key ->
            if (nav.listOpen && entry?.shown != false && entry?.accepted != true) {
                entry?.accepted = true
                nav.listOpen = false
                // A page may have been prepended since opening. Resolve the key again.
                val row = latestRows.value.indexOfFirst { it.key == key }
                if (row >= 0) {
                    confirm()
                    jumpToRow(row)
                    nav.arrowsOn = true
                }
            }
        }
    }
}

@Composable
private fun PromptArrows(
    listState: LazyListState,
    rows: State<List<ChatFeedItem>>,
    cache: PromptRows,
    modifier: Modifier,
    onJump: (Int) -> Unit,
    anchor: ChatAnchor,
    onOpenList: () -> Unit,
    onClose: () -> Unit
) {
    // read while the pill is on screen only: a binary search over the prompts' rows, redrawn when the result changes
    val position by remember(listState) {
        derivedStateOf { positionOf(cache.of(rows.value), listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) }
    }
    val p = position
    Surface(
        modifier = modifier.navigationPillGlass(CircleShape, LocalChatPage.current),
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            ArrowButton(Icons.Filled.KeyboardArrowUp, L.chat.promptNav.previousPrompt, enabled = p.previousRow >= 0) { onJump(p.previousRow) }
            // above the first prompt counts as the first (a date row can sit before it)
            val shown = if (p.total == 0) 0 else p.current.coerceAtLeast(1)
            val label = L.chat.promptNav.promptOf(shown, p.total)
            Text(
                text = "$shown/${p.total}",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .a11yMinTouchTarget(LocalTalkBackOn.current)
                    .chatAnchor(anchor, 8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClickLabel = L.chat.promptNav.yourPrompts, onClick = onOpenList)
                    .semantics { contentDescription = label }
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
            ArrowButton(Icons.Filled.KeyboardArrowDown, L.chat.promptNav.nextPrompt, enabled = p.nextRow >= 0) { onJump(p.nextRow) }
            ArrowButton(Icons.Filled.Close, L.chat.promptNav.closeArrows, enabled = true, iconSize = 16, onClick = onClose)
        }
    }
}

@Composable
private fun ArrowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean,
    iconSize: Int = 22,
    onClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .a11yMinTouchTarget(LocalTalkBackOn.current)
            .size(36.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f),
            modifier = Modifier.size(iconSize.dp)
        )
    }
}

@Composable
private fun PromptList(
    listState: LazyListState,
    rows: State<List<ChatFeedItem>>,
    cache: PromptRows,
    modifier: Modifier,
    onPick: (key: String) -> Unit
) {
    // Freeze labels and numbers for this opening. Incoming tokens need no list diff.
    val entries = remember { entriesOf(rows.value) }
    val current = remember {
        positionOf(cache.of(rows.value), listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            .current.coerceAtLeast(1)
    }
    val older = remember { olderPromptsNotLoaded() }
    val first = (current - 3 + if (older) 1 else 0).coerceAtLeast(0)
    val colors = MaterialTheme.colorScheme
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = rememberLazyListState(initialFirstVisibleItemIndex = first),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 10.dp)
    ) {
        if (older) item {
            Text(L.chat.promptNav.olderNotLoaded, Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                fontSize = 12.sp, lineHeight = 17.sp, color = colors.onSurfaceVariant)
        }
        itemsIndexed(entries, key = { _, entry -> entry.key }) { _, entry ->
            val active = entry.number == current
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(15.dp))
                    .background(if (active) colors.primary.copy(alpha = .12f) else Color.Transparent)
                    .semantics(mergeDescendants = true) { selected = active }
                    .clickable(role = Role.Button) { onPick(entry.key) }
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Box(
                    Modifier.size(30.dp).background(if (active) colors.primary else colors.onSurface.copy(alpha = .06f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(entry.number.toString(), fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, color = if (active) colors.onPrimary else colors.onSurfaceVariant)
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(entry.text, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, color = colors.onSurface,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    if (entry.time.isNotEmpty()) {
                        Text(entry.time, fontSize = 11.sp, lineHeight = 15.sp, color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
    }
}
