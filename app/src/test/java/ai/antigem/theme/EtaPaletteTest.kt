package ai.antigem.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

@RunWith(Parameterized::class)
internal class EtaPaletteTest(private val palette: Palette, private val accent: Accent) {
    companion object {
        private val styles = listOf(
            ThemePaletteStyle.TonalSpot, ThemePaletteStyle.Neutral, ThemePaletteStyle.Vibrant,
            ThemePaletteStyle.Expressive, ThemePaletteStyle.Rainbow, ThemePaletteStyle.FruitSalad,
            ThemePaletteStyle.Monochrome, ThemePaletteStyle.Fidelity, ThemePaletteStyle.Content, ThemePaletteStyle.Cmf
        )
        private val seeds = listOf(
            null, Color(0xFF4285F4), Color(0xFF7C4DFF), Color(0xFFE91E63), Color(0xFFEA4335),
            Color(0xFFFF5722), Color(0xFFFBBC04), Color(0xFF34A853), Color(0xFF00BCD4)
        )

        @JvmStatic
        @Parameterized.Parameters(name = "{0} / {1}")
        fun cases() = Palette.entries.flatMap { palette ->
            Accent.entries.map { accent -> arrayOf<Any>(palette, accent) }
        }
    }

    @Test fun resolveSavedMonetChoice() {
        val appearance = EtaAppearance.read(mapOf(
            "eta_monet" to true, "eta_palette" to palette.name.lowercase(), "eta_accent" to accent.name.lowercase()
        ))
        assertEquals(styles[palette.ordinal], appearance.palette.style)
        assertEquals(ColorSchemeMode.MonetSystem, appearance.colorMode(dark = false, system = true))
        assertEquals(ColorSchemeMode.MonetDark, appearance.colorMode(dark = true, system = false))
        assertEquals(ColorSchemeMode.MonetLight, appearance.colorMode(dark = false, system = false))
        val explicit = seeds[accent.ordinal]
        assertEquals(explicit ?: Color(0xFF4285F4), appearance.seedColor(30) { error("Dynamic colors on API 30") })
        val needsPrimary = accent == Accent.SYSTEM && palette != Palette.TONAL_SPOT
        val primary = Color(0xFF123456)
        var requests = 0
        val seed = appearance.seedColor(31) { requests++; primary }
        assertEquals(if (needsPrimary) primary else explicit, seed)
        assertEquals(if (needsPrimary) 1 else 0, requests)
    }
}
