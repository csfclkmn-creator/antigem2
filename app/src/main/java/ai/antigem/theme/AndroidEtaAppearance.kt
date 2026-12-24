package ai.antigem.theme

import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.platformDynamicColors

internal fun EtaAppearance.save(prefs: SharedPreferences) {
    // A single edit makes the version and the complete selection durable together.
    prefs.edit().putBoolean("eta_monet", monet)
        .putString("eta_palette", palette.name.lowercase())
        .putString("eta_accent", accent.name.lowercase())
        .putBoolean("eta_black", pureBlack)
        .putInt("eta_version", 1).apply()
}

@Composable
internal fun EtaAppearance.controller(dark: Boolean, system: Boolean): ThemeController {
    val needsDynamic = monet && accent == Accent.SYSTEM &&
        Build.VERSION.SDK_INT >= 31 && palette != Palette.TONAL_SPOT
    val dynamicPrimary = if (needsDynamic) platformDynamicColors(dark).primary else Color.Unspecified
    return rememberController(dark = dark, system = system, sdk = Build.VERSION.SDK_INT) { dynamicPrimary }
}
