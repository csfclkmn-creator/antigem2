package ai.antigem.ui.settings.search

import androidx.compose.material3.MaterialTheme
import ai.antigem.i18n.L
import android.widget.Toast
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import ai.antigem.ui.settings.components.LocalSearchInset
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SettingsSection
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.dp
import ai.antigem.ui.components.talkBackFocusMark

/*
 * Settings search, the part the pages use.
 *
 * A row is found by search when it has `Modifier.searchableSetting(…)` or sits in `SearchableSetting(…) { … }`:
 *
 *     SettingSwitchRow(title = L.x.lockThePills, …, modifier = Modifier.searchableSetting(SettingsSection.APPEARANCE, L.x.lockThePills))
 *     SearchableSetting(SettingsSection.NOTIFICATIONS, L.x.vibrate, hint = L.x.vibrateHint, keywords = "buzz haptic") { VibrateRow(…) }
 *
 * The generateSettingsIndex build task reads these calls from the sources and writes the search index
 * (GeneratedSettingsIndex), so the arguments must be plain: `SettingsSection.X`, `L.a.b.c` texts (no function texts
 * with {placeholders}), string literals. Named arguments: hint, keywords, page (a sub-page: ClaudeSettingsPage /
 * OpenCodeSettingsPage / CodexSettingsPage / DshSettingsPage name), jarvis (the Jarvis setting key whose value search
 * shows, a switch for true/false ones). At run time the call only makes the row the target of a search result:
 * the page scrolls to it and it flashes.
 *
 * Dynamic rows use `Modifier.searchTarget(section, title, entity)`: the same
 * scroll and flash, nothing for the index.
 */

/** This row in the search index (read at build time) and the target of its search result. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.searchableSetting(
    section: SettingsSection,
    title: String,
    hint: String? = null,
    keywords: String? = null,
    page: String? = null,
    jarvis: String? = null,
): Modifier = searchTarget(section, title, page = page, keywords = keywords)

/** [content] (a row that takes no modifier) in the search index, like [searchableSetting]. */
@Suppress("UNUSED_PARAMETER")
@Composable
fun SearchableSetting(
    section: SettingsSection,
    title: String,
    hint: String? = null,
    keywords: String? = null,
    page: String? = null,
    jarvis: String? = null,
    content: @Composable () -> Unit,
) {
    Box(Modifier.searchTarget(section, title, page = page, keywords = keywords)) { content() }
}

/** A lazy owner resolves the stable key first. Only its mounted, placed control
 * on this agent page can receive focus or consume the request. */
fun Modifier.searchTarget(section: SettingsSection, title: String, entity: String? = null, page: String? = null, keywords: String? = null): Modifier = composed {
    val nav = LocalSettingsSearchNav.current
    val t = nav?.target
    if (nav == null || t == null || t.section != section || t.page != page ||
        (if (entity != null) t.id != entity else t.id.startsWith("lang:") || t.id.startsWith("mcp:") || !t.matches(title, keywords))
    ) return@composed Modifier

    val requester = remember { BringIntoViewRequester() }
    val focus = remember { FocusRequester() }
    val flash = remember(t.token) { Animatable(0f) }
    var height by remember(t.token) { mutableStateOf(0) }
    val speak = ai.antigem.ui.components.rememberTalkBackOn()
    val view = androidx.compose.ui.platform.LocalView.current
    val inset = LocalSearchInset.current
    val gap = with(LocalDensity.current) { 12.dp.toPx() }
    val accent = MaterialTheme.colorScheme.primary
    if (LocalSettingsReady.current && height > 0) LaunchedEffect(t) {
        androidx.compose.runtime.withFrameNanos { }
        if (nav.target != t) return@LaunchedEffect
        // Focus a descendant when it has a keyboard action. A static card may only have semantics.
        if (!speak) focus.requestFocus()
        requester.bringIntoView(Rect(0f, -inset() - gap, 1f, minOf(height.toFloat(), view.height * .45f) + gap))
        androidx.compose.runtime.withFrameNanos { }
        if (nav.target != t) return@LaunchedEffect
        if (speak) {
            @Suppress("DEPRECATION")
            if (!ai.antigem.ui.components.moveTalkBackFocus(view, SettingsSearchNav.TARGET_MARK))
                view.announceForAccessibility(title)
        }
        t.dependency?.let { Toast.makeText(view.context, L.settings.targets.requires(it), Toast.LENGTH_SHORT).show() }
        flash.animateTo(1f, tween(220))
        flash.animateTo(0f, tween(380))
        nav.consume(t.token)
    }
    Modifier.onGloballyPositioned { height = it.size.height }
        .focusRequester(focus).bringIntoViewRequester(requester)
        .talkBackFocusMark(SettingsSearchNav.TARGET_MARK)
        .drawWithContent {
            drawContent()
            if (flash.value > 0f) drawRoundRect(
                accent.copy(alpha = .22f * flash.value), cornerRadius = CornerRadius(14.dp.toPx())
            )
        }
}
