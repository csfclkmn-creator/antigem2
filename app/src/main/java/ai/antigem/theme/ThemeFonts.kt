package ai.antigem.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily

internal enum class FontTarget(val key: String, val fixedWidth: Boolean = false) {
    APP("app"), CHAT("chat"), TERMINAL("terminal", true), EDITOR("editor", true)
}

internal enum class FontOption { DEFAULT, SERIF, MONO, JETBRAINS, FILE }

/**
 * Shared reactive font-family slots consumed by [EtaSurface] and [ChatType].
 * Platform font loaders (Android [CustomFonts], Desktop `DesktopFonts`) bind their active families here.
 */
internal object ThemeFonts {
    private var appProvider by mutableStateOf<() -> FontFamily>({ FontFamily.Default })
    private var chatProvider by mutableStateOf<() -> FontFamily>({ FontFamily.Default })
    var monoFamily by mutableStateOf<FontFamily>(FontFamily.Monospace)
        private set

    val appFamily: FontFamily get() = appProvider()
    val chatFamily: FontFamily get() = chatProvider()

    fun bind(
        app: () -> FontFamily,
        chat: () -> FontFamily,
        mono: FontFamily = monoFamily,
    ) {
        appProvider = app
        chatProvider = chat
        monoFamily = mono
    }

    fun setMono(family: FontFamily) {
        monoFamily = family
    }
}
