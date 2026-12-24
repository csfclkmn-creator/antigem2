// Page capture and thin glass adapted from Mangi-11/Eta 0fbbd4b,
// GlassBackdrop.kt and chat/AgentChatInputBar.kt (GPL-3.0).
package ai.antigem.ui.onboarding

import ai.antigem.theme.ModernUi
import ai.antigem.ui.components.ChatBackdrop
import ai.antigem.ui.components.capturePage
import ai.antigem.ui.components.uiGlassPanel
import ai.antigem.ui.components.rememberPane
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

internal val SetupShape = RoundedCornerShape(22.dp)

// Only controls above the page can sample it. Use the same thin glass as the
// chat composer, with the theme's solid container for controls in the capture.
private val LocalSetupActionPage = compositionLocalOf<ChatBackdrop?> { null }

@Composable
internal fun Modifier.setupGlass(radius: Int, source: ChatBackdrop? = LocalSetupActionPage.current): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    if (source != null) return uiGlassPanel(source, shape).clip(shape)
    val colors = MaterialTheme.colorScheme
    return clip(shape).background(colors.surfaceContainer)
        .border(.5.dp, colors.outline.copy(alpha = .5f), shape)
}

@Composable
private fun SetupActions(page: ChatBackdrop?, bottom: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalSetupActionPage provides page) {
        Column(
            Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp), content = bottom
        )
    }
}

/** Only the scrolling body is sampled. Scaffold measures the actions, including wrapped
 * labels, so the last item can always scroll entirely above the floating controls. */
@Composable
internal fun SetupBody(
    modifier: Modifier = Modifier,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    centerContent: Boolean = false,
    top: (@Composable (ChatBackdrop?) -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val inline = maxHeight < 380.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
        val surface = MaterialTheme.colorScheme.surface
        val fade = remember(surface) {
            Brush.verticalGradient(
                0f to Color.Transparent, .26f to surface.copy(alpha = .86f),
                .55f to surface.copy(alpha = .98f), 1f to surface
            )
        }
        val needsPage = top != null || (!inline && bottom != null)
        val page = if (needsPage && ModernUi.effects && ModernUi.effectsAvailable(LocalView.current)) {
            rememberPane(surface)
        } else null

        Scaffold(
            modifier = Modifier.widthIn(max = SetupMaxWidth).fillMaxSize(),
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { top?.invoke(page) },
            bottomBar = {
                if (!inline && bottom != null) {
                    Box(
                        Modifier.fillMaxWidth().background(fade)
                            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 14.dp)
                    ) {
                        SetupActions(page, bottom)
                    }
                }
            }
        ) { insets ->
            Column(
                Modifier.fillMaxSize().capturePage(page).background(surface)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = insets.calculateTopPadding() + 12.dp, bottom = insets.calculateBottomPadding() + 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (centerContent) Arrangement.Center else Arrangement.Top
            ) {
                content()
                if (inline && bottom != null) {
                    Spacer(Modifier.height(20.dp))
                    SetupActions(null, bottom)
                }
            }
        }
    }
}
