package ai.antigem.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Measure the opening anchors after any keyboard motion in the originating
 * window. Only a focus-taking overlay needs to dismiss the keyboard. Latch
 * once per presentation so a sheet's own search field can reopen the IME.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun overlayReady(dismissIme: Boolean, onDismissRequest: () -> Unit): Boolean {
    if (!ai.antigem.ui.navigation.LocalBranchActive.current) return false
    val ime = WindowInsets.ime
    val target = WindowInsets.imeAnimationTarget
    val density = LocalDensity.current
    fun settled(): Boolean {
        val end = target.getBottom(density)
        return ime.getBottom(density) == end && (!dismissIme || end == 0)
    }
    var ready by remember { mutableStateOf(settled()) }
    if (!ready) {
        val keyboard = LocalSoftwareKeyboardController.current
        BackHandler(onBack = onDismissRequest)
        LaunchedEffect(Unit) {
            if (dismissIme) keyboard?.hide()
            // Some IMEs leave stale insets. Never strand an open request.
            withTimeoutOrNull(700L) {
                snapshotFlow { settled() }.first { it }
                withFrameNanos { }
            }
            ready = true
        }
    }
    return ready
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    shape: Shape = BottomSheetDefaults.ExpandedShape,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    contentColor: Color = contentColorFor(containerColor),
    tonalElevation: Dp = 0.dp,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    contentWindowInsets: @Composable () -> WindowInsets = { BottomSheetDefaults.modalWindowInsets },
    content: @Composable ColumnScope.() -> Unit
) {
    if (overlayReady(dismissIme = true, onDismissRequest = onDismissRequest)) {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            shape = shape,
            containerColor = containerColor,
            contentColor = contentColor,
            tonalElevation = tonalElevation,
            dragHandle = dragHandle,
            contentWindowInsets = contentWindowInsets,
            content = content
        )
    }
}

/** Touch menus can leave the current editor in charge of the IME. Keep the
 * focus policy fixed through dismissal, including Material's exit animation. */
@Composable
internal fun AppDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = MenuDefaults.shape,
    containerColor: Color = MenuDefaults.containerColor,
    shadowElevation: Dp = MenuDefaults.ShadowElevation,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    var lastProperties by remember { mutableStateOf(PopupProperties(focusable = true)) }
    val properties = if (expanded) {
        val density = LocalDensity.current
        val ime = WindowInsets.ime
        val input = LocalInputModeManager.current
        val talkBack = LocalTalkBackOn.current
        val opening = remember {
            val keepKeyboard = ime.getBottom(density) > 0 && input.inputMode == InputMode.Touch && !talkBack
            PopupProperties(focusable = !keepKeyboard)
        }
        SideEffect { lastProperties = opening }
        opening
    } else lastProperties
    val show = expanded && overlayReady(properties.focusable, onDismissRequest)
    if (show && !properties.focusable) BackHandler(onBack = onDismissRequest)
    DropdownMenu(
        expanded = show,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        properties = properties,
        shape = shape,
        containerColor = containerColor,
        shadowElevation = shadowElevation,
        border = border,
        content = content
    )
}
