package ai.antigem.i18n

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.LayoutDirection

/**
 * Current language pack version handed down from the platform theme root.
 * Static on purpose: when it changes, screens below recompose once so every [L] text is read
 * again in the new language, while reading a text costs nothing.
 */
val LocalLanguageVersion = staticCompositionLocalOf { 0 }

/** The Compose layout direction of the app's own chosen language (never inherited from OS locale). */
fun appLayoutDirection(rtl: Boolean): LayoutDirection =
    if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
