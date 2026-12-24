package ai.antigem.theme

import androidx.compose.runtime.staticCompositionLocalOf

/** Shared bounds and scaling rules for independent app-chrome and chat-message text sizing. */
object FontScaleDefaults {
    const val APP_MIN = 0.75f
    const val APP_MAX = 1.30f
    const val CHAT_MIN = 0.75f
    const val CHAT_MAX = 1.60f

    fun clampApp(scale: Float): Float = scale.coerceIn(APP_MIN, APP_MAX)

    fun clampChat(scale: Float): Float = scale.coerceIn(CHAT_MIN, CHAT_MAX)

    /** Removes the applied app scale and applies the independent chat message scale. */
    fun forMessages(activityScale: Float, appliedAppScale: Float, chatScale: Float): Float =
        activityScale / appliedAppScale * chatScale
}

/** The app text size this screen started with (1 = none); chat messages divide it out. */
val LocalAppFontScale = staticCompositionLocalOf { 1f }

/** Independent chat message text scale (0.75..1.60); defaults to 1.0. */
val LocalChatFontScale = staticCompositionLocalOf { 1f }
