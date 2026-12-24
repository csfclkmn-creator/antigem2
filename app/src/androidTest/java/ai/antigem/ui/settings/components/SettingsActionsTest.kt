package ai.antigem.ui.settings.components

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsActionsTest {
    @get:Rule val compose = createComposeRule()

    private fun showActions(first: String, second: String, fontScale: Float) {
        compose.setContent {
            val density = Density(LocalDensity.current.density, fontScale = fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                MaterialTheme {
                    // A 360 dp phone with page and card padding on both sides.
                    SettingsActions(Modifier.width(296.dp)) {
                        Button(onClick = {}) { Text(first) }
                        OutlinedButton(onClick = {}) { Text(second) }
                    }
                }
            }
        }
    }

    private fun bounds(label: String) =
        compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

    @Test fun longAccessibilityActionsWrapAsWholeButtons() {
        val open = "Открыть спец. возможности"
        val enable = "Включить через ADB"
        showActions(open, enable, fontScale = 1.3f)
        val first = bounds(open)
        val second = bounds(enable)
        assertTrue(second.top >= first.bottom)
        assertTrue(second.width > second.height)
    }

    @Test fun shortActionsShareOneLine() {
        showActions("Edit", "Save", fontScale = 1f)
        val first = bounds("Edit")
        val second = bounds("Save")
        assertTrue(first.top < second.bottom && second.top < first.bottom)
        assertTrue(first.right <= second.left || second.right <= first.left)
    }
}
