// Material drawer behavior from AntiGem b57fddc7. The sidebar contents keep the
// Phase 6 design, with their own safe insets and solid controls.
package ai.antigem.ui.drawer

import ai.antigem.ui.components.LocalChatKey
import ai.antigem.ui.components.LocalChatLive
import ai.antigem.ui.components.LocalChatOverlays
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.LocalChatScene
import ai.antigem.ui.components.LocalNavigationGlass
import ai.antigem.ui.components.hiddenWhileOffscreen
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@Stable
internal class HistoryPaneState(
    val drawer: DrawerState,
    list: LazyListState,
    private val scope: CoroutineScope
) {
    val history = HistoryListState(list)
    var search by mutableStateOf<HistoryListState?>(null)
    val revealed by derivedStateOf { drawer.isOpen || drawer.targetValue == DrawerValue.Open }
    val open get() = drawer.isOpen

    fun show() {
        scope.launch { drawer.open() }
    }

    fun close() {
        scope.launch { drawer.close() }
    }

    // Only a chat switch bypasses Material's motion. Start before the new transcript loads.
    fun closeForChat() {
        if (revealed) scope.launch(start = CoroutineStart.UNDISPATCHED) { drawer.snapTo(DrawerValue.Closed) }
    }
}

@Composable
internal fun rememberHistoryPaneState(): HistoryPaneState {
    val drawer = rememberDrawerState(initialValue = DrawerValue.Closed)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    return remember(drawer, list, scope) { HistoryPaneState(drawer, list, scope) }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun HistoryPane(
    state: HistoryPaneState,
    active: Boolean,
    gesturesEnabled: Boolean,
    history: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    chat: @Composable () -> Unit
) {
    val drawer = state.drawer
    // The original 82% sheet changes its anchors on rotation. Preserve the target across remeasurement.
    val widthDp = LocalConfiguration.current.screenWidthDp
    val beforeResize = remember(widthDp) { drawer.targetValue }
    LaunchedEffect(widthDp) {
        withFrameNanos { }
        withFrameNanos { }
        if (drawer.currentValue != beforeResize && !drawer.isAnimationRunning) drawer.snapTo(beforeResize)
    }

    val focus = LocalFocusManager.current
    val input = LocalInputModeManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val chatFocus = remember { FocusRequester() }
    val paneFocus = remember { FocusRequester() }
    val revealed = state.revealed
    val overlays = LocalChatOverlays.current
    val enabled = active && overlays?.menu == null && (overlays?.sheets ?: 0) == 0
    val back: () -> Unit = {
        if (state.search != null) {
            state.search = null
            focus.clearFocus()
            keyboard?.hide()
        } else state.close()
    }
    BackHandler(enabled = enabled && revealed, onBack = back)
    var restoreChat by remember { mutableStateOf(false) }
    LaunchedEffect(drawer.isOpen) {
        if (active && drawer.isOpen && state.search == null) {
            restoreChat = input.inputMode == InputMode.Keyboard && chatFocus.saveFocusedChild()
            focus.clearFocus()
            keyboard?.hide()
            if (restoreChat) paneFocus.requestFocus()
        } else if (restoreChat) {
            restoreChat = false
            if (active) chatFocus.restoreFocusedChild()
        }
    }
    val navigation = LocalNavigationGlass.current
    DisposableEffect(navigation, revealed) {
        navigation?.historyVisible = revealed
        onDispose { navigation?.historyVisible = false }
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = enabled && (gesturesEnabled || revealed),
        modifier = modifier.onPreviewKeyEvent {
            if (enabled && revealed && it.key == Key.Escape) {
                if (it.type == KeyEventType.KeyDown) back()
                true
            } else false
        },
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.fillMaxWidth(.82f),
                drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                drawerContentColor = MaterialTheme.colorScheme.onSurface,
                drawerTonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0)
            ) {
                Box(Modifier.fillMaxSize().focusRequester(paneFocus).hiddenWhileOffscreen(revealed)) {
                    CompositionLocalProvider(
                        LocalChatLive provides false, LocalChatPage provides null,
                        LocalChatScene provides null, LocalChatKey provides "history"
                    ) { history() }
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize().focusRequester(chatFocus).hiddenWhileOffscreen(!revealed)) {
            chat()
        }
    }
}
