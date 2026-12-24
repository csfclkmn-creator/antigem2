// Adapted from Mangi-11/Eta 0fbbd4b, AgentAppRoot.kt (RootOpaqueSlideTransition),
// 2026-12-16, GPL-3.0. One opaque slide for every Settings entry.
package ai.antigem.ui.chat

import ai.antigem.ui.components.hiddenWhileOffscreen
import ai.antigem.ui.components.LocalChatOverlays
import ai.antigem.ui.drawer.HistoryPaneState
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.components.settingsMotion
import ai.antigem.ui.settings.components.settingsMotionEnabled
import android.os.Looper
import android.os.MessageQueue
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.roundToInt

internal class HistorySettingsSlide(
    val progress: State<Float>,
    val direction: Float,
    val covered: Boolean
)

/** The caller and cover read the same value, including during an interrupted exit. */
@Composable
internal fun historySettingsSlide(open: Boolean): HistorySettingsSlide? {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    if (!settingsMotionEnabled()) {
        return if (open) HistorySettingsSlide(remember { mutableStateOf(1f) }, direction, true) else null
    }
    val progress = remember { Animatable(if (open) 1f else 0f) }
    val closed by remember { derivedStateOf { progress.value == 0f && !progress.isRunning } }
    val covered by remember { derivedStateOf { progress.value == 1f && !progress.isRunning } }
    LaunchedEffect(open) {
        progress.animateTo(if (open) 1f else 0f, settingsMotion())
    }
    if (!open && closed) return null
    return HistorySettingsSlide(progress.asState(), direction, open && covered)
}

// As in miniapp_push_out / miniapp_pop_in, move the previous page by a quarter
// width. Use the Settings slide clock so even an interrupted push stays aligned.
internal fun Modifier.historyBehindSettings(slide: HistorySettingsSlide?, preview: () -> Float = { 0f }): Modifier {
    if (slide == null) return this
    return graphicsLayer {
        translationX = if (preview() != 0f) 0f else -slide.direction * size.width * .25f * slide.progress.value
    }.drawWithContent {
        if (!slide.covered || preview() != 0f) drawContent()
    }
}

// Schedule only the first screen of the menu, after the drawer has stopped
// moving. A tap never waits for this optimization to run.
@Composable
private fun prepareSettings(pane: HistoryPaneState): Boolean {
    var prepared by remember(pane) { mutableStateOf(false) }
    val window = LocalWindowInfo.current
    val overlays = LocalChatOverlays.current
    LaunchedEffect(pane, window, overlays) {
        snapshotFlow {
            window.isWindowFocused && overlays?.menu == null && (overlays?.sheets ?: 0) == 0 &&
                pane.open && pane.drawer.targetValue == DrawerValue.Open && !pane.drawer.isAnimationRunning &&
                !pane.history.list.isScrollInProgress
        }.collectLatest { idle ->
            if (!idle || prepared) return@collectLatest
            withFrameNanos { }
            suspendCancellableCoroutine<Unit> { continuation ->
                val queue = Looper.myQueue()
                val handler = MessageQueue.IdleHandler {
                    continuation.resume(Unit)
                    false
                }
                queue.addIdleHandler(handler)
                continuation.invokeOnCancellation { queue.removeIdleHandler(handler) }
            }
            prepared = true
        }
    }
    return prepared
}

@Composable
internal fun ChatSettingsOverlay(
    visible: Boolean,
    slide: HistorySettingsSlide?,
    pane: HistoryPaneState? = null,
    content: @Composable () -> Unit
) {
    if (slide == null && !(pane != null && pane.open && pane.search == null && prepareSettings(pane))) return

    // Premeasure in the same composition slot used for the slide. An unplaced
    // child neither draws nor participates in hit testing. Dim with a scrim
    // instead of alpha-compositing the full chat and its live glass.
    if (slide != null) {
        BackHandler(enabled = !visible) { }
        Spacer(Modifier.fillMaxSize().drawBehind {
            drawRect(Color.Black, alpha = .15f * slide.progress.value)
        }.pointerInput(Unit) { detectTapGestures { } })
    }
    Box(Modifier.fillMaxSize().hiddenWhileOffscreen(visible).layout { measurable, constraints ->
        val page = measurable.measure(constraints)
        layout(page.width, page.height) {
            if (slide != null) page.placeWithLayer(0, 0) {
                translationX = slide.direction * ((1f - slide.progress.value) * page.width).roundToInt()
            }
        }
    }) {
        CompositionLocalProvider(
            LocalSettingsPresented provides visible,
            LocalSettingsReady provides (visible && slide?.covered == true),
            content = content
        )
    }
}
