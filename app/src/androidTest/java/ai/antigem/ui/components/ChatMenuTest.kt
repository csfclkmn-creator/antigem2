package ai.antigem.ui.components

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.ui.drawer.ChatHistoryDrawer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AppShortcut
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.window.LocalWindowComponentFrame
import top.yukonga.miuix.kmp.window.WindowComponentFrame

class ChatMenuTest {
    @get:Rule val compose = createComposeRule()

    private fun assertMenuBesideRow(row: Rect, expectAbove: Boolean = false) {
        // The in-tree host hides the covered drawer from accessibility. Measure the
        // row before opening, then the menu's scroll viewport in the same root.
        val menu = compose.onNode(hasScrollAction()).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val above = menu.bottom <= row.top + 1f
        val below = menu.top >= row.bottom - 1f
        assertTrue("The menu covered the pressed row", above || below)
        if (expectAbove) assertTrue(above)
    }

    @Test
    fun singleShortcutReceivesOneTapAndReleasesTheOverlay() {
        var taps = 0
        var open by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, true, "shortcut", AgentKind.CODEX) {
                    val anchor = rememberChatAnchor()
                    Text("Chat title", Modifier.align(Alignment.Center).chatAnchor(anchor).clickable { open = true })
                    ChatDropdownMenu(anchor, open, { open = false }) {
                        ChatMenuRow(L.common.addToHomeScreen, Icons.Outlined.AppShortcut) {
                            taps++
                            open = false
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Chat title").performClick()
        val action = compose.onNodeWithText(L.common.addToHomeScreen)
        action.assertIsDisplayed().performTouchInput { click() }
        action.assertDoesNotExist()
        compose.onNodeWithText("Chat title").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, taps) }
    }

    @Test
    fun escapeDismissesOnceAndReturnsKeyboardFocusToTheTrigger() {
        var dismissals = 0
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, false, "keyboard", AgentKind.CODEX) {
                    val input = LocalInputModeManager.current
                    val anchor = rememberChatAnchor()
                    var open by remember { mutableStateOf(false) }
                    Text("Options", Modifier.align(Alignment.Center).chatAnchor(anchor).clickable {
                        input.requestInputMode(InputMode.Keyboard)
                        anchor.focus.requestFocus()
                        open = true
                    })
                    ChatDropdownMenu(anchor, open, { dismissals++; open = false }) {
                        ChatMenuRow("Close me") { error("Escape activated the row") }
                    }
                }
            }
        }
        val trigger = compose.onNodeWithText("Options")
        trigger.performClick()
        val action = compose.onNodeWithText("Close me")
        action.assertIsFocused().performKeyInput { pressKey(Key.Escape) }
        action.assertDoesNotExist()
        trigger.assertIsFocused()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun openMenuFollowsMovingAnchorAndRespectsKeyboardSpace() {
        var raised by mutableStateOf(false)
        var dismissals = 0
        compose.setContent {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize().testTag("window")) {
                    // Supply a deterministic bottom inset even on phones with a hardware keyboard.
                    val bottom = if (raised) maxHeight * .35f else 0.dp
                    val frame = WindowComponentFrame(
                        insets = WindowInsets(bottom = bottom), topCornerRadius = 0.dp, bottomCornerRadius = 0.dp
                    )
                    CompositionLocalProvider(LocalWindowComponentFrame provides frame) {
                        ChatWindow(true, false, "moving", AgentKind.CODEX) {
                            val anchor = rememberChatAnchor()
                            var open by remember { mutableStateOf(false) }
                            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 24.dp)
                                .size(44.dp).chatAnchor(anchor).testTag("anchor").clickable { open = true })
                            ChatDropdownMenu(anchor, open, { dismissals++; open = false }, kind = ChatMenuKind.History) {
                                repeat(24) { ChatMenuRow("Row $it") {} }
                            }
                        }
                    }
                }
            }
        }
        val window = compose.onNodeWithTag("window")
        val height = window.fetchSemanticsNode().boundsInRoot.height
        val anchor = compose.onNodeWithTag("anchor")
        anchor.performClick()
        val viewport = compose.onNode(hasScrollAction())
        val before = viewport.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        compose.runOnIdle { raised = true }
        val after = viewport.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertEquals(height * .35f, before.bottom - after.bottom, 2f)
        assertTrue(after.bottom <= height * .65f)
        compose.onNodeWithText("Row 23").performScrollTo().assertIsDisplayed()
        window.performTouchInput { click(center.copy(y = height * .62f)) }
        anchor.assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, dismissals) }
    }

    @Test
    fun agentAndProjectMenusFilterTheSameListWithoutOpeningAChat() {
        val chats = listOf(
            Conversation(id = "a", title = "Red", agent = AgentKind.CODEX, workspaceUri = "/one"),
            Conversation(id = "b", title = "Blue", agent = AgentKind.CLAUDE, workspaceUri = "/one"),
            Conversation(id = "c", title = "Green", agent = AgentKind.CODEX, workspaceUri = "/two")
        )
        var opened = false
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, false, "filters", AgentKind.CODEX) {
                    ChatHistoryDrawer(conversations = chats, currentConversationId = null, agyEnabled = false,
                        onSelectConversation = { opened = true }, onNewChat = {},
                        onDeleteConversation = {}, onOpenSettings = {})
                }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(L.common.allProjects).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(L.drawer.chatHistoryDrawer.allChats).performClick()
        compose.onNodeWithText(L.common.codex).performClick()
        compose.onNodeWithText(L.common.allProjects).performClick()
        compose.onNodeWithText("one").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Blue").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Green").fetchSemanticsNodes().isEmpty() &&
                compose.onAllNodesWithText("Red").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Red").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Blue").assertDoesNotExist()
        compose.onNodeWithText("Green").assertDoesNotExist()
        compose.runOnIdle { assertFalse(opened) }
    }

    @Test
    fun longPressKeepsTheChatClosedAndDeleteRequiresConfirmation() {
        val chat = Conversation(title = "Menu test chat", agent = AgentKind.CODEX)
        var opened = false
        var deleted = false
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, false, "history", AgentKind.CODEX) {
                    ChatHistoryDrawer(
                        conversations = listOf(chat),
                        currentConversationId = null,
                        agyEnabled = false,
                        onSelectConversation = { opened = true },
                        onNewChat = {},
                        onDeleteConversation = { deleted = true },
                        onOpenSettings = {}
                    )
                }
            }
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(chat.title).fetchSemanticsNodes().isNotEmpty() }
        val trigger = compose.onNodeWithText(chat.title).performScrollTo().assertIsDisplayed()
        val row = trigger.fetchSemanticsNode().boundsInRoot
        trigger.performTouchInput { longClick() }
        assertMenuBesideRow(row)
        compose.onNodeWithText(L.drawer.chatHistoryDrawer.deleteConversation2)
            .performScrollTo().assertIsDisplayed().performTouchInput { click() }
        compose.onNodeWithText(L.drawer.chatHistoryDrawer.deleteConversation).assertIsDisplayed()
        compose.onNodeWithText(L.common.cancel).performTouchInput { click() }
        compose.onNodeWithText(chat.title).assertIsDisplayed()
        compose.runOnIdle {
            assertFalse(opened)
            assertFalse(deleted)
        }
    }

    @Test
    fun nearBottomLongMenuOpensAboveAndScrollsToLastAction() {
        var tapped = false
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, false, "last", AgentKind.CODEX) {
                    val anchor = rememberChatAnchor()
                    var open by remember { mutableStateOf(false) }
                    Box(Modifier.align(Alignment.BottomStart).safeDrawingPadding().padding(16.dp)) {
                        Text("Last session", Modifier.fillMaxWidth().chatAnchor(anchor).clickable { open = true })
                        ChatContextMenu(
                            anchor = anchor, expanded = open, title = "Last session",
                            agentLabel = "Agent", icon = {}, onDismiss = { open = false }
                        ) {
                            repeat(30) { index ->
                                ChatMenuRow("Action $index", Icons.Outlined.AppShortcut) {
                                    tapped = index == 29
                                    open = false
                                }
                            }
                        }
                    }
                }
            }
        }
        val trigger = compose.onNodeWithText("Last session")
        val row = trigger.fetchSemanticsNode().boundsInRoot
        trigger.performClick()
        assertMenuBesideRow(row, expectAbove = true)
        compose.onNodeWithText("Action 29").performScrollTo().assertIsDisplayed().performTouchInput { click() }
        trigger.assertIsDisplayed()
        compose.runOnIdle { assertTrue(tapped) }
    }
}
