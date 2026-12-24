package ai.antigem.theme

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Test

class EtaMigrationTest {
    @Test fun restoreTwiceKeepsLegacyPreferencesAndSavesTheWholeSelection() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "eta-migration-${UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        try {
            prefs.edit().putString("light_id", "antigem_light").putString("dark_id", "custom_night")
                .putString("chat_wallpaper_mode", "picture").putBoolean("eta_black", true)
                .putString("eta_palette", "fidelity").putString("eta_accent", "pink").apply()
            val original = prefs.all
            val expected = EtaAppearance(false, Palette.FIDELITY, Accent.PINK, true)
            assertEquals(expected, EtaAppearance.restore(original) { it.save(prefs) })
            val saved = prefs.all
            assertEquals(1, saved["eta_version"])
            assertEquals(false, saved["eta_monet"])
            original.forEach { (key, value) -> assertEquals(key, value, saved[key]) }
            assertEquals(expected, EtaAppearance.restore(saved) { error("Already migrated") })
            assertEquals(saved, prefs.all)
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}
