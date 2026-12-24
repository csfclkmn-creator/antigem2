package ai.antigem.ui.components

import ai.antigem.domain.model.AgentKind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatMenuResizeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun bottomMenuTracksResizeAndReopenWithStaleWindowMetrics() {
        var landscape by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    val long = minOf(maxWidth, maxHeight)
                    val short = long * .72f
                    val platform = LocalWindowInfo.current
                    // Simulate the previous orientation still being reported by WindowInfo.
                    val pixels = with(LocalDensity.current) { long.roundToPx() }
                    val stale = remember(platform, landscape, pixels) {
                        object : WindowInfo by platform {
                            override val containerSize = if (landscape) IntSize(pixels / 2, pixels)
                                else IntSize(pixels, pixels / 2)
                        }
                    }
                    val pane = if (landscape) Modifier.size(long, short) else Modifier.size(short, long)
                    Box(pane.testTag("pane")) {
                        CompositionLocalProvider(LocalWindowInfo provides stale) {
                            ChatWindow(true, false, "resize", AgentKind.CODEX) {
                                val anchor = rememberChatAnchor()
                                var open by remember(anchor) { mutableStateOf(false) }
                                Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).size(44.dp)
                                    .chatAnchor(anchor).testTag("trigger").clickable { open = true })
                                ChatDropdownMenu(anchor, open, { open = false }, maxWidth = 144.dp) {
                                    Box(Modifier.fillMaxWidth().height(80.dp).testTag("panel").clickable { open = false })
                                }
                            }
                        }
                    }
                }
            }
        }
        fun assertAtButton() {
            val pane = compose.onNodeWithTag("pane").fetchSemanticsNode().boundsInRoot
            val panel = compose.onNodeWithTag("panel").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val tolerance = with(compose.density) { 36.dp.toPx() }
            assertTrue(pane.right - panel.right in 0f..tolerance)
            assertTrue(pane.bottom - panel.bottom in 0f..tolerance)
        }
        compose.onNodeWithTag("trigger").performClick()
        assertAtButton()
        compose.runOnIdle { landscape = true }
        assertAtButton()
        compose.onNodeWithTag("panel").performClick()
        compose.onNodeWithTag("trigger").performClick()
        assertAtButton()
        compose.runOnIdle { landscape = false }
        assertAtButton()
        compose.onNodeWithTag("panel").performClick()
        compose.onNodeWithTag("trigger").performClick()
        assertAtButton()
    }
}
