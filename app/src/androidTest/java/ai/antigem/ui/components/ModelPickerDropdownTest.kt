package ai.antigem.ui.components

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.QuotaWindowUi
import ai.antigem.domain.model.ThinkingPreference
import ai.antigem.i18n.L
import ai.antigem.ui.models.ModelPickerDropdown
import ai.antigem.ui.models.ModelPickerPanel
import ai.antigem.ui.models.ModelResults
import ai.antigem.ui.models.ModelUsage
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextRange
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ModelPickerDropdownTest {
    @get:Rule val compose = createComposeRule()

    @Test fun eightModelsRestoreSelectionAfterOutsideDismissal() = exercisePicker(8, dismissOutside = true)
    @Test fun nineModelsUseSearchAndRestoreFocus() = exercisePicker(9)
    @Test fun longListStartsNearCurrentChoiceAndKeepsSearchPinned() = exercisePicker(100)

    @Test fun searchStaysSeparateFromTheDraftAndSelectionClosesOnce() {
        exercisePicker(100, ModelUsage("Plan", listOf(
            QuotaWindowUi("5h", .74f, countdown = "2h"),
            QuotaWindowUi("7d", .26f, countdown = "4d")
        )))
    }

    private fun exercisePicker(count: Int, usage: ModelUsage? = null, dismissOutside: Boolean = false) {
        val draft = TextFieldState("Sample draft")
        val choices = List(count) { "Model $it" }
        val current = choices[if (count == 100) 70 else count - 2]
        val picks = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                ChatWindow(true, true, "choices", AgentKind.CODEX) {
                    var open by remember { mutableStateOf(false) }
                    ChatInputBar(
                        selectedModel = AiModel("current", current), agent = AgentKind.CODEX,
                        quota = null, thinkingPreference = ThinkingPreference(), textFieldState = draft,
                        onOpenModelSelector = { open = true }, onOpenThinkingSelector = {},
                        isStreaming = false, onSendMessage = {}, onStopStreaming = {},
                        pickerVisible = open, modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding()
                    )
                    ModelPickerDropdown(open, current, { open = false }, modelCount = count) { dismiss ->
                        val search = rememberTextFieldState()
                        val query = search.text.toString()
                        val results = choices.filter { it.contains(query) }
                        ModelPickerPanel(AgentKind.CODEX, search, detail = null, hint = "Find a model") {
                            ModelResults(results.indexOf(current), query, "", null, usage) {
                                items(results, key = { it }) { label ->
                                    TextButton(
                                        onClick = { picks.add(label); dismiss() },
                                        modifier = Modifier.fillMaxWidth().semantics { selected = label == current }
                                    ) { Text(label) }
                                }
                            }
                        }
                    }
                }
            }
        }
        val editor = compose.onNode(hasSetTextAction())
        editor.performSemanticsAction(SemanticsActions.RequestFocus)
        editor.assertIsFocused()
        editor.performTextInputSelection(TextRange(0, 6))
        compose.onNodeWithContentDescription("$current, ${L.components.chatInputBar.switchModel}").performClick()
        compose.onNodeWithText(L.common.thinking).assertDoesNotExist()
        if (usage == null) {
            compose.onNode(hasText(current) and isSelected()).assertIsDisplayed()
        } else {
            // On short screens the usage summary scrolls with the list and takes priority.
            compose.onNodeWithText(L.components.a11y.quotaLeft("74%"), useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText(L.components.a11y.quotaLeft("26%"), useUnmergedTree = true).assertIsDisplayed()
        }
        val search = compose.onNodeWithContentDescription("Find a model").assertIsDisplayed()
        val top = search.fetchSemanticsNode().boundsInRoot.top
        val results = compose.onNode(hasScrollToIndexAction())
        results.performScrollToIndex(0)
        assertEquals(top, search.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        search.performTextInput((count - 1).toString())
        compose.onNodeWithText("Model 0").assertDoesNotExist()
        results.performScrollToNode(hasText(choices.last()))
        val result = compose.onNodeWithText(choices.last()).assertIsDisplayed()
        if (dismissOutside) {
            compose.onRoot().performTouchInput { click(center.copy(y = top / 2)) }
        } else {
            result.performTouchInput { click() }
        }
        search.assertDoesNotExist()
        editor.assertIsFocused()
        compose.runOnIdle {
            assertEquals(if (dismissOutside) emptyList() else listOf(choices.last()), picks)
            assertEquals("Sample draft", draft.text.toString())
            assertEquals(TextRange(0, 6), draft.selection)
        }
        editor.performTextInput("New")
        compose.runOnIdle { assertEquals("New draft", draft.text.toString()) }
    }
}
