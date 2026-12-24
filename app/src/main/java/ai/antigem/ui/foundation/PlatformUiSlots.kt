package ai.antigem.ui.foundation

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Platform slot for tactile feedback.
 * Android delegates to Compose [androidx.compose.ui.hapticfeedback.HapticFeedback]; Desktop uses a no-op.
 */
internal interface UiHaptics {
    fun menuOpen() {}
    fun confirm() {}
    fun longPress() {}
    fun toggle(on: Boolean) {}
    fun tick() {}
}

internal object NoOpUiHaptics : UiHaptics

internal val LocalUiHaptics = staticCompositionLocalOf<UiHaptics> { NoOpUiHaptics }

/**
 * Platform slot for reduced-motion preference.
 * True when OS animator scale is 0 on Android or reduced motion is active on Desktop.
 */
internal val LocalReducedMotion = compositionLocalOf { false }

/**
 * Platform slot for window bounds and safe drawing insets.
 * Android supplies configuration dp size and system safeDrawing; Desktop supplies host window size and zero insets.
 */
@Immutable
internal data class UiWindowChrome(
    val windowDpSize: DpSize = DpSize(400.dp, 800.dp),
    val safeDrawingInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
)

internal val LocalUiWindowChrome = compositionLocalOf { UiWindowChrome() }

/**
 * Platform slot for back-navigation interception (Android BackHandler; Desktop Escape handled via key events).
 */
internal fun interface UiBackHandlerDelegate {
    @Composable
    fun Handle(enabled: Boolean, onBack: () -> Unit)
}

internal val LocalUiBackHandler = staticCompositionLocalOf<UiBackHandlerDelegate> {
    UiBackHandlerDelegate { _, _ -> }
}

@Composable
internal fun UiBackHandler(enabled: Boolean, onBack: () -> Unit) {
    LocalUiBackHandler.current.Handle(enabled, onBack)
}

/**
 * Platform slot for anchored menu readiness (IME settle on Android) and fallback dropdown presentation.
 */
internal interface UiPopupDelegate {
    @Composable
    fun overlayReady(dismissIme: Boolean, onDismissRequest: () -> Unit): Boolean = true

    @Composable
    fun FallbackDropdownMenu(
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        maxWidth: Dp,
        maxHeight: Dp,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = Modifier.sizeIn(maxWidth = maxWidth, maxHeight = maxHeight),
            content = content,
        )
    }
}

internal object DefaultUiPopupDelegate : UiPopupDelegate

internal val LocalUiPopupDelegate = staticCompositionLocalOf<UiPopupDelegate> { DefaultUiPopupDelegate }

/**
 * Platform slot for selectable text regions and size-guarded clipboard copies.
 */
internal interface UiSelectionHost {
    fun copyText(label: String, text: String, sensitive: Boolean = false): Boolean = false

    @Composable
    fun Selectable(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
        SelectionContainer(modifier = modifier, content = content)
    }
}

internal object DefaultUiSelectionHost : UiSelectionHost

internal val LocalUiSelectionHost = staticCompositionLocalOf<UiSelectionHost> { DefaultUiSelectionHost }
