package ai.antigem.desktop.shell

import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.desktop.profile.DesktopThemeMode
import ai.antigem.i18n.L
import ai.antigem.theme.Accent
import ai.antigem.theme.FontOption
import ai.antigem.theme.GlassStrength
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.Palette
import ai.antigem.theme.label
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.ChatSymbolButton
import ai.antigem.ui.components.LocalMenuEntry
import ai.antigem.ui.components.rememberChatAnchor
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.ColorLens
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FontDownload
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.MotionPhotosOff
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material.icons.outlined.SlowMotionVideo
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune

private val appScaleStops = listOf(0.85f, 1.0f, 1.15f, 1.30f)
private val chatScaleStops = listOf(0.85f, 1.0f, 1.20f, 1.40f)
private val desktopFontOptions = listOf(
    FontOption.DEFAULT,
    FontOption.SERIF,
    FontOption.MONO,
    FontOption.JETBRAINS,
)

private fun FontOption.label(): String = when (this) {
    FontOption.DEFAULT -> L.common.default
    FontOption.SERIF -> L.settings.fonts.serif
    FontOption.MONO -> L.settings.fonts.mono
    FontOption.JETBRAINS -> L.settings.fonts.jetbrains
    FontOption.FILE -> L.settings.fonts.imported
}

private fun GlassStrength.label(): String = when (this) {
    GlassStrength.LIGHT -> L.settings.themeQuick.light
    GlassStrength.STANDARD -> L.settings.alpha.standard
    GlassStrength.STRONG -> L.settings.alpha.strong
}

private fun nextStop(current: Float, stops: List<Float>): Float {
    val idx = stops.indexOfFirst { kotlin.math.abs(it - current) < 0.02f }
    return stops[(idx + 1) % stops.size]
}

private fun <E : Enum<E>> nextEnum(current: E, values: List<E>): E {
    val idx = values.indexOf(current)
    return values[(idx + 1) % values.size]
}

/**
 * Anchored desktop Appearance dropdown powered by shared [ChatDropdownMenu] / [ChatMenuHost].
 * Supports full pointer and keyboard (`Tab` / `Up` / `Down` / `Escape`) navigation with focus return.
 */
@Composable
internal fun AppearanceMenuButton(
    prefs: DesktopAppearancePrefs,
    onChange: (DesktopAppearancePrefs) -> Unit,
    backdrop: Backdrop? = null,
) {
    val anchor = rememberChatAnchor("desktop-appearance")
    var expanded by remember(anchor) { mutableStateOf(false) }
    val surfaceConfig = LocalUiSurfaceConfig.current

    ChatSymbolButton(
        symbol = MiuixIcons.Symbol.Tune,
        label = L.settings.dialog.appearance,
        onClick = { expanded = !expanded },
        backdrop = backdrop,
        anchor = anchor,
    )

    ChatDropdownMenu(
        anchor = anchor,
        expanded = expanded,
        onDismissRequest = { expanded = false },
        maxWidth = 340.dp,
        maxHeight = 520.dp,
    ) {
        val menuEntry = LocalMenuEntry.current
        fun update(next: DesktopAppearancePrefs) {
            // Keep the quick appearance menu interactive across repeated toggles without locking out outside dismissal.
            menuEntry?.accepted = false
            onChange(next)
        }

        MenuSectionLabel(L.settings.eta.colors)
        ChatMenuRow(
            label = L.settings.eta.system,
            icon = Icons.Outlined.SettingsBrightness,
            active = prefs.themeMode == DesktopThemeMode.SYSTEM,
        ) { update(prefs.copy(themeMode = DesktopThemeMode.SYSTEM)) }
        ChatMenuRow(
            label = L.settings.themeQuick.light,
            icon = Icons.Outlined.LightMode,
            active = prefs.themeMode == DesktopThemeMode.LIGHT,
        ) { update(prefs.copy(themeMode = DesktopThemeMode.LIGHT)) }
        ChatMenuRow(
            label = L.settings.themeQuick.dark,
            icon = Icons.Outlined.DarkMode,
            active = prefs.themeMode == DesktopThemeMode.DARK,
        ) { update(prefs.copy(themeMode = DesktopThemeMode.DARK)) }

        ChatMenuDivider()
        ChatMenuRow(
            label = L.settings.eta.monet,
            icon = Icons.Outlined.AutoAwesome,
            detail = if (prefs.monet) "${prefs.resolvedPalette().label} · ${prefs.resolvedAccent().label}" else null,
            active = prefs.monet,
        ) { update(prefs.copy(monet = !prefs.monet)) }
        if (prefs.monet) {
            ChatMenuRow(
                label = L.settings.eta.palette,
                icon = Icons.Outlined.Palette,
                detail = prefs.resolvedPalette().label,
            ) {
                val next = nextEnum(prefs.resolvedPalette(), Palette.entries)
                update(prefs.copy(palette = next.name.lowercase()))
            }
            ChatMenuRow(
                label = L.settings.eta.accent,
                icon = Icons.Outlined.ColorLens,
                detail = prefs.resolvedAccent().label,
            ) {
                val next = nextEnum(prefs.resolvedAccent(), Accent.entries)
                update(prefs.copy(accent = next.name.lowercase()))
            }
            ChatMenuRow(
                label = L.settings.eta.black,
                icon = Icons.Outlined.Contrast,
                active = prefs.pureBlack,
            ) { update(prefs.copy(pureBlack = !prefs.pureBlack)) }
        }

        ChatMenuDivider()
        MenuSectionLabel(L.settings.eta.textSize)
        ChatMenuRow(
            label = L.settings.dialog.appTextSize,
            icon = Icons.Outlined.FormatSize,
            detail = "${(prefs.appFontScale * 100).roundToInt()}%",
        ) {
            update(prefs.copy(appFontScale = nextStop(prefs.appFontScale, appScaleStops)))
        }
        ChatMenuRow(
            label = L.settings.dialog.chatTextSize,
            icon = Icons.Outlined.FormatSize,
            detail = "${(prefs.chatFontScale * 100).roundToInt()}%",
        ) {
            update(prefs.copy(chatFontScale = nextStop(prefs.chatFontScale, chatScaleStops)))
        }
        ChatMenuRow(
            label = L.settings.fonts.app,
            icon = Icons.Outlined.FontDownload,
            detail = prefs.resolvedAppFont().label(),
        ) {
            val next = nextEnum(prefs.resolvedAppFont(), desktopFontOptions)
            update(prefs.copy(appFont = next.name))
        }
        ChatMenuRow(
            label = L.settings.fonts.chat,
            icon = Icons.Outlined.FontDownload,
            detail = prefs.resolvedChatFont().label(),
        ) {
            val next = nextEnum(prefs.resolvedChatFont(), desktopFontOptions)
            update(prefs.copy(chatFont = next.name))
        }

        ChatMenuDivider()
        MenuSectionLabel(L.settings.alpha.glass)
        ChatMenuRow(
            label = L.settings.eta.effects,
            icon = Icons.Outlined.BlurOn,
            detail = if (surfaceConfig.effectsAvailable) {
                if (prefs.blurEffects) prefs.resolvedStrength().label() else L.settings.alpha.solid
            } else L.settings.alpha.solid,
            active = surfaceConfig.live,
            enabled = surfaceConfig.effectsAvailable,
        ) { update(prefs.copy(blurEffects = !prefs.blurEffects)) }
        if (surfaceConfig.live) {
            ChatMenuRow(
                label = L.settings.alpha.strength,
                icon = Icons.Outlined.Tune,
                detail = prefs.resolvedStrength().label(),
            ) {
                val next = nextEnum(prefs.resolvedStrength(), GlassStrength.entries)
                update(prefs.copy(glassStrength = next.name))
            }
        }
        ChatMenuRow(
            label = L.settings.alpha.motion,
            icon = Icons.Outlined.SlowMotionVideo,
            active = prefs.menuMotion && !prefs.reducedMotion,
            enabled = !prefs.reducedMotion,
        ) { update(prefs.copy(menuMotion = !prefs.menuMotion)) }
        ChatMenuRow(
            label = L.pets.packs.motion,
            icon = Icons.Outlined.MotionPhotosOff,
            detail = if (prefs.reducedMotion) L.settings.alpha.solid else L.settings.alpha.standard,
            active = prefs.reducedMotion,
        ) { update(prefs.copy(reducedMotion = !prefs.reducedMotion)) }
    }
}

@Composable
private fun MenuSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
    )
}
