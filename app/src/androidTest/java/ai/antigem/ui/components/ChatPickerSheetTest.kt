package ai.antigem.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatPickerSheetTest {
    @get:Rule val compose = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun longSheetScrollsToTheLastProjectAndAcceptsOneTouch() {
        var open by mutableStateOf(true)
        val picks = mutableListOf<Int>()
        compose.setContent {
            MaterialTheme {
                if (open) ChatPickerSheet(onDismissRequest = { open = false }) {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).testTag("projects")) {
                        items(80) { index ->
                            ProjectChoiceRow("Workspace $index", Icons.Outlined.Folder, isSelected = index == 0) {
                                picks.add(index)
                                open = false
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Workspace 0").assertIsDisplayed()
        val projects = compose.onNodeWithTag("projects")
        projects.performScrollToIndex(79)
        compose.onNodeWithText("Workspace 79").assertIsDisplayed().performTouchInput { click() }
        projects.assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(79), picks) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun shortSheetShowsItsOptionAndReceivesATouch() {
        var selected = false
        compose.setContent {
            MaterialTheme {
                ChatPickerSheet(onDismissRequest = {}) {
                    Text(
                        "First model",
                        Modifier.fillMaxWidth().clickable { selected = true }.padding(16.dp)
                    )
                }
            }
        }

        // A clip above the sheet's drag offset leaves short content entirely outside the clip.
        // A semantics-only click can still succeed even when the user sees an empty rectangle.
        compose.onNodeWithText("First model").assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle { assertTrue(selected) }
    }
}
