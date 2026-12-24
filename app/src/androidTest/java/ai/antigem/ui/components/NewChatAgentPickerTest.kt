package ai.antigem.ui.components

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ThinkingPreference
import ai.antigem.i18n.L
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class NewChatAgentPickerTest {
    @get:Rule val compose = createComposeRule()

    @Composable
    private fun ScaledChat(scale: Float, content: @Composable () -> Unit) {
        val density = Density(LocalDensity.current.density, fontScale = scale)
        CompositionLocalProvider(LocalDensity provides density) {
            MaterialTheme {
                ChatWindow(true, false, "test", AgentKind.CODEX) { content() }
            }
        }
    }

    @Test
    fun oneLineKeepsTheEditorMinimumAndThreeLinesEnableExpansion() {
        val draft = TextFieldState("Line 1")
        var scale by mutableStateOf(1f)
        compose.setContent {
            ScaledChat(scale) {
                ChatInputBar(
                    selectedModel = AiModel("test", "Test"), agent = AgentKind.CODEX,
                    quota = null, thinkingPreference = ThinkingPreference(), textFieldState = draft,
                    onOpenModelSelector = {}, onOpenThinkingSelector = {},
                    isStreaming = false, onSendMessage = {}, onStopStreaming = {},
                    modifier = Modifier.testTag("footer")
                )
            }
        }
        val expand = compose.onNodeWithContentDescription(L.components.chatInputBar.expandTheTextBox)
        val field = compose.onNode(hasSetTextAction())
        val footer = compose.onNodeWithTag("footer")
        for (factor in listOf(.75f, 1f, 1.3f)) {
            compose.runOnIdle { scale = factor }
            var sixLines = 0f
            for (lines in listOf(1, 2, 3, 6, 20)) {
                val text = (1..lines).joinToString("\n") { "Line $it" }
                compose.runOnIdle { draft.edit { replace(0, length, text) } }
                if (lines < 3) expand.assertDoesNotExist() else expand.assertIsDisplayed()
                val height = field.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.height
                when (lines) {
                    1 -> {
                        // The test footer has no accessories or system insets. It includes the 14 + 10 dp margins.
                        val total = footer.fetchSemanticsNode().boundsInRoot.height
                        assertTrue(total >= with(compose.density) { 144.dp.toPx() } - 3f)
                        assertTrue(height >= with(compose.density) { 56.dp.toPx() } - 1f)
                    }
                    6 -> sixLines = height
                    20 -> assertEquals(sixLines, height, 1f)
                }
                compose.onNodeWithContentDescription(L.common.send).assertIsDisplayed()
            }
        }
    }

    @Test
    fun selectionReplacesDraftOnlyAfterPickerCloses() {
        var agent by mutableStateOf(AgentKind.CODEX)
        val switches = mutableListOf<AgentKind>()
        compose.setContent {
            MaterialTheme {
                ChatWindow(visible = true, pageVisible = false, conversation = agent.name, agent = agent) {
                    val host = LocalChatOverlays.current
                    CompactAgentPicker(
                        selected = agent,
                        agents = listOf(AgentKind.CODEX, AgentKind.CLAUDE),
                        statusColors = emptyMap(), statusLabels = emptyMap(), teamsSelected = false,
                        onSelect = {
                            assertTrue(host?.menu == null)
                            switches.add(it)
                            agent = it
                        },
                        onNewJarvisChat = null, onOpenTeams = null, modifier = Modifier
                    )
                }
            }
        }
        compose.onNodeWithText(AgentKind.CODEX.label()).performClick()
        val option = compose.onNodeWithText(AgentKind.CLAUDE.label()).assertIsDisplayed()
        compose.mainClock.autoAdvance = false
        try {
            option.performClick()
            compose.runOnIdle { assertTrue(switches.isEmpty()) }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnIdle { assertEquals(listOf(AgentKind.CLAUDE), switches) }
        compose.onNodeWithText(AgentKind.CODEX.label()).assertDoesNotExist()
    }

    @Test
    fun newDraftKeepsPickerAndFooterStillWhileAgentControlsLoad() {
        var agent by mutableStateOf(AgentKind.CODEX)
        var ready by mutableStateOf(true)
        var mono by mutableStateOf(true)
        val heights = mutableListOf<Int>()
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, false, agent.name, agent) {
                    Column(Modifier.fillMaxSize()) {
                        androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                        ChatInputBar(
                            selectedModel = AiModel("test", "Test"), agent = agent,
                            quota = null, thinkingPreference = ThinkingPreference(),
                            textFieldState = rememberTextFieldState(),
                            onOpenModelSelector = {}, onOpenThinkingSelector = {},
                            isStreaming = false, onSendMessage = {}, onStopStreaming = {},
                            modifier = Modifier.onSizeChanged { heights.add(it.height) },
                            showControlChips = true,
                            accessories = {
                                AgentControls(picker = {
                                    AgentIconRow(
                                        listOf(AgentKind.CLAUDE, AgentKind.CODEX), agent, mono,
                                        Modifier.testTag("draft-picker"),
                                        onSelect = { ready = false; agent = it }
                                    )
                                }) {
                                    if (ready) AgentControlMenu(agent) {
                                        Toggle("Thinking", Icons.Outlined.Lightbulb, true) {}
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
        val picker = compose.onNodeWithTag("draft-picker")
        val bounds = picker.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val initialHeight = compose.runOnIdle { heights.last().also { heights.clear() } }
        for (next in listOf(AgentKind.CLAUDE, AgentKind.CODEX)) {
            compose.onNodeWithContentDescription(next.label()).performClick()
            compose.onNodeWithText("Thinking").assertDoesNotExist()
            assertEquals(bounds, picker.fetchSemanticsNode().boundsInRoot)
            compose.runOnIdle {
                assertEquals(next, agent)
                ready = true
                mono = false
            }
            compose.onNodeWithText("Thinking").assertIsDisplayed()
            assertEquals(bounds, picker.fetchSemanticsNode().boundsInRoot)
            compose.runOnIdle { assertTrue("Footer heights: $heights", heights.all { it == initialHeight }) }
        }
    }

    @Test
    fun expandedDraftRetainsSelectionAndSeparateStopWhileOffline() = exerciseOfflineDraft(1f)

    @Test
    fun expandedDraftWithLargeTextRetainsSelectionAndStop() = exerciseOfflineDraft(1.3f)

    private fun exerciseOfflineDraft(scale: Float) {
        val text = (1..20).joinToString("\n") { "Line $it" }
        val selection = TextRange(3, 14)
        val draft = TextFieldState(text, selection)
        var expanded by mutableStateOf(false)
        var online by mutableStateOf(false)
        var stops = 0
        val sent = mutableListOf<String>()
        compose.setContent {
            ScaledChat(scale) {
                ChatInputBar(
                    selectedModel = AiModel("test", "Test"), agent = AgentKind.CODEX,
                    quota = null, thinkingPreference = ThinkingPreference(), textFieldState = draft,
                    onOpenModelSelector = {}, onOpenThinkingSelector = {},
                    isStreaming = true, isOnline = online,
                    onSendMessage = { sent.add(it) }, onStopStreaming = { stops++ },
                    expanded = expanded, onExpandedChange = { expanded = it }
                )
            }
        }
        compose.onNodeWithContentDescription(L.components.chatInputBar.expandTheTextBox).performClick()
        compose.onNodeWithContentDescription(L.common.stop).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(L.common.send).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(L.components.chatInputBar.shrinkTheTextBox).performClick()
        compose.runOnIdle {
            assertEquals(1, stops)
            assertTrue(sent.isEmpty())
            assertEquals(text, draft.text.toString())
            assertEquals(selection, draft.selection)
            online = true
        }
        compose.onNodeWithContentDescription(L.common.send).performClick()
        compose.runOnIdle { assertEquals(listOf(text), sent) }
    }

    @Test
    fun chipsChangeTheSameControlsWithoutOpeningSlidersOrResizingTheEditor() {
        var show by mutableStateOf(false)
        var plan by mutableStateOf(false)
        var effort by mutableStateOf("Low")
        compose.setContent {
            ScaledChat(1f) {
                Column(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    CompositionLocalProvider(LocalShowControlChips provides show) {
                        AgentControlMenu(AgentKind.CODEX) {
                            Toggle("Plan", Icons.Outlined.Lightbulb, plan) { plan = it }
                            Choice("Reasoning", Icons.Outlined.Lightbulb, effort, Color.Gray,
                                options = listOf("Low", "High"), selected = effort, label = { it },
                                effortChip = true) { effort = it }
                        }
                    }
                    ChatInputBar(
                        selectedModel = AiModel("test", "Test"), agent = AgentKind.CODEX,
                        quota = null, thinkingPreference = ThinkingPreference(), textFieldState = rememberTextFieldState(),
                        onOpenModelSelector = {}, onOpenThinkingSelector = {}, isStreaming = false,
                        onSendMessage = {}, onStopStreaming = {}
                    )
                }
            }
        }
        val field = compose.onNode(hasSetTextAction())
        val original = field.fetchSemanticsNode().boundsInRoot
        compose.onNodeWithText("Plan").assertDoesNotExist()
        compose.runOnIdle { show = true }
        compose.onNodeWithContentDescription("Plan").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(plan) }
        compose.onNodeWithText("Reasoning · Low").performClick()
        compose.onNodeWithText("High").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals("High", effort) }
        compose.onNodeWithText("Reasoning · High").assertIsDisplayed()
        assertEquals(original, field.fetchSemanticsNode().boundsInRoot)
        compose.runOnIdle { show = false }
        compose.onNodeWithText("Plan").assertDoesNotExist()
        compose.onNodeWithContentDescription("${AgentKind.CODEX.label()} · ${L.common.options}").performClick()
        compose.onNodeWithText("High").assertIsDisplayed()
    }

    @Test
    fun controlsStayInComposerAcrossStartupAndPickerChanges() = exerciseStartup(1f)

    @Test
    fun largeTextKeepsTheFreshPickerClearOfStartupNotices() = exerciseStartup(1.3f)

    private fun exerciseStartup(scale: Float) {
        var notice by mutableStateOf("")
        var freshChat by mutableStateOf(true)
        var plan by mutableStateOf(false)
        var reasoning by mutableStateOf("Low")
        var selections = 0
        compose.setContent {
            ScaledChat(scale) {
                Column(Modifier.fillMaxSize()) {
                    Text(
                        if (notice.isEmpty()) "New chat" else notice.repeat(60),
                        Modifier.weight(1f).verticalScroll(rememberScrollState())
                    )
                    if (notice.isNotEmpty()) Text(notice)
                    val selector: @Composable () -> Unit = {
                        AgentPicker(
                            selected = AgentKind.CODEX,
                            agents = listOf(AgentKind.CODEX, AgentKind.CLAUDE),
                            onSelect = {},
                            modifier = Modifier.testTag("agent-picker")
                        )
                    }
                    AgentControls(picker = if (freshChat) selector else null) {
                        AgentControlMenu(AgentKind.CODEX) {
                            Toggle("Plan", Icons.Outlined.Lightbulb, plan) { plan = it }
                            Choice(
                                "Reasoning", Icons.Outlined.Lightbulb, reasoning, Color.Gray,
                                options = listOf("Low", "High"), selected = reasoning, label = { it }
                            ) { reasoning = it }
                            Action("Details", Icons.Outlined.Lightbulb) { selections++ }
                        }
                    }
                    ChatInputBar(
                        selectedModel = AiModel("test", "Test"),
                        agent = AgentKind.CODEX,
                        quota = null,
                        thinkingPreference = ThinkingPreference(),
                        textFieldState = rememberTextFieldState(),
                        onOpenModelSelector = {},
                        onOpenThinkingSelector = {},
                        isStreaming = false,
                        isOnline = notice.isEmpty(),
                        onSendMessage = {},
                        onStopStreaming = {}
                    )
                }
            }
        }
        val picker = compose.onNodeWithTag("agent-picker")
        val controls = compose.onNodeWithContentDescription("${AgentKind.CODEX.label()} · ${L.common.options}")
        val initial = picker.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val button = controls.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val editor = compose.onNode(hasSetTextAction())
        val draft = editor.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(initial.bottom <= draft.top)
        assertTrue(draft.bottom <= button.top)
        compose.onNodeWithText("Plan").assertDoesNotExist()
        for (message in listOf("Starting…", "Offline\nTap to retry", "")) {
            compose.runOnIdle { notice = message }
            assertEquals(initial, picker.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
            assertEquals(button, controls.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
            assertEquals(draft, editor.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        }
        compose.runOnIdle { freshChat = false }
        picker.assertDoesNotExist()
        assertEquals(button, controls.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
        controls.performClick()
        compose.onNodeWithText("Plan").assertIsDisplayed().performClick()
        compose.runOnIdle { assertTrue(plan) }
        compose.onNodeWithText("Reasoning").performClick()
        compose.onNodeWithText("Details").assertDoesNotExist()
        compose.onNodeWithText("High").assertIsDisplayed()
        compose.onNodeWithContentDescription(L.common.back).performClick()
        compose.runOnIdle { assertEquals("Low", reasoning) }
        compose.onNodeWithText("Reasoning").performClick()
        compose.onNodeWithText("High").performClick()
        compose.runOnIdle { assertEquals("High", reasoning) }
        controls.performClick()
        compose.onNodeWithText("Details").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, selections) }
        compose.onNodeWithText("Details").assertDoesNotExist()
        assertEquals(draft, editor.assertIsDisplayed().fetchSemanticsNode().boundsInRoot)
    }
}
