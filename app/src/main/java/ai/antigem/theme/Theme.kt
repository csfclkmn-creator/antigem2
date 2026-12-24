package ai.antigem.theme

import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.ui.components.AndroidAgentLogoPainter
import ai.antigem.ui.components.AppDropdownMenu
import ai.antigem.ui.components.LocalAgentLogoPainter
import ai.antigem.ui.components.overlayReady
import ai.antigem.ui.foundation.LocalReducedMotion
import ai.antigem.ui.foundation.LocalUiBackHandler
import ai.antigem.ui.foundation.LocalUiHaptics
import ai.antigem.ui.foundation.LocalUiPopupDelegate
import ai.antigem.ui.foundation.LocalUiSelectionHost
import ai.antigem.ui.foundation.LocalUiWindowChrome
import ai.antigem.ui.foundation.UiBackHandlerDelegate
import ai.antigem.ui.foundation.UiHaptics
import ai.antigem.ui.foundation.UiPopupDelegate
import ai.antigem.ui.foundation.UiSelectionHost
import ai.antigem.ui.foundation.UiWindowChrome
import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Composable
fun isSystemInDarkThemeRobust(): Boolean {
    val context = LocalContext.current
    val composeIsDark = isSystemInDarkTheme()

    var secureNightMode by remember {
        mutableIntStateOf(
            try {
                Settings.Secure.getInt(context.contentResolver, "ui_night_mode", -1)
            } catch (e: Exception) {
                -1
            }
        )
    }

    DisposableEffect(context) {
        val uri = Settings.Secure.getUriFor("ui_night_mode")
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                try {
                    secureNightMode = Settings.Secure.getInt(context.contentResolver, "ui_night_mode", -1)
                } catch (e: Exception) {
                    // Ignore
                }
            }
        }
        try {
            context.contentResolver.registerContentObserver(uri, false, observer)
        } catch (e: Exception) {
            // Ignore
        }
        onDispose {
            try {
                context.contentResolver.unregisterContentObserver(observer)
            } catch (e: Exception) {
                // Ignore
            }
        }
    }

    val uiModeManager = remember(context) {
        context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    }
    val isMgrDark = uiModeManager?.nightMode == UiModeManager.MODE_NIGHT_YES

    return when {
        secureNightMode == 2 -> true
        secureNightMode == 1 -> false
        isMgrDark -> true
        else -> composeIsDark
    }
}

@Composable
internal fun baseScheme(appearance: EtaAppearance, dark: Boolean, system: Boolean): EtaScheme =
    buildBaseScheme(
        appearance = appearance,
        dark = dark,
        controller = appearance.controller(dark, system),
        languageVersion = ai.antigem.i18n.LanguageManager.version,
    )

private class AndroidUiHaptics(private val feedback: HapticFeedback) : UiHaptics {
    override fun menuOpen() = feedback.performHapticFeedback(HapticFeedbackType.ContextClick)
    override fun confirm() = feedback.performHapticFeedback(HapticFeedbackType.Confirm)
    override fun longPress() = feedback.performHapticFeedback(HapticFeedbackType.LongPress)
    override fun toggle(on: Boolean) = feedback.performHapticFeedback(
        if (on) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff
    )
    override fun tick() = feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

private val AndroidUiBackHandler = UiBackHandlerDelegate { enabled, onBack ->
    BackHandler(enabled, onBack)
}

private object AndroidUiPopupDelegate : UiPopupDelegate {
    @Composable
    override fun overlayReady(dismissIme: Boolean, onDismissRequest: () -> Unit): Boolean =
        ai.antigem.ui.components.overlayReady(dismissIme, onDismissRequest)

    @Composable
    override fun FallbackDropdownMenu(
        expanded: Boolean,
        onDismissRequest: () -> Unit,
        maxWidth: Dp,
        maxHeight: Dp,
        content: @Composable ColumnScope.() -> Unit,
    ) {
        AppDropdownMenu(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
            modifier = Modifier.sizeIn(maxWidth = maxWidth, maxHeight = maxHeight),
            content = content,
        )
    }
}

private class AndroidUiSelectionHost(private val context: Context) : UiSelectionHost {
    override fun copyText(label: String, text: String, sensitive: Boolean): Boolean =
        SafeClipboard.copy(context, label, text, sensitive)
}

/** For secondary windows without a chat view model. */
@Composable
internal fun savedDarkMode(): Boolean {
    val context = LocalContext.current.applicationContext
    val prefs = remember(context) { ai.antigem.data.preferences.AuthPreferences(context) }
    val mode by prefs.themeMode.collectAsState(initial = remember(prefs) { prefs.getThemeModeSync() })
    val system = isSystemInDarkThemeRobust()
    return when (mode) {
        "DARK" -> true
        "LIGHT" -> false
        else -> system
    }
}

@Composable
fun GeminiTheme(
    darkTheme: Boolean = savedDarkMode(),
    content: @Composable () -> Unit
) {
    CustomFonts.bindThemeFonts()
    val appearance = ThemeManager.appearance
    val system = ThemeManager.mode() == "SYSTEM"
    val day = baseScheme(appearance, false, system)
    val night = baseScheme(appearance, true, system)
    val base = if (darkTheme) night else day
    val chat = remember(base, appearance) {
        EtaScheme(base.colors.homeChat(appearance, darkTheme), darkTheme, base.theme.name)
    }
    ThemeManager.publish(day.theme, night.theme, darkTheme)
    val themeColors = ThemeManager.colors
    SideEffect { ThemeTerminal.apply(themeColors) }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val activity = view.context as? Activity
        if (activity != null && activity !is ai.antigem.ui.bubble.FloatingChatActivity) {
            SideEffect {
                val window = activity.window
                val colorScheme = if (activity is ai.antigem.MainActivity) chat.material else base.material
                // Transparent, not the theme colour: the app paints its own background behind the status bar
                // (edge-to-edge), so the drawer and its scrim can extend over it. On targetSdk 28 an opaque colour
                // is drawn on top of the app and hid the top of the drawer.
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = colorScheme.surface.toArgb()
                // what shows behind the app during transitions: the theme, not the white splash layer
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(colorScheme.surface.toArgb()))
                val insetsController = WindowCompat.getInsetsController(window, view)
                insetsController.isAppearanceLightStatusBars = !darkTheme
                insetsController.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // the app language (Settings → Language, or language_mcp): a new value redraws every screen once in the new
    // language, keeping its state; the layout direction always follows the app language (never the phone's system RTL)
    val languageVersion = ai.antigem.i18n.LanguageManager.version
    val rtl = ai.antigem.i18n.LanguageManager.isRtl
    if (!view.isInEditMode) {
        SideEffect { ai.antigem.i18n.syncViewLayoutDirection(view, rtl) }
    }
    // Compose's own copies (selected text, text fields) skip text too big for the clipboard instead of crashing
    val context = androidx.compose.ui.platform.LocalContext.current
    val platformClipboard = androidx.compose.ui.platform.LocalClipboard.current
    val safeClipboard = androidx.compose.runtime.remember(context, platformClipboard) {
        if (platformClipboard is ai.antigem.data.clipboard.SafeComposeClipboard) platformClipboard
        else ai.antigem.data.clipboard.SafeComposeClipboard(context, platformClipboard)
    }
    val layoutDirection = ai.antigem.i18n.appLayoutDirection(rtl)
    val hapticFeedback = LocalHapticFeedback.current
    val uiHaptics = remember(hapticFeedback) { AndroidUiHaptics(hapticFeedback) }
    val reducedMotion = (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) <= 0f
    val config = LocalConfiguration.current
    val safeDrawing = WindowInsets.safeDrawing
    val windowChrome = remember(config.screenWidthDp, config.screenHeightDp, safeDrawing) {
        UiWindowChrome(DpSize(config.screenWidthDp.dp, config.screenHeightDp.dp), safeDrawing)
    }
    val selectionHost = remember(context) { AndroidUiSelectionHost(context) }
    val surfaceConfig = ModernUi.surfaceConfig(available = ModernUi.effectsAvailable(view))
    CompositionLocalProvider(
        // AntiGem owns the window insets listeners, including IME animation callbacks.
        top.yukonga.miuix.kmp.theme.LocalDisplayCutoutFixEnabled provides false,
        LocalBaseScheme provides base,
        LocalChatScheme provides chat,
        LocalIsDarkTheme provides darkTheme,
        LocalUiSurfaceConfig provides surfaceConfig,
        LocalUiHaptics provides uiHaptics,
        LocalReducedMotion provides reducedMotion,
        LocalUiWindowChrome provides windowChrome,
        LocalUiBackHandler provides AndroidUiBackHandler,
        LocalUiPopupDelegate provides AndroidUiPopupDelegate,
        LocalUiSelectionHost provides selectionHost,
        LocalAgentLogoPainter provides AndroidAgentLogoPainter,
        ai.antigem.i18n.LocalLanguageVersion provides languageVersion,
        androidx.compose.ui.platform.LocalClipboard provides safeClipboard,
        androidx.compose.ui.platform.LocalLayoutDirection provides layoutDirection
    ) {
        EtaSurface(base, content)
    }
}
