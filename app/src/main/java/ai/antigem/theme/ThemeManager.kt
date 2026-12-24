package ai.antigem.theme

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Android compatibility wrapper around [SharedThemeState] for widgets, terminal, mini apps and AppColors. */
object ThemeManager {
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    internal val appearance get() = SharedThemeState.appearance
    val isDark get() = SharedThemeState.isDark
    val lightId get() = SharedThemeState.lightId
    val darkId get() = SharedThemeState.darkId

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        appContext = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("app_themes", Context.MODE_PRIVATE)
        prefs = p
        // Leave legacy IDs, presets and files dormant, including on repeated restores.
        SharedThemeState.setAppearance(EtaAppearance.restore(p.all) { it.save(p) })
        SharedThemeState.setInitialDark(
            when (mode()) {
                "LIGHT" -> false
                "DARK" -> true
                else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }
        )
    }

    internal fun update(value: EtaAppearance) {
        prefs?.let { value.save(it) }
        SharedThemeState.setAppearance(value)
    }

    internal fun publish(day: AppTheme, night: AppTheme, useDark: Boolean) =
        SharedThemeState.publish(day, night, useDark)

    fun all() = SharedThemeState.all()
    fun themeFor(dark: Boolean) = SharedThemeState.themeFor(dark)
    val current get() = SharedThemeState.current

    fun find(idOrName: String?): AppTheme? = SharedThemeState.find(idOrName)

    val colors: ThemeColors get() = SharedThemeState.colors

    fun schemeOf(theme: AppTheme): ColorScheme = SharedThemeState.schemeOf(theme)

    /** Every token of [theme] as ARGB (Material slots it leaves to Material's defaults included). */
    fun resolvedColors(theme: AppTheme): Map<String, Long> = SharedThemeState.resolvedColors(theme)

    fun select(theme: AppTheme): String {
        val mode = if (theme.dark) "DARK" else "LIGHT"
        setMode(mode)
        return mode
    }

    /** The app's theme mode: "SYSTEM", "LIGHT" or "DARK" (the same setting as Settings → Themes). */
    fun setMode(mode: String) {
        val ctx = appContext ?: return
        io.launch { runCatching { ai.antigem.data.preferences.AuthPreferences(ctx).saveThemeMode(mode) } }
    }

    /**
     * Tells Android the app's own light / dark mode (Android 12+), so the startup splash and system dialogs match it
     * even when it differs from the phone's setting. Only calls the system when the mode really changed.
     */
    fun syncSystemNightMode(mode: String) {
        val ctx = appContext ?: return
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val want = when (mode) {
            "DARK" -> android.app.UiModeManager.MODE_NIGHT_YES
            "LIGHT" -> android.app.UiModeManager.MODE_NIGHT_NO
            else -> android.app.UiModeManager.MODE_NIGHT_AUTO
        }
        if (prefs?.getInt("app_night_mode", -1) == want) return
        runCatching {
            ctx.getSystemService(android.app.UiModeManager::class.java)?.setApplicationNightMode(want)
            prefs?.edit()?.putInt("app_night_mode", want)?.apply()
        }
    }

    fun mode(): String = appContext?.let { ai.antigem.data.preferences.readThemeModeSync(it) } ?: "SYSTEM"
}
