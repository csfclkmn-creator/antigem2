package ai.antigem.ui.navigation

import ai.antigem.AppViewMode
import androidx.activity.BackEventCompat
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect

/** Draw only retained content. A gesture never mounts an editor, selects a chat or unlocks Space. */
internal class BackPreview {
    private var owner by mutableLongStateOf(-1L)
    private var amount by mutableFloatStateOf(0f)
    fun offset(id: Long) = if (id == owner) amount else 0f

    suspend fun track(events: Flow<BackEventCompat>, history: WindowHistory, id: Long, allowed: Boolean = true) {
        val target = history.caller
        val canReveal = allowed && target != null && target.pane != AppViewMode.PRIVATE_SPACE &&
            history.pane != AppViewMode.PRIVATE_SPACE &&
            (target.isSettings || history.top.isSettings || target.pane != history.pane)
        try {
            events.collect { event ->
                if (canReveal && history.top.id == id) {
                    owner = id
                    amount = event.progress.coerceIn(0f, 1f) * if (event.swipeEdge == BackEventCompat.EDGE_LEFT) .25f else -.25f
                }
            }
        } finally {
            if (owner == id) {
                amount = 0f
                owner = -1L
            }
        }
    }
}

/** Keep each pane's existing offscreen placement. When the caller draws later in the
 * composition, clip it to the revealed edge so it cannot paint over the moving page. */
@Composable
internal fun Modifier.paneLayer(nav: WindowNavigation, mode: AppViewMode): Modifier {
    // Chat moves its history and content together inside ChatWindow.
    val slide = LocalDrawerSlide.current.takeUnless { mode == AppViewMode.CHAT }
    return graphicsLayer {
        val top = nav.history.top
        val amount = nav.preview.offset(top.id)
        val current = top.pane == mode
        val caller = amount != 0f && nav.history.caller?.pane == mode
        alpha = if (current || caller) 1f else 0f
        translationX = when {
            current && slide != null && amount == 0f -> -slide.direction * size.width * .25f * slide.progress.value
            current && !top.isSettings -> size.width * amount
            current || caller -> 0f
            mode == AppViewMode.CHAT -> -20000f
            else -> 20000f
        }
    }.drawWithContent {
        if (nav.pane == mode) {
            if (slide?.covered != true || nav.preview.offset(nav.visitId) != 0f) drawContent()
        }
        else if (nav.history.caller?.pane == mode) {
            val part = nav.preview.offset(nav.visitId)
            if (part > 0f) clipRect(right = size.width * part) { this@drawWithContent.drawContent() }
            if (part < 0f) clipRect(left = size.width * (1f + part)) { this@drawWithContent.drawContent() }
        }
    }

}

internal fun Modifier.settingsLayer(nav: WindowNavigation, session: WindowVisit?): Modifier =
    graphicsLayer {
        translationX = if (session?.id == nav.visitId) nav.preview.offset(nav.visitId) * size.width else 0f
    }.drawWithContent {
        if (session == null || session.id == nav.visitId) drawContent()
        else if (session.id == nav.history.caller?.id) {
            val part = nav.preview.offset(nav.visitId)
            if (part > 0f) clipRect(right = size.width * part) { this@drawWithContent.drawContent() }
            if (part < 0f) clipRect(left = size.width * (1f + part)) { this@drawWithContent.drawContent() }
        }
    }
