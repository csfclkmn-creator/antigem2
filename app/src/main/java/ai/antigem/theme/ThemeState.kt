package ai.antigem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb

val LocalIsDarkTheme = staticCompositionLocalOf { false }

@Composable
fun isAppInDarkTheme(): Boolean = LocalIsDarkTheme.current

/**
 * Shared reactive theme state and color resolution backing [AppColors] across Android and Desktop.
 * Platform roots (`GeminiTheme` on Android, `DesktopTheme` on Desktop) publish resolved day/night themes here.
 */
object SharedThemeState {
    internal var appearance by mutableStateOf(EtaAppearance())
        private set
    var isDark by mutableStateOf(false)
        private set
    private var light by mutableStateOf(top.yukonga.miuix.kmp.theme.lightColorScheme().asAppTheme(false, "Eta Light"))
    private var dark by mutableStateOf(top.yukonga.miuix.kmp.theme.darkColorScheme().asAppTheme(true, "Eta Dark"))

    val lightId get() = light.id
    val darkId get() = dark.id

    internal fun setAppearance(value: EtaAppearance) {
        appearance = value
    }

    internal fun setInitialDark(value: Boolean) {
        isDark = value
    }

    internal fun publish(day: AppTheme, night: AppTheme, useDark: Boolean) {
        light = day
        dark = night
        isDark = useDark
    }

    fun all() = listOf(light, dark)
    fun themeFor(dark: Boolean) = if (dark) this.dark else light
    val current get() = themeFor(isDark)

    fun find(idOrName: String?): AppTheme? {
        val id = idOrName?.trim()?.lowercase() ?: return null
        return when (id) {
            "light", "eta_light", "eta light", BuiltInThemes.LIGHT_DEFAULT -> light
            "dark", "eta_dark", "eta dark", BuiltInThemes.DARK_DEFAULT -> dark
            else -> all().firstOrNull { it.name.equals(id, ignoreCase = true) }
        }
    }

    private class Resolved(val map: Map<String, Long>, val scheme: ColorScheme, val colors: ThemeColors)
    private val cache = java.util.IdentityHashMap<AppTheme, Resolved>()

    val colors: ThemeColors by derivedStateOf { resolve(current).colors }

    fun schemeOf(theme: AppTheme): ColorScheme = resolve(theme).scheme

    /** Every token of [theme] as ARGB (Material slots it leaves to Material's defaults included). */
    fun resolvedColors(theme: AppTheme): Map<String, Long> {
        val r = resolve(theme)
        val out = LinkedHashMap<String, Long>()
        val s = r.scheme
        fun put(k: String, c: Color) { out[k] = argb(c) }
        put("primary", s.primary); put("on_primary", s.onPrimary); put("primary_container", s.primaryContainer); put("on_primary_container", s.onPrimaryContainer)
        put("secondary", s.secondary); put("on_secondary", s.onSecondary); put("secondary_container", s.secondaryContainer); put("on_secondary_container", s.onSecondaryContainer)
        put("tertiary", s.tertiary); put("on_tertiary", s.onTertiary); put("tertiary_container", s.tertiaryContainer); put("on_tertiary_container", s.onTertiaryContainer)
        put("background", s.background); put("on_background", s.onBackground); put("surface", s.surface); put("on_surface", s.onSurface)
        put("surface_variant", s.surfaceVariant); put("on_surface_variant", s.onSurfaceVariant)
        put("surface_container_lowest", s.surfaceContainerLowest); put("surface_container_low", s.surfaceContainerLow); put("surface_container", s.surfaceContainer)
        put("surface_container_high", s.surfaceContainerHigh); put("surface_container_highest", s.surfaceContainerHighest)
        put("outline", s.outline); put("outline_variant", s.outlineVariant)
        put("error", s.error); put("on_error", s.onError); put("error_container", s.errorContainer); put("on_error_container", s.onErrorContainer)
        put("inverse_surface", s.inverseSurface); put("inverse_on_surface", s.inverseOnSurface); put("inverse_primary", s.inversePrimary)
        ThemeTokens.app.forEach { t -> r.map[t.key]?.let { out[t.key] = it } }
        return out
    }

    private fun argb(c: Color): Long = c.toArgb().toLong() and 0xFFFFFFFFL

    @Synchronized
    private fun resolve(theme: AppTheme): Resolved {
        cache[theme]?.let { return it }
        // Only unmapped roles (terminal, editor, semantic status colors) come from the defaults.
        val map = BuiltInThemes.default(theme.dark).colors + theme.colors
        val scheme = ThemeTokens.scheme(theme.colors, theme.dark)
        val r = Resolved(map, scheme, ThemeColors(scheme, map))
        if (cache.size >= 8) cache.clear()
        cache[theme] = r
        return r
    }
}

/** The resolved colors of one theme, ready to use. */
class ThemeColors(scheme: ColorScheme, map: Map<String, Long>) {
    private fun c(map: Map<String, Long>, k: String, d: Color) = map[k]?.let { Color(it.toInt()) } ?: d

    val primary = scheme.primary
    val secondary = scheme.secondary
    val tertiary = scheme.tertiary
    val background = scheme.background
    val surface = scheme.surface
    val onBackground = scheme.onBackground
    val card = c(map, "card", scheme.surfaceContainer)
    val textSecondary = c(map, "text_secondary", scheme.onSurfaceVariant)
    val userBubble = c(map, "user_bubble", scheme.surfaceVariant)
    val thinkingBg = c(map, "thinking_bg", scheme.surfaceVariant)
    val codeBg = c(map, "code_bg", Color(0xFF1E1E1C))
    val codeText = c(map, "code_text", Color(0xFFF5F5F4))
    val success = c(map, "success", Color(0xFF16A34A))
    val warning = c(map, "warning", Color(0xFFD97706))
    val danger = c(map, "danger", Color(0xFFDC2626))
    val info = c(map, "info", Color(0xFF3B82F6))
    val accentAlt = c(map, "accent_alt", Color(0xFF8B5CF6))
    val syntaxKeyword = c(map, "syntax_keyword", Color(0xFFC678DD))
    val syntaxType = c(map, "syntax_type", Color(0xFFE5C07B))
    val syntaxString = c(map, "syntax_string", Color(0xFF98C379))
    val syntaxNumber = c(map, "syntax_number", Color(0xFFD19A66))
    val syntaxComment = c(map, "syntax_comment", Color(0xFF7F848E))
    val syntaxFunction = c(map, "syntax_function", Color(0xFF61AFEF))
    val syntaxAnnotation = c(map, "syntax_annotation", Color(0xFFE5C07B))
    val syntaxPunctuation = c(map, "syntax_punctuation", Color(0xFFABB2BF))
    val syntaxControl = c(map, "syntax_control", Color(0xFFC678DD))
    val syntaxTag = c(map, "syntax_tag", Color(0xFFE06C75))
    val syntaxAttribute = c(map, "syntax_attribute", Color(0xFFD19A66))
    val border = c(map, "border", Color(0xFFE5E7EB))
    val fill = c(map, "fill", Color(0xFFF3F4F6))
    val successContainer = c(map, "success_container", Color(0xFFE8F5E9))
    val warningContainer = c(map, "warning_container", Color(0xFFFFF3E0))
    val dangerContainer = c(map, "danger_container", Color(0xFFFEF2F2))
    val infoContainer = c(map, "info_container", Color(0xFFE3F2FD))
    val accentIndigo = c(map, "accent_indigo", Color(0xFF6366F1))
    val accentTeal = c(map, "accent_teal", Color(0xFF00ACC1))
    val accentPink = c(map, "accent_pink", Color(0xFFEC4899))
    val editorBg = c(map, "editor_bg", Color(0xFF1E1E1E))
    val editorPanel = c(map, "editor_panel", Color(0xFF252526))
    val editorText = c(map, "editor_text", Color(0xFFD4D4D4))
    val editorMuted = c(map, "editor_muted", Color(0xFF888888))
    val editorBorder = c(map, "editor_border", Color(0xFF3C3C3C))
    val editorSelection = c(map, "editor_selection", Color(0xFF264F78))
    val editorLine = c(map, "editor_line", Color(0xFF2D2D2D))
    val editorAddedBg = c(map, "editor_added_bg", Color(0xFF1B4728))
    val editorAddedText = c(map, "editor_added_text", Color(0xFFB9F6CA))
    val editorRemovedBg = c(map, "editor_removed_bg", Color(0xFF4B1E1E))
    val editorRemovedText = c(map, "editor_removed_text", Color(0xFFFFCDD2))
    val editorInfoBg = c(map, "editor_info_bg", Color(0xFF1E293B))
    val editorInfoText = c(map, "editor_info_text", Color(0xFF90CAF9))
    val terminalBg = c(map, "terminal_bg", Color(0xFF000000))
    val terminalFg = c(map, "terminal_fg", Color(0xFFFFFFFF))
    val terminalCursor = c(map, "terminal_cursor", Color(0xFFFFFFFF))
    val inverseSurface = scheme.inverseSurface
    val inverseOnSurface = scheme.inverseOnSurface
    /** Terminal ANSI palette 0-15 (ARGB). */
    val ansi: IntArray = IntArray(16) { i -> (map["ansi_$i"] ?: 0xFF808080L).toInt() }
}

/**
 * The colors of the theme on screen, by role. Use these instead of fixed colors: they follow every theme change.
 * (Reading them during composition or drawing subscribes to changes, like any Compose state.)
 */
object AppColors {
    val primary: Color get() = SharedThemeState.colors.primary
    val secondary: Color get() = SharedThemeState.colors.secondary
    val tertiary: Color get() = SharedThemeState.colors.tertiary
    val background: Color get() = SharedThemeState.colors.background
    val surface: Color get() = SharedThemeState.colors.surface
    val onBackground: Color get() = SharedThemeState.colors.onBackground
    val card: Color get() = SharedThemeState.colors.card
    val textSecondary: Color get() = SharedThemeState.colors.textSecondary
    val userBubble: Color get() = SharedThemeState.colors.userBubble
    val thinkingBg: Color get() = SharedThemeState.colors.thinkingBg
    val codeBg: Color get() = SharedThemeState.colors.codeBg
    val codeText: Color get() = SharedThemeState.colors.codeText
    val success: Color get() = SharedThemeState.colors.success
    val warning: Color get() = SharedThemeState.colors.warning
    val danger: Color get() = SharedThemeState.colors.danger
    val info: Color get() = SharedThemeState.colors.info
    val accentAlt: Color get() = SharedThemeState.colors.accentAlt
    val syntaxKeyword: Color get() = SharedThemeState.colors.syntaxKeyword
    val syntaxType: Color get() = SharedThemeState.colors.syntaxType
    val syntaxString: Color get() = SharedThemeState.colors.syntaxString
    val syntaxNumber: Color get() = SharedThemeState.colors.syntaxNumber
    val syntaxComment: Color get() = SharedThemeState.colors.syntaxComment
    val syntaxFunction: Color get() = SharedThemeState.colors.syntaxFunction
    val syntaxAnnotation: Color get() = SharedThemeState.colors.syntaxAnnotation
    val syntaxPunctuation: Color get() = SharedThemeState.colors.syntaxPunctuation
    val syntaxControl: Color get() = SharedThemeState.colors.syntaxControl
    val syntaxTag: Color get() = SharedThemeState.colors.syntaxTag
    val syntaxAttribute: Color get() = SharedThemeState.colors.syntaxAttribute
    val border: Color get() = SharedThemeState.colors.border
    val fill: Color get() = SharedThemeState.colors.fill
    val successContainer: Color get() = SharedThemeState.colors.successContainer
    val warningContainer: Color get() = SharedThemeState.colors.warningContainer
    val dangerContainer: Color get() = SharedThemeState.colors.dangerContainer
    val infoContainer: Color get() = SharedThemeState.colors.infoContainer
    val accentIndigo: Color get() = SharedThemeState.colors.accentIndigo
    val accentTeal: Color get() = SharedThemeState.colors.accentTeal
    val accentPink: Color get() = SharedThemeState.colors.accentPink
    val editorBg: Color get() = SharedThemeState.colors.editorBg
    val editorPanel: Color get() = SharedThemeState.colors.editorPanel
    val editorText: Color get() = SharedThemeState.colors.editorText
    val editorMuted: Color get() = SharedThemeState.colors.editorMuted
    val editorBorder: Color get() = SharedThemeState.colors.editorBorder
    val editorSelection: Color get() = SharedThemeState.colors.editorSelection
    val editorLine: Color get() = SharedThemeState.colors.editorLine
    val editorAddedBg: Color get() = SharedThemeState.colors.editorAddedBg
    val editorAddedText: Color get() = SharedThemeState.colors.editorAddedText
    val editorRemovedBg: Color get() = SharedThemeState.colors.editorRemovedBg
    val editorRemovedText: Color get() = SharedThemeState.colors.editorRemovedText
    val editorInfoBg: Color get() = SharedThemeState.colors.editorInfoBg
    val editorInfoText: Color get() = SharedThemeState.colors.editorInfoText
    val terminalBg: Color get() = SharedThemeState.colors.terminalBg
    val terminalFg: Color get() = SharedThemeState.colors.terminalFg
    val terminalCursor: Color get() = SharedThemeState.colors.terminalCursor

    /** Whether the terminal is light (the light themes with a wallpaper have one): what is drawn on [terminalBg] must be dark. */
    val terminalIsLight: Boolean get() = terminalBg.luminance() > 0.5f

    /**
     * Text or an icon drawn on [terminalBg]: [onDark] (what it always was) on a dark terminal; on a light terminal the
     * terminal's own text color instead, [lightAlpha] strong for quieter text (keeping [onDark]'s own alpha).
     */
    fun onTerminal(onDark: Color, lightAlpha: Float = 1f): Color =
        if (terminalIsLight) terminalFg.copy(alpha = onDark.alpha * lightAlpha) else onDark

    val inverseSurface: Color get() = SharedThemeState.colors.inverseSurface
    val inverseOnSurface: Color get() = SharedThemeState.colors.inverseOnSurface
}
