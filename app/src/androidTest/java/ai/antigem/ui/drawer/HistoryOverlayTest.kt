package ai.antigem.ui.drawer

import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatSettingsOverlay
import ai.antigem.ui.chat.HistorySettingsSlide
import ai.antigem.ui.chat.historyBehindSettings
import ai.antigem.ui.chat.historySettingsSlide
import ai.antigem.ui.components.hiddenWhileOffscreen
import ai.antigem.ui.settings.HomeRefreshes
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.SettingsSection
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HistoryOverlayTest {
    @get:Rule val compose = createComposeRule()

    @Test fun preparedSettingsIsHiddenAndChecksRunOnceAfterEntry() {
        lateinit var pane: HistoryPaneState
        val mounts = AtomicInteger()
        val checks = AtomicInteger()
        var open by mutableStateOf(false)
        var cardVisible by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    pane = rememberHistoryPaneState()
                    val slide = historySettingsSlide(open)
                    HistoryPane(pane, active = slide == null, gesturesEnabled = true, history = {
                        Text("Gear", Modifier.clickable { open = true })
                    }) {}
                    ChatSettingsOverlay(open, slide, pane) {
                        val scope = rememberCoroutineScope()
                        val refresh = remember(scope) { HomeRefreshes(scope) }
                        DisposableEffect(Unit) {
                            mounts.incrementAndGet()
                            onDispose { }
                        }
                        if (cardVisible) {
                            refresh.Once(SettingsSection.GITHUB) { checks.incrementAndGet() }
                        }
                        Text(if (LocalSettingsPresented.current) "Settings" else "Hidden settings")
                    }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(0, mounts.get())
            pane.show()
        }
        compose.waitUntil(5_000) { mounts.get() == 1 }
        compose.onNodeWithText("Hidden settings").assertDoesNotExist()
        assertEquals(0, checks.get())
        compose.onNodeWithText("Gear").performClick()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, mounts.get())
            assertEquals(1, checks.get())
            cardVisible = false
        }
        compose.runOnIdle { cardVisible = true }
        compose.runOnIdle { assertEquals(1, checks.get()) }
    }

    @Test fun thousandChatsAreReadyBeforeOpeningAndReusedAcrossSwipes() {
        lateinit var pane: HistoryPaneState
        var chats by mutableStateOf(List(1_000) { Conversation(id = "c$it", title = "Station $it", updatedAt = 2000L - it) })
        compose.setContent {
            MaterialTheme {
                pane = rememberHistoryPaneState()
                HistoryPane(pane, active = true, gesturesEnabled = true, history = {
                    ChatHistoryDrawer(
                        pane = pane, isOpen = pane.revealed, conversations = chats,
                        currentConversationId = null, agyEnabled = false, onSelectConversation = {},
                        onNewChat = {}, onDeleteConversation = {}, onOpenSettings = {}
                    )
                }) {}
            }
        }
        compose.waitForIdle()
        compose.waitUntil(5_000) { pane.history.snapshot?.count == chats.size }
        val initial = compose.runOnIdle { requireNotNull(pane.history.snapshot) }
        compose.onRoot().performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertTrue(pane.open)
            assertSame(initial, pane.history.snapshot)
            pane.history.list.requestScrollToItem(250, 13)
        }
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.runOnIdle {
            assertTrue(pane.drawer.isClosed)
            assertSame(initial, pane.history.snapshot)
            chats = chats.toMutableList().also { it[900] = it[900].copy(title = "Updated") }
        }
        compose.waitUntil(5_000) {
            (pane.history.snapshot?.rows?.get("c900") as? HistoryRow.Session)?.chat?.title == "Updated"
        }
        val updated = compose.runOnIdle { requireNotNull(pane.history.snapshot) }
        compose.onRoot().performTouchInput { swipeRight() }
        compose.runOnIdle {
            assertSame(updated, pane.history.snapshot)
            assertSame(initial.rows["c250"], updated.rows["c250"])
            assertEquals(250, pane.history.list.firstVisibleItemIndex)
            assertEquals(13, pane.history.list.firstVisibleItemScrollOffset)
        }
    }

    @Test fun settingsFadesAndMovesWithOpenHistoryEvenWhenInterrupted() {
        lateinit var pane: HistoryPaneState
        lateinit var history: LayoutCoordinates
        lateinit var settings: LayoutCoordinates
        var motion: HistorySettingsSlide? = null
        var open by mutableStateOf(false)
        val chats = List(60) { Conversation(id = "id-$it", title = "Chat $it") }
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.fillMaxSize()) {
                    pane = rememberHistoryPaneState()
                    val slide = historySettingsSlide(open)
                    motion = slide
                    HistoryPane(
                        state = pane, active = slide == null, gesturesEnabled = true,
                        modifier = Modifier.historyBehindSettings(slide).hiddenWhileOffscreen(slide == null),
                        history = {
                            ChatHistoryDrawer(
                                pane = pane, conversations = chats, currentConversationId = null,
                                isOpen = pane.revealed, agyEnabled = false, onSelectConversation = {},
                                onNewChat = {}, onDeleteConversation = {}, onOpenSettings = { open = true },
                                modifier = Modifier.onGloballyPositioned { history = it }
                            )
                        }
                    ) {}
                    ChatSettingsOverlay(visible = open, slide = slide) {
                        Box(Modifier.fillMaxSize().onGloballyPositioned { settings = it }) {
                            Text("Settings page")
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.waitUntil(5_000) { pane.history.snapshot?.count == chats.size }
        compose.runOnIdle { pane.show() }
        compose.runOnIdle { pane.history.list.requestScrollToItem(20, 13) }
        val gear = compose.onNodeWithContentDescription(L.common.settings)
        val start = compose.runOnIdle { history.positionInRoot() }
        fun assertAligned() {
            val distance = settings.size.width - settings.positionInRoot().x
            assertEquals(start.x - distance * .25f, history.positionInRoot().x, 1f)
            assertEquals(start.y, history.positionInRoot().y, 1f)
            assertTrue(pane.open)
        }
        gear.performClick()
        compose.onNodeWithText("Settings page").assertIsDisplayed()
        gear.assertDoesNotExist()
        compose.runOnIdle {
            assertAligned()
            assertEquals(1f, requireNotNull(motion).opacity.value, 0f)
            open = false
        }
        gear.assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            gear.performClick()
            compose.mainClock.advanceTimeBy(96)
            compose.runOnIdle {
                val width = settings.size.width.toFloat()
                val distance = width - settings.positionInRoot().x
                assertTrue(distance > 0f && distance < width)
                val opacity = requireNotNull(motion).opacity.value
                assertTrue(opacity > 0f && opacity < 1f)
                assertAligned()
                open = false
            }
            compose.mainClock.advanceTimeBy(48)
            compose.runOnIdle {
                assertAligned()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        gear.assertIsDisplayed()
        compose.onNodeWithText("Settings page").assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(pane.open)
            assertEquals(20, pane.history.list.firstVisibleItemIndex)
            assertEquals(13, pane.history.list.firstVisibleItemScrollOffset)
            assertEquals(start, history.positionInRoot())
        }
    }

    @Test fun searchReusesTheScrolledPositionThenRestoresItAfterFiltering() {
        lateinit var pane: HistoryPaneState
        val chats = List(80) { Conversation(id = "train-$it", title = "Station $it") }
        compose.setContent {
            MaterialTheme {
                pane = rememberHistoryPaneState()
                HistoryPane(pane, active = true, gesturesEnabled = true, history = {
                    ChatHistoryDrawer(
                        pane = pane, isOpen = pane.revealed, conversations = chats,
                        currentConversationId = null, agyEnabled = false, groupByWorkspace = false,
                        onSelectConversation = { error("Search opened a conversation") },
                        onNewChat = {}, onDeleteConversation = {}, onOpenSettings = {}
                    )
                }) {}
            }
        }
        compose.waitForIdle()
        compose.waitUntil(5_000) { pane.history.snapshot?.count == chats.size }
        compose.runOnIdle { pane.show() }
        compose.runOnIdle { pane.history.list.requestScrollToItem(30, 13) }
        fun position(state: HistoryListState) = with(state.list) {
            firstVisibleItemIndex to firstVisibleItemScrollOffset
        }
        val original = compose.runOnIdle { position(pane.history) }
        assertEquals(30 to 13, original)
        compose.onNodeWithContentDescription(L.drawer.chatHistoryDrawer.searchChats).performClick()
        val field = compose.onNode(hasSetTextAction()).assertIsFocused()
        compose.runOnIdle { assertEquals(original, position(requireNotNull(pane.search))) }
        field.performTextInput("tion 79")
        compose.waitUntil(5_000) { pane.search?.snapshot?.count == 1 }
        compose.onNodeWithText("Station 79").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0 to 0, position(requireNotNull(pane.search))) }
        compose.onNodeWithContentDescription(L.common.close).performClick()
        field.assertDoesNotExist()
        compose.runOnIdle {
            assertTrue(pane.open)
            assertEquals(original, position(pane.history))
        }
    }

    @Test fun searchOnlyBecomesEditableWhenActivated() {
        lateinit var pane: HistoryPaneState
        val chats = listOf(Conversation(id = "sample", title = "Example chat"))
        compose.setContent {
            MaterialTheme {
                pane = rememberHistoryPaneState()
                HistoryPane(pane, active = true, gesturesEnabled = true, history = {
                    ChatHistoryDrawer(
                        pane = pane, isOpen = pane.revealed, conversations = chats, onOpenAccounts = {},
                        currentConversationId = null, agyEnabled = false, onSelectConversation = {},
                        onNewChat = {}, onDeleteConversation = {}, onOpenSettings = {}
                    )
                }) {}
            }
        }
        compose.waitForIdle()
        compose.waitUntil(5_000) { pane.history.snapshot?.count == chats.size }
        compose.runOnIdle { pane.show() }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        fun positions() = listOf(L.drawer.chatHistoryDrawer.miniApps, L.agents.accountsUi.accounts, "Example chat")
            .map { compose.onNodeWithText(it).fetchSemanticsNode().positionInRoot.y }
        val initial = positions()
        compose.onNodeWithContentDescription(L.drawer.chatHistoryDrawer.searchChats).performClick()
        compose.onNode(hasSetTextAction()).assertIsFocused()
        assertEquals(initial, positions())
        compose.onNode(hasSetTextAction()).performTextInput("Example")
        assertEquals(initial, positions())
        compose.onNodeWithContentDescription(L.drawer.chatHistoryDrawer.advancedSearch).assertExists()
        compose.runOnIdle { pane.close() }
        compose.runOnIdle { pane.show() }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test fun materialSwipesOpenAndCloseHistory() {
        lateinit var pane: HistoryPaneState
        compose.setContent {
            MaterialTheme {
                pane = rememberHistoryPaneState()
                HistoryPane(pane, active = true, gesturesEnabled = true, history = {}) {}
            }
        }
        compose.onRoot().performTouchInput { swipeRight() }
        compose.runOnIdle { assertTrue(pane.drawer.isOpen) }
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.runOnIdle { assertTrue(pane.drawer.isClosed) }
    }

    @Test fun phoneChatStaysFixed() = exerciseOverlay(360, LayoutDirection.Ltr)
    @Test fun wideRtlChatStaysFixed() = exerciseOverlay(900, LayoutDirection.Rtl)

    private fun exerciseOverlay(widthDp: Int, direction: LayoutDirection) {
        lateinit var pane: HistoryPaneState
        lateinit var chat: Pair<Offset, IntSize>
        lateinit var history: Pair<Offset, IntSize>
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    pane = rememberHistoryPaneState()
                    HistoryPane(
                        state = pane, active = true, gesturesEnabled = true,
                        modifier = Modifier.requiredWidth(widthDp.dp),
                        history = {
                            Box(Modifier.fillMaxSize().onGloballyPositioned { history = it.positionInRoot() to it.size })
                        }
                    ) {
                        Box(Modifier.fillMaxSize().onGloballyPositioned { chat = it.positionInRoot() to it.size })
                    }
                }
            }
        }
        val initial = compose.runOnIdle {
            assertFalse(pane.revealed)
            chat
        }
        compose.runOnUiThread { pane.show() }
        compose.runOnIdle {
            assertTrue(pane.drawer.isOpen)
            assertEquals(initial, chat)
            val start = if (direction == LayoutDirection.Ltr) 0 else chat.second.width - history.second.width
            assertEquals(chat.first.x + start, history.first.x, 1f)
            if (widthDp == 360) assertEquals(chat.second.width * .82f, history.second.width.toFloat(), 1f)
        }
        // A chat selection must still close immediately, even with the animation clock paused.
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { pane.closeForChat() }
            compose.runOnIdle { assertTrue(pane.drawer.isClosed) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertEquals(initial, chat) }
        compose.runOnUiThread { pane.show() }
        compose.runOnIdle { pane.close() }
        compose.runOnIdle { assertTrue(pane.drawer.isClosed) }
    }
}
