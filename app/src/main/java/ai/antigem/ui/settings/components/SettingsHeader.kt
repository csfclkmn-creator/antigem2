// Adapted from Mangi-11/Eta 0fbbd4b, AdaptiveTopAppBar.kt and TopBarButtons.kt, GPL-3.0.
package ai.antigem.ui.settings.components

import ai.antigem.i18n.L
import ai.antigem.theme.GlassStrength
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.adjustBlur
import ai.antigem.ui.components.*
import ai.antigem.ui.settings.search.SettingsSearchNav
import ai.antigem.ui.settings.search.LocalSettingsSearchNav
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun SettingsHeader(
    title: String,
    wide: Boolean,
    behavior: ScrollBehavior,
    scrolled: Boolean,
    live: Boolean,
    page: ChatBackdrop?,
    back: () -> Unit,
    close: () -> Unit,
    search: () -> Unit,
    searchFocus: FocusRequester
) {
    val surface = MaterialTheme.colorScheme.surface
    val closeLabel = L.settings.shell.close
    val titleFocus = LocalSettingsSearchNav.current?.titleFocus
    val focusableTitle = if (titleFocus == null) Modifier else Modifier.focusRequester(titleFocus).focusable()
    val config = LocalUiSurfaceConfig.current
    val custom = page != null && live && (config.blurPercent != GlassStrength.STANDARD.percent || config.liquid != null)
    val bar: @Composable (Backdrop?) -> Unit = { backdrop ->
        val lens = backdrop.takeIf { custom }
        GlassTopAppBar(
            title = title,
            // The stock band fades out with the collapse fraction, even if a list is
            // still scrolled (reverse drag, restored position or a search jump).
            contentModifier = focusableTitle.drawBehind {
                val coverage = when {
                    backdrop == null -> 1f
                    wide -> 0f
                    else -> 1f - behavior.state.collapsedFraction.coerceIn(0f, 1f)
                }
                if (coverage > 0f) drawRect(surface, alpha = coverage)
            }.semantics(mergeDescendants = true) {
                heading()
                contentDescription = title
            }.talkBackFocusMark(SettingsSearchNav.PAGE_TITLE_MARK),
            expandable = !wide,
            scrollBehavior = behavior,
            isContentScrolled = scrolled,
            backdrop = backdrop,
            material = GlassTopAppBarDefaults.buttonMaterial().adjustBlur(config.blurPercent),
            progressiveBlur = live && !custom,
            titleBlurRadius = 0.dp,
            bandBrush = if (custom) androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Transparent) else remember(surface) { GlassTopAppBarDefaults.bandBrush(surface) },
            navigationIcon = {
                val anchor = rememberChatAnchor()
                var open by remember { mutableStateOf(false) }
                HeaderAction(MiuixIcons.Symbol.ChevronBackward, L.common.back, live, lens, back,
                    Modifier.chatAnchor(anchor, GlassTopAppBarDefaults.ButtonSize / 2)
                        .semantics { customActions = listOf(CustomAccessibilityAction(closeLabel) { close(); true }) }
                        .pointerInput(anchor) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                if (awaitLongPressOrCancellation(down.id) != null) {
                                    open = true
                                    do {
                                        val event = awaitPointerEvent()
                                        event.changes.forEach { it.consume() }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                        }
                )
                ChatDropdownMenu(anchor, open, { open = false }, horizontalAlignment = Alignment.Start) {
                    ChatMenuRow(closeLabel) { open = false; close() }
                }
            },
            actions = {
                HeaderAction(MiuixIcons.Symbol.Search, L.settings.search.searchSettings, live, lens, search,
                    Modifier.focusRequester(searchFocus).talkBackFocusMark(SettingsSearchNav.SEARCH_MARK))
            }
        )
    }
    if (custom) ChatHeaderBand(bar) else bar(page)
}

@Composable
private fun HeaderAction(
    symbol: VariableSymbol,
    label: String,
    live: Boolean,
    lens: Backdrop?,
    click: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon: @Composable () -> Unit = {
        Icon(rememberSymbolPainter(symbol), label, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
    Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
        if (live && lens == null) GlassIconButton(onClick = click, modifier = modifier, content = icon)
        else ChatCircleButton(onClick = click, modifier = modifier, backdrop = lens, content = icon)
    }
}
