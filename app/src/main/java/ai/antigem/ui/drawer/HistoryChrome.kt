// Adapted from Mangi-11/Eta 0fbbd4b, ConversationPaneChrome.kt and
// ConversationPanePanel.kt, 2026-12-16, GPL-3.0. Solid controls in both themes.
package ai.antigem.ui.drawer

import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.ui.chat.floatingBarInsets
import ai.antigem.ui.components.*
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun historyCardColor(): Color {
    val colors = MaterialTheme.colorScheme
    return if (colors.surface.luminance() < .5f) colors.surfaceContainer else colors.background
}

// The bars are opaque. Fade only the edge facing the list, without sampling any content.
@Composable
private fun Modifier.historyBar(state: LazyListState, bottom: Boolean = false): Modifier {
    val color = MaterialTheme.colorScheme.surfaceVariant
    return background(color).pointerInput(Unit) { detectTapGestures { } }.drawWithCache {
        val reach = 20.dp.toPx()
        val start = if (bottom) -reach else size.height
        val clear = color.copy(alpha = 0f)
        val fade = Brush.verticalGradient(
            if (bottom) listOf(clear, color) else listOf(color, clear), startY = start, endY = start + reach
        )
        onDrawBehind {
            val distance = 24.dp.toPx()
            val alpha = when {
                bottom && !state.canScrollForward -> 0f
                bottom -> {
                    val info = state.layoutInfo
                    val last = info.visibleItemsInfo.lastOrNull()
                    when {
                        last == null -> 0f
                        last.index != info.totalItemsCount - 1 -> 1f
                        else -> (last.offset + last.size + info.afterContentPadding - info.viewportEndOffset) / distance
                    }
                }
                !state.canScrollBackward -> 0f
                state.firstVisibleItemIndex > 0 -> 1f
                else -> state.firstVisibleItemScrollOffset / distance
            }
            if (alpha > 0f) drawRect(fade, Offset(0f, start), Size(size.width, reach), alpha.coerceAtMost(1f))
        }
    }
}

@Composable
internal fun HistoryHeader(state: LazyListState, onNewChat: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().historyBar(state)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 16.dp).height(56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "AntiGem", Modifier.weight(1f).semantics { heading() },
            color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold, letterSpacing = (-.3).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        NewChatButton(onNewChat, backdrop = null)
    }
}

@Composable
internal fun HistoryShortcuts(onAccounts: (() -> Unit)?, pcButton: (@Composable () -> Unit)?) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().squircleSurface(color = historyCardColor(), cornerRadius = 16.dp)) {
        HistoryShortcut(MiuixIcons.Symbol.GridView, L.drawer.chatHistoryDrawer.miniApps) {
            context.startActivity(Intent(context, ai.antigem.ui.miniapps.MiniAppsActivity::class.java))
        }
        if (onAccounts != null) {
            ShortcutDivider()
            HistoryShortcut(MiuixIcons.Symbol.Contacts, L.agents.accountsUi.accounts, onClick = onAccounts)
        }
        if (pcButton != null) {
            ShortcutDivider()
            pcButton()
        }
    }
}

@Composable
private fun ShortcutDivider() {
    HorizontalDivider(Modifier.padding(start = 47.dp), thickness = .5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .45f))
}

@Composable
internal fun HistoryShortcut(
    symbol: VariableSymbol,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = .88f),
    status: String? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(rememberSymbolPainter(symbol), status, Modifier.size(22.dp), tint = tint)
        Spacer(Modifier.width(13.dp))
        Text(label, Modifier.weight(1f), style = ChatType.history, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward), null, Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun HistoryDock(
    state: LazyListState,
    revealed: Boolean,
    query: String,
    searching: Boolean,
    resultCount: Int,
    onStart: () -> Unit,
    onQuery: (String) -> Unit,
    onClose: () -> Unit,
    onAdvanced: () -> Unit,
    onSettings: () -> Unit,
    onThemes: (() -> Unit)?,
    onJump: (() -> Unit)?,
    onExit: () -> Unit
) {
    // Follow the actual keyboard animation in history. The chat composer uses the target inset.
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val safe = if (revealed && LocalWindowInfo.current.isWindowFocused) bars.union(WindowInsets.ime) else bars
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var requestInput by remember { mutableStateOf(false) }
    // Only explicit activation of the capsule requests the IME. Advanced Search has its own field.
    LaunchedEffect(revealed, searching, requestInput) {
        if (!revealed) requestInput = false
        else if (searching && requestInput) {
            requestInput = false
            focus.requestFocus()
            keyboard?.show()
        }
    }
    val colors = MaterialTheme.colorScheme
    val progress = animateFloatAsState(
        if (searching) 0f else 1f, spring(dampingRatio = .88f, stiffness = 360f), label = "History search"
    )
    val anchor = rememberChatAnchor()
    var menu by remember { mutableStateOf(false) }
    val searchLabel = L.drawer.chatHistoryDrawer.searchChats
    val capsule = Modifier.clip(CircleShape).background(historyCardColor())
        .border(.5.dp, colors.outline.copy(alpha = .28f), CircleShape)
    Layout(
        modifier = Modifier.fillMaxWidth().historyBar(state, bottom = true)
            .windowInsetsPadding(floatingBarInsets(safe.only(WindowInsetsSides.Bottom)))
            .padding(horizontal = 16.dp, vertical = 10.dp).height(44.dp),
        content = {
            // Material moves focus into the drawer on open. A collapsed capsule must never
            // expose an editable focus target, even when the chat editor previously had focus.
            val activate = if (searching) Modifier else Modifier
                .clickable(enabled = revealed, role = Role.Button) {
                    requestInput = true
                    onStart()
                }.semantics { contentDescription = searchLabel }
            Row(Modifier.fillMaxHeight().then(capsule).then(activate), verticalAlignment = Alignment.CenterVertically) {
                if (searching) {
                    IconButton(onClick = onAdvanced, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.Tune, L.drawer.chatHistoryDrawer.advancedSearch, Modifier.size(20.dp),
                            tint = colors.primary)
                    }
                } else Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(rememberSymbolPainter(MiuixIcons.Symbol.Search), null, Modifier.size(20.dp),
                        tint = colors.onSurfaceVariant)
                }
                if (searching) {
                    BasicTextField(
                        value = query, onValueChange = onQuery, singleLine = true,
                        textStyle = TextStyle(color = colors.onSurface, fontSize = 15.sp),
                        cursorBrush = SolidColor(colors.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier.weight(1f).fillMaxHeight().focusRequester(focus)
                            .semantics { contentDescription = searchLabel },
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                if (query.isEmpty()) Text(searchLabel, fontSize = 15.sp,
                                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                inner()
                            }
                        }
                    )
                } else {
                    Text(L.common.search, Modifier.weight(1f).clearAndSetSemantics {}, fontSize = 15.sp,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (searching && query.isNotEmpty()) {
                    if (query.isNotBlank()) {
                        val found = L.drawer.chatHistoryDrawer.chatsFound(resultCount)
                        Text(resultCount.toString(), Modifier.widthIn(max = 44.dp).clearAndSetSemantics {
                            contentDescription = found
                        }, style = ChatType.subtitle, color = colors.onSurfaceVariant, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onQuery("") }, modifier = Modifier.size(40.dp)) {
                        Icon(rememberSymbolPainter(MiuixIcons.Symbol.SearchBoxClear), L.common.clear, Modifier.size(18.dp))
                    }
                } else Spacer(Modifier.width(8.dp))
            }
            Row(
                Modifier.hiddenWhileOffscreen(!searching), horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DockButton(MiuixIcons.Symbol.More, L.common.options, !searching,
                    Modifier.chatAnchor(anchor, 22.dp)) { menu = true }
                DockButton(MiuixIcons.Symbol.Settings, L.common.settings, !searching, onClick = onSettings)
            }
            DockButton(MiuixIcons.Symbol.Close1, L.common.close, searching,
                Modifier.hiddenWhileOffscreen(searching), iconSize = 20.dp, onClick = onClose)
        }
    ) { children, bounds ->
        val p = progress.value.coerceIn(0f, 1f)
        val button = 44.dp.roundToPx()
        val gap = 8.dp.roundToPx()
        val actions = children[1].measure(Constraints.fixed(2 * button + gap, bounds.maxHeight))
        val close = children[2].measure(Constraints.fixed(button, bounds.maxHeight))
        val reserve = button + gap + ((button + gap) * p).roundToInt()
        val field = children[0].measure(Constraints.fixed((bounds.maxWidth - reserve).coerceAtLeast(0), bounds.maxHeight))
        layout(bounds.maxWidth, bounds.maxHeight) {
            field.placeRelative(0, 0)
            val slide = ((actions.width + 16.dp.toPx()) * .35f * (1f - p)).roundToInt()
            if (p > .01f) actions.placeRelativeWithLayer(bounds.maxWidth - actions.width + slide, 0) {
                alpha = p
                scaleX = .8f + .2f * p
                scaleY = scaleX
            }
            if (p < .5f) close.placeRelativeWithLayer(bounds.maxWidth - button, 0) { alpha = 1f - 2f * p }
        }
    }
    ChatDropdownMenu(
        anchor = anchor, expanded = menu, kind = ChatMenuKind.History, onDismissRequest = { menu = false }
    ) {
        fun choose(action: () -> Unit) {
            menu = false
            action()
        }
        if (onJump != null) ChatMenuRow(L.components.chatTelemetry.currentChat, Icons.Outlined.ChatBubbleOutline) { choose(onJump) }
        ChatMenuRow(L.drawer.chatHistoryDrawer.advancedSearch, Icons.Default.Tune) { choose(onAdvanced) }
        if (onThemes != null) ChatMenuRow(L.common.themes, Icons.Outlined.Palette) { choose(onThemes) }
        ChatMenuDivider()
        ChatMenuRow(L.drawer.chatHistoryDrawer.exitApp, Icons.Default.PowerSettingsNew, danger = true) { choose(onExit) }
    }
}

@Composable
private fun DockButton(
    symbol: VariableSymbol, label: String, enabled: Boolean, modifier: Modifier = Modifier,
    iconSize: androidx.compose.ui.unit.Dp = ChatActionIcon, onClick: () -> Unit
) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(historyCardColor())
            .border(.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = .28f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(rememberSymbolPainter(symbol), label, Modifier.size(iconSize), tint = MaterialTheme.colorScheme.onSurface)
    }
}
