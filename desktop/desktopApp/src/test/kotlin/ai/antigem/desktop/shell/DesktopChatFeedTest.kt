package ai.antigem.desktop.shell

import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.desktop.theme.DesktopTheme
import ai.antigem.domain.model.ToolCall
import ai.antigem.i18n.L
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.ui.chat.FeedTrim
import ai.antigem.ui.chat.FeedWindow
import ai.antigem.ui.chat.FeedWindowState
import ai.antigem.ui.chat.ScreenFeed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class DesktopChatFeedTest {
    @get:Rule val compose = createComposeRule()

    private fun messages(id: String, range: IntRange) = range.map {
        ChatMessage("id$it", id, if (it % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT, "$id $it")
    }

    private var owner by mutableStateOf(Any())
    private var feed by mutableStateOf(ScreenFeed("A", messages("A", 0..23), false))
    private var older by mutableStateOf(false)
    private var requests = 0
    private val active = mutableSetOf<String>()
    private var disposed = false
    private var closed by mutableStateOf(false)

    private fun show() {
        compose.setContent {
            if (!closed) Box(Modifier.size(500.dp, 260.dp)) {
                DesktopChatFeed(owner, feed, older, false, { requests++ }, {}) { row, _, preview ->
                    DisposableEffect(row.key) {
                        active.add(row.key)
                        onDispose { active.remove(row.key) }
                    }
                    Text((if (preview) "kept " else "") + row.text, Modifier.height(50.dp))
                }
                DisposableEffect(Unit) { onDispose { disposed = true } }
            }
        }
    }

    private fun waitFor(text: String) {
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test fun switchingSessionsRejectsStaleRowsAndAnEmptyReloadClearsThePreview() {
        show()
        waitFor("A 23")
        compose.runOnIdle { feed = ScreenFeed("B", feed.messages, true) }
        compose.onNodeWithText("A 23").assertDoesNotExist()
        compose.runOnIdle { feed = ScreenFeed("B", messages("B", 0..23), false) }
        waitFor("B 23")
        compose.runOnIdle { feed = ScreenFeed("A", emptyList(), true) }
        waitFor("kept A 23")
        compose.runOnIdle { feed = ScreenFeed("A", emptyList(), false) }
        compose.onNodeWithText("kept A 23").assertDoesNotExist()
        compose.runOnIdle {
            owner = Any()
            feed = ScreenFeed("B", emptyList(), true)
        }
        compose.onNodeWithText("kept B 23").assertDoesNotExist()
    }

    @Test fun keyboardScrollSuspendsFollowingUntilEndAndDisposalReleasesRows() {
        show()
        waitFor("A 23")
        val list = compose.onNodeWithTag("chat-feed")
        list.performSemanticsAction(SemanticsActions.RequestFocus)
        list.performKeyInput { pressKey(Key.MoveHome) }
        waitFor("A 0")
        compose.runOnIdle {
            feed = ScreenFeed("A", feed.messages + ChatMessage("next", "A", MessageRole.ASSISTANT, "live", isStreaming = true), false)
        }
        compose.waitForIdle()
        compose.onNodeWithText("A 0").assertIsDisplayed()
        list.performKeyInput { pressKey(Key.MoveEnd) }
        waitFor("live")
        compose.runOnIdle {
            feed = ScreenFeed("A", feed.messages + ChatMessage("more", "A", MessageRole.ASSISTANT, "more", isStreaming = true), false)
        }
        waitFor("more")
        compose.runOnIdle {
            assertTrue(active.size in 1..10)
            closed = true
        }
        compose.runOnIdle {
            assertTrue(disposed)
            assertTrue(active.isEmpty())
        }
    }

    @Test fun trimWaitsForAnUninterruptedIdleInterval() {
        val window = FeedWindowState("A", chosen = true)
        val state = LazyListState()
        val transcript = messages("A", 0..119)
        var idle by mutableStateOf(true)
        var trims = 0
        compose.setContent { FeedTrim(state, window, transcript, { idle }) { trims++ } }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FeedWindow.TRIM_AFTER_MS / 2)
        compose.runOnIdle { idle = false }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FeedWindow.TRIM_AFTER_MS + 100)
        compose.runOnIdle {
            assertEquals(0, trims)
            assertFalse(window.hasAbove)
            idle = true
        }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FeedWindow.TRIM_AFTER_MS + 100)
        compose.runOnIdle {
            assertEquals(1, trims)
            assertEquals("id90", window.topId)
        }
    }

    @Test fun toolExpansionSurvivesRecyclingAndAReplacedDetailUsesTheSameId() {
        val actions = DesktopFeedInteractions()
        var tool by mutableStateOf(ToolCall("step", command = "demo", output = "preview", status = "SUCCESS", detailPending = true))
        var visible by mutableStateOf(true)
        val full = "x".repeat(620) + " complete"
        compose.setContent {
            DesktopTheme(DesktopAppearancePrefs(), effectsAvailableOverride = false) {
                if (visible) androidx.compose.foundation.layout.Column {
                    DesktopToolOutput(tool, actions, false) {
                        requests++
                        tool = tool.copy(output = full, detailPending = false)
                    }
                }
            }
        }
        compose.onNodeWithText("preview").assertExists()
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithText(L.desktopCodex.loadFullOutput).performClick()
        compose.onNodeWithText(full).assertExists()
        compose.runOnIdle { visible = false }
        compose.onNodeWithText(full).assertDoesNotExist()
        compose.runOnIdle { visible = true }
        compose.onNodeWithText(full).assertExists()
        compose.onNodeWithText(L.common.collapse).performClick()
        compose.onNodeWithText(full.take(600)).assertExists()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertTrue(actions.expanded.isEmpty())
        }
    }

    @Test fun prependRestoresTheVisibleKeyAndOffsetAfterTheLoaderDisappears() {
        older = true
        feed = ScreenFeed("A", messages("A", 120..143), false)
        show()
        waitFor("A 143")
        compose.runOnIdle { assertEquals(0, requests) }
        compose.onNodeWithTag("chat-feed").performScrollToIndex(1)
        waitFor("A 120")
        val before = compose.onNodeWithText("A 120").fetchSemanticsNode().positionInRoot.y
        compose.runOnIdle {
            assertEquals(1, requests)
            older = false
            feed = ScreenFeed("A", messages("A", 0..119) + feed.messages, false)
        }
        compose.waitUntil(5_000) {
            compose.onNodeWithTag("chat-feed").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value() > 100f
        }
        waitFor("A 120")
        assertEquals(before, compose.onNodeWithText("A 120").fetchSemanticsNode().positionInRoot.y, 1f)
    }
}
