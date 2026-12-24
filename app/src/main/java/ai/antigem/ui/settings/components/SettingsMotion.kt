// Based on Mangi-11/Eta 0fbbd4b, AgentAppRoot.kt, RootOpaqueSlideTransition (GPL-3.0).
package ai.antigem.ui.settings.components

import ai.antigem.ui.settings.navigation.SettingsVisit
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

@Composable
internal fun settingsMotionEnabled(): Boolean =
    (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) > 0f

// Adapted from miuix-nav 0.9.5-rc06 NavSettleEasing.kt and NavDriver.kt.
// Copyright 2026 compose-miuix-ui contributors, Apache-2.0. Keep the existing navigation owner.
private val pageEasing = run {
    val frequency = 2 * PI / .8
    val decay = .95 * frequency
    val damped = sqrt(frequency * frequency - decay * decay)
    Easing { time ->
        val angle = damped * time
        (1.0 - exp(-decay * time) * (cos(angle) + decay / damped * sin(angle))).toFloat()
    }
}

internal fun settingsMotion() = tween<Float>(durationMillis = 500, easing = pageEasing)

private class PagePair(val base: SettingsVisit, val cover: SettingsVisit, initial: Float) {
    val progress = Animatable(initial).apply { updateBounds(0f, 1f) }
}

/** One pair at most. Reversal reuses both keyed pages and the same animation value. */
@Composable
internal fun SettingsPages(
    current: SettingsVisit,
    content: @Composable (SettingsVisit, Boolean) -> Unit
) {
    val animate = settingsMotionEnabled()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    var last by remember { mutableStateOf(current) }
    var running by remember { mutableStateOf<PagePair?>(null) }
    val pair = when {
        !animate -> null
        running?.let { current == it.base || current == it.cover } == true -> running
        current == last -> null
        current.id > last.id -> PagePair(last, current, 0f)
        else -> PagePair(current, last, 1f)
    }
    SideEffect {
        last = current
        running = pair
    }
    LaunchedEffect(pair, current) {
        if (pair != null) {
            pair.progress.animateTo(if (current == pair.cover) 1f else 0f, settingsMotion())
            if (running === pair) running = null
        }
    }
    val pages = if (pair == null) listOf(current) else listOf(pair.base, pair.cover)
    for (page in pages) key(page.id) {
        val behind = page == pair?.base
        Box(Modifier.fillMaxSize().graphicsLayer {
            val fraction = pair?.progress?.value ?: 1f
            val shift = if (behind) -.25f * fraction else 1f - fraction
            translationX = (direction * shift * size.width).roundToInt().toFloat()
            clip = true
        }.drawWithContent {
            drawContent()
            if (behind && pair != null) drawRect(Color.Black, alpha = .15f * pair.progress.value)
        }) {
            content(page, pair == null)
        }
    }
}
