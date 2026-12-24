package ai.antigem.i18n

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection

/** The Compose layout direction of the app's own chosen language (never inherited from the phone's system locale). */
fun appLayoutDirection(): LayoutDirection = appLayoutDirection(LanguageManager.isRtl)

/**
 * Aligns the hosting window/view tree's Android [View.layoutDirection] with the app's own language so native views,
 * dialogs, and text selection bars don't inherit RTL from an Arabic/Hebrew phone when the app is in an LTR language.
 */
fun syncViewLayoutDirection(view: View, rtl: Boolean = LanguageManager.isRtl) {
    val target = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
    val root = view.rootView
    root.layoutDirection = target
    if (view !== root) view.layoutDirection = target
}

/**
 * Provides [LocalLanguageVersion] and an explicit [LocalLayoutDirection] from [LanguageManager] for Compose roots
 * that don't wrap in `GeminiTheme`, and keeps the host view tree's layout direction in sync.
 */
@Composable
fun ProvideAppLanguageDirection(content: @Composable () -> Unit) {
    val languageVersion = LanguageManager.version
    val rtl = LanguageManager.isRtl
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect { syncViewLayoutDirection(view, rtl) }
    }
    CompositionLocalProvider(
        LocalLanguageVersion provides languageVersion,
        LocalLayoutDirection provides appLayoutDirection(rtl),
        content = content
    )
}
