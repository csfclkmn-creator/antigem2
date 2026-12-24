package ai.antigem.desktop.theme

import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.desktop.profile.DesktopThemeMode
import ai.antigem.i18n.LocalLanguageVersion
import ai.antigem.i18n.appLayoutDirection
import ai.antigem.theme.Accent
import ai.antigem.theme.EtaScheme
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.FontScaleDefaults
import ai.antigem.theme.LocalAppFontScale
import ai.antigem.theme.LocalBaseScheme
import ai.antigem.theme.LocalChatFontScale
import ai.antigem.theme.LocalChatScheme
import ai.antigem.theme.LocalIsDarkTheme
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.SharedThemeState
import ai.antigem.theme.UiSurfaceConfig
import ai.antigem.theme.buildBaseScheme
import ai.antigem.theme.homeChat
import ai.antigem.theme.rememberController
import ai.antigem.ui.components.LocalAgentLogoPainter
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.foundation.DefaultUiPopupDelegate
import ai.antigem.ui.foundation.LocalReducedMotion
import ai.antigem.ui.foundation.LocalUiBackHandler
import ai.antigem.ui.foundation.LocalUiHaptics
import ai.antigem.ui.foundation.LocalUiPopupDelegate
import ai.antigem.ui.foundation.LocalUiSelectionHost
import ai.antigem.ui.foundation.LocalUiWindowChrome
import ai.antigem.ui.foundation.NoOpUiHaptics
import ai.antigem.ui.foundation.UiBackHandlerDelegate
import ai.antigem.ui.foundation.UiSelectionHost
import ai.antigem.ui.foundation.UiWindowChrome
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import java.awt.Color as AwtColor
import java.awt.Toolkit
import java.awt.Window
import java.awt.datatransfer.StringSelection

private const val MAX_CLIPBOARD_CHARS = 250_000

private object DesktopUiSelectionHost : UiSelectionHost {
    override fun copyText(label: String, text: String, sensitive: Boolean): Boolean {
        if (text.length > MAX_CLIPBOARD_CHARS) return false
        return runCatching {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(text), null)
            true
        }.getOrDefault(false)
    }
}

private val DesktopBackHandler = UiBackHandlerDelegate { _, _ -> }

/**
 * Root desktop theme bridging AntiGem's shared Eta theme system, independent app/chat font scaling,
 * bundled/custom fonts, RTL layout direction, and platform UI slots.
 */
@Composable
internal fun DesktopTheme(
    prefs: DesktopAppearancePrefs,
    languageVersion: Int = 0,
    rtl: Boolean = false,
    window: Window? = null,
    effectsAvailableOverride: Boolean? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val normalized = remember(prefs) { prefs.normalized() }
    DesktopFonts.apply(normalized)

    val systemDark = isSystemInDarkTheme()
    val systemMode = normalized.themeMode == DesktopThemeMode.SYSTEM
    val darkTheme = when (normalized.themeMode) {
        DesktopThemeMode.DARK -> true
        DesktopThemeMode.LIGHT -> false
        else -> systemDark
    }
    val appearance = remember(normalized) { normalized.toEtaAppearance() }
    // Pass sdk = 30 on desktop so Monet + System falls back deterministically to Eta's Blue seed.
    val dayController = appearance.rememberController(dark = false, system = systemMode, sdk = 30) {
        Accent.BLUE.seed ?: Color(0xFF4285F4)
    }
    val nightController = appearance.rememberController(dark = true, system = systemMode, sdk = 30) {
        Accent.BLUE.seed ?: Color(0xFF4285F4)
    }
    val day = buildBaseScheme(appearance, dark = false, controller = dayController, languageVersion = languageVersion)
    val night = buildBaseScheme(appearance, dark = true, controller = nightController, languageVersion = languageVersion)
    val base = if (darkTheme) night else day
    val chat = remember(base, appearance, darkTheme) {
        EtaScheme(base.colors.homeChat(appearance, darkTheme), darkTheme, base.theme.name)
    }
    SharedThemeState.publish(day.theme, night.theme, darkTheme)

    if (window != null) {
        val bgArgb = base.material.surface.toArgb()
        SideEffect {
            window.background = AwtColor(bgArgb, true)
        }
    }

    val effectsAvailable = remember(effectsAvailableOverride) {
        effectsAvailableOverride ?: DesktopBackdropSupport.probeEffectsAvailable()
    }
    val surfaceConfig = remember(normalized, effectsAvailable) {
        UiSurfaceConfig(
            effects = normalized.blurEffects,
            effectsAvailable = effectsAvailable,
            blurPercent = normalized.resolvedStrength().percent,
            menuMotion = normalized.menuMotion && !normalized.reducedMotion,
            motionSupported = true,
        )
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = remember(baseDensity, normalized.appFontScale) {
        Density(baseDensity.density, baseDensity.fontScale * normalized.appFontScale)
    }
    val windowDpSize = LocalWindowInfo.current.containerDpSize
    val windowChrome = remember(windowDpSize) {
        UiWindowChrome(windowDpSize = windowDpSize, safeDrawingInsets = WindowInsets(0, 0, 0, 0))
    }
    val selectionColors = remember(base.material.primary) {
        TextSelectionColors(
            handleColor = base.material.primary,
            backgroundColor = base.material.primary.copy(alpha = 0.28f),
        )
    }
    val layoutDirection = appLayoutDirection(rtl)

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalAppFontScale provides normalized.appFontScale,
        LocalChatFontScale provides normalized.chatFontScale,
        LocalLanguageVersion provides languageVersion,
        LocalLayoutDirection provides layoutDirection,
        LocalBaseScheme provides base,
        LocalChatScheme provides chat,
        LocalIsDarkTheme provides darkTheme,
        LocalUiSurfaceConfig provides surfaceConfig,
        LocalUiHaptics provides NoOpUiHaptics,
        LocalReducedMotion provides normalized.reducedMotion,
        LocalUiWindowChrome provides windowChrome,
        LocalUiBackHandler provides DesktopBackHandler,
        LocalUiPopupDelegate provides DefaultUiPopupDelegate,
        LocalUiSelectionHost provides DesktopUiSelectionHost,
        LocalAgentLogoPainter provides DesktopAgentLogoPainter,
        LocalTalkBackOn provides false,
        LocalTextSelectionColors provides selectionColors,
    ) {
        EtaSurface(base) {
            DesktopBackdropWindow(surfaceConfig = surfaceConfig, content = content)
        }
    }
}

/**
 * Wraps chat message content so it scales strictly by `chatFontScale`, independent of `appFontScale`
 * (matching Android's `AppFontScale.forMessages` contract).
 */
@Composable
internal fun ChatTextScaleScope(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    val appScale = LocalAppFontScale.current
    val chatScale = LocalChatFontScale.current
    val messageDensity = remember(density, appScale, chatScale) {
        Density(density.density, FontScaleDefaults.forMessages(density.fontScale, appScale, chatScale))
    }
    CompositionLocalProvider(LocalDensity provides messageDensity, content = content)
}
