package ai.antigem.ui.chat

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ThinkingPreference
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.GeminiTheme
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalChatType
import ai.antigem.theme.ModernUi
import ai.antigem.ui.agents.AgentStatusEntry
import ai.antigem.ui.components.*
import ai.antigem.ui.drawer.ClaudeDrawerActions
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** A fixed answer using the app's parser and layout. No provider, live transcripts or sends. */
class ChatComparisonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun lightChat() = compare(dark = false)
    @Test fun darkChat() = compare(dark = true)

    @SdkSuppress(minSdkVersion = 26)
    @Test fun basicHeaderHidesUnderlappingTextThroughTheLastProjectLine() {
        var height by mutableStateOf(60.dp)
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme(surface = Color.Black)) {
                Box(Modifier.size(160.dp).background(Color.White).testTag("underlay")) {
                    ChatHeaderBand { Spacer(Modifier.fillMaxWidth().height(height)) }
                }
            }
        }
        for (bar in listOf(60.dp, 88.dp)) {
            compose.runOnIdle { height = bar }
            val pixels = compose.onNodeWithTag("underlay").captureToImage().toPixelMap()
            val x = pixels.width / 2
            val last = with(compose.density) { bar.roundToPx() } - 1
            assertEquals(Color.Black, pixels[x, last])
            assertEquals(Color.White, pixels[x, pixels.height - 1])
            assertTrue((last + 1 until pixels.height).any { pixels[x, it].red in 0.1f..0.9f })
        }
    }

    private fun compare(dark: Boolean) {
        val text = InstrumentationRegistry.getInstrumentation().context.assets
            .open("eta-comparison.md").bufferedReader().use { it.readText() }
        val message = ChatMessage("night-train", "eta-fixture", MessageRole.ASSISTANT, text)
        val parsed = ChatFeedCache.getOrParse(message)
        assertSame(parsed, ChatFeedCache.getOrParse(message.copy()))
        val rows = parsed.filterIsInstance<ChatFeedItem.AssistantBlock>()
        assertEquals((1..6).toList(), rows.mapNotNull { (it.block as? MarkdownBlock.Header)?.level })
        assertEquals(40, rows.count { it.block is MarkdownBlock.Numbered })
        assertEquals(rows.size, rows.distinctBy { it.key }.size)
        val draft = TextFieldState("Which stop comes next?")
        var live = false
        var scene: ChatBackdrop? = null
        var newChats = 0
        compose.setContent {
            GeminiTheme(darkTheme = dark) {
                EtaSurface(LocalChatScheme.current) {
                    ChatWindow(true, true, message.conversationId, AgentKind.CODEX) {
                        val page = LocalChatPage.current
                        val overlay = LocalChatScene.current
                        val supported = ModernUi.effects && ModernUi.effectsAvailable(LocalView.current)
                        SideEffect {
                            assertEquals(supported, page != null)
                            live = page != null
                            scene = overlay
                        }
                        val list = rememberLazyListState()
                        ChatFrame(
                            expanded = false, listState = list,
                            header = {
                                Box(Modifier.testTag("header")) {
                                    ChatHeaderBand { backdrop ->
                                        ChatHeader(
                                            title = "Night train", project = "Timetable", canChooseProject = false,
                                            pinTarget = null, menuTarget = null,
                                            agents = listOf(AgentStatusEntry(AgentKind.CODEX, "Ready", CodexAccent)),
                                            showStatus = true, awakeReasons = null, shortcuts = listOf("more"),
                                            floating = false, telemetry = false, drawerOpen = false, showMenuTip = false,
                                            onBack = null, onHistory = {}, onProject = {}, onLogs = {},
                                            onNewChat = { newChats++ }, onShortcut = {},
                                            drawerActions = ClaudeDrawerActions({ emptyList() }, { _, _ -> }, { _, _ -> }),
                                            onFork = {}, onDelete = {}, backdrop = backdrop
                                        )
                                    }
                                }
                            },
                            footer = {
                                AgentControlMenu(AgentKind.CODEX) {}
                                ChatInputBar(
                                    AiModel("fixture", "Timetable"), agent = AgentKind.CODEX, quota = null,
                                    thinkingPreference = ThinkingPreference(), textFieldState = draft,
                                    onOpenModelSelector = {}, onOpenThinkingSelector = {}, isStreaming = false,
                                    onSendMessage = { error("Unexpected send") }, onStopStreaming = {},
                                    modifier = Modifier.testTag("footer")
                                )
                            },
                            suggestions = {}
                        ) { viewport ->
                            CompositionLocalProvider(LocalChatType provides ChatType.answer) {
                                LazyColumn(
                                    modifier = viewport.listModifier().fillMaxSize().testTag("feed"),
                                    state = list, contentPadding = viewport.contentPadding
                                ) {
                                    itemsIndexed(rows, key = { _, row -> row.key }) { i, row ->
                                        Box(Modifier.fillMaxWidth().testTag("row-$i")
                                            .answerMargins(row, rows.getOrNull(i - 1), rows.getOrNull(i + 1))) {
                                            MarkdownBlockView(row.block)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        fun bounds(tag: String) = compose.onNodeWithTag(tag).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(bounds("row-0").top >= bounds("header").bottom)
        compose.runOnIdle { assertNull(scene) }
        val prefix = (if (dark) "dark" else "light") + (if (live) "-glass" else "-basic")
        capture("$prefix-start")
        val feed = compose.onNodeWithTag("feed")
        val signal = rows.indexOfFirst { (it.block as? MarkdownBlock.Numbered)?.text?.contains("09 · North") == true }
        assertTrue(signal >= 0)
        feed.performScrollToIndex(signal)
        assertTrue(bounds("row-$signal").top >= bounds("header").bottom)
        capture("$prefix-signals")
        compose.onNodeWithContentDescription(L.chat.screen.chatMenu).performClick()
        val action = compose.onNodeWithText(L.chat.screen.newChat).assertIsDisplayed()
        compose.runOnIdle { assertEquals(live, scene != null) }
        capture("$prefix-menu")
        action.performClick()
        action.assertDoesNotExist()
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle {
            assertNull("Overlay capture survived the idle timeout", scene)
            assertEquals(1, newChats)
            assertEquals("Which stop comes next?", draft.text.toString())
        }
        feed.performScrollToIndex(rows.lastIndex)
        assertTrue(bounds("row-${rows.lastIndex}").bottom <= bounds("footer").top)
        capture("$prefix-end")
    }

    // Only the synthetic Compose root. Never capture the device display or another app.
    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("etaCaptures") != "true") return
        if (Build.VERSION.SDK_INT < 26) return
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val dir = File(cache, "eta-comparison").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
