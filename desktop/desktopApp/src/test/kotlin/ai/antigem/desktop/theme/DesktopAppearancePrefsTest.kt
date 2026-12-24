package ai.antigem.desktop.theme

import ai.antigem.desktop.profile.Access
import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.desktop.profile.DesktopRoots
import ai.antigem.desktop.profile.DesktopThemeMode
import ai.antigem.desktop.profile.Preferences
import ai.antigem.theme.Accent
import ai.antigem.theme.FontOption
import ai.antigem.theme.FontScaleDefaults
import ai.antigem.theme.GlassStrength
import ai.antigem.theme.Palette
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopAppearancePrefsTest {
    @Rule
    @JvmField
    val temp = TemporaryFolder()

    private fun testPrefs(): Pair<DesktopRoots, Preferences> {
        val base = temp.newFolder("desktop-roots").toPath()
        val roots = DesktopRoots(
            config = base.resolve("config"),
            data = base.resolve("data"),
            cache = base.resolve("cache"),
            temporary = base.resolve("tmp"),
        )
        return roots to Preferences(roots)
    }

    @Test
    fun roundTripAtomicSaveReloadAndRevisionCheck() = runBlocking {
        val (_, preferences) = testPrefs()
        val file = preferences.appearance()

        assertEquals(Access.Problem.MISSING, file.read())

        val initial = DesktopAppearancePrefs(
            themeMode = DesktopThemeMode.DARK,
            monet = true,
            palette = Palette.EXPRESSIVE.name.lowercase(),
            accent = Accent.PURPLE.name.lowercase(),
            pureBlack = true,
            appFontScale = 1.15f,
            chatFontScale = 1.25f,
            blurEffects = true,
            glassStrength = GlassStrength.STRONG.name,
            menuMotion = false,
            reducedMotion = true,
            appFont = FontOption.SERIF.name,
            chatFont = FontOption.JETBRAINS.name,
        )

        val created = file.save(expectedRevision = null, value = initial)
        assertTrue(created is Access.Ready)
        val firstRevision = (created as Access.Ready).value.revision

        val reloaded = file.read()
        assertTrue(reloaded is Access.Ready)
        assertEquals(initial, (reloaded as Access.Ready).value.preferences)

        // Writing with stale/null revision must fail instead of clobbering.
        assertEquals(Access.Problem.STALE, file.save(expectedRevision = null, value = initial.copy(pureBlack = false)))
        assertEquals(Access.Problem.STALE, file.save(expectedRevision = "wrong-rev", value = initial.copy(pureBlack = false)))

        val updatedValue = initial.copy(themeMode = DesktopThemeMode.LIGHT, pureBlack = false)
        val updated = file.save(expectedRevision = firstRevision, value = updatedValue)
        assertTrue(updated is Access.Ready)
        assertEquals(updatedValue, (file.read() as Access.Ready).value.preferences)
    }

    @Test
    fun corruptFileReportsCorruptInsteadOfCrashing() = runBlocking {
        val (roots, preferences) = testPrefs()
        Files.createDirectories(roots.config)
        Files.write(roots.config.resolve("appearance.prefs"), byteArrayOf(1, 2, 3, 4, 5))

        assertEquals(Access.Problem.CORRUPT, preferences.appearance().read())
    }

    @Test
    fun invalidValuesAreRejectedOnSaveAndClampedByNormalize() = runBlocking {
        val (_, preferences) = testPrefs()
        val invalid = DesktopAppearancePrefs(
            themeMode = "NEON",
            palette = "unknown_palette",
            accent = "unknown_accent",
            appFontScale = 9.0f,
            chatFontScale = 0.05f,
            glassStrength = "ULTRA",
            appFont = "COMIC",
            chatFont = "PAPYRUS",
        )
        assertFalse(invalid.isValid())
        assertEquals(Access.Problem.STALE, preferences.appearance().save(null, invalid))

        val normalized = invalid.normalized()
        assertTrue(normalized.isValid())
        assertEquals(DesktopThemeMode.SYSTEM, normalized.themeMode)
        assertEquals(Palette.TONAL_SPOT, normalized.resolvedPalette())
        assertEquals(Accent.SYSTEM, normalized.resolvedAccent())
        assertEquals(FontScaleDefaults.APP_MAX, normalized.appFontScale, 0.0001f)
        assertEquals(FontScaleDefaults.CHAT_MIN, normalized.chatFontScale, 0.0001f)
        assertEquals(GlassStrength.STANDARD, normalized.resolvedStrength())
        assertEquals(FontOption.DEFAULT, normalized.resolvedAppFont())
        assertEquals(FontOption.DEFAULT, normalized.resolvedChatFont())
    }
}
