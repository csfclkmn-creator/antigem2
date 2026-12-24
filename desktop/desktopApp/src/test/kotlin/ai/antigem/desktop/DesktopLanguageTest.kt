package ai.antigem.desktop

import ai.antigem.i18n.I18n
import ai.antigem.i18n.L
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopLanguageTest {
    @get:Rule val folder = TemporaryFolder()
    private val source by lazy { LanguagePacks(folder.root.toPath()) }

    private fun pack(strings: String) = """
        {"format":"antigem-language","format_version":2,"code":"ar","rtl":true,
         "strings":{$strings}}
    """.trimIndent().encodeToByteArray()

    @After
    fun reset() {
        runBlocking { DesktopLanguage.apply("en", source) }
    }

    @Test
    fun switchAndEditWhileActive() = runBlocking {
        val initial = DesktopLanguage.state.version
        val bytes = pack("""
            "settings.setup.built":{"two":"two","few":"few {count}","other":"many {count}"},
            "settings.extensions.versions":"{hint}{incoming} {label} {old}",
            "settings.systemPages.cadence":"{unit} / {number}",
            "common.cancel":"إلغاء"
        """)
        assertTrue(DesktopLanguage.saveUserPack("custom", bytes, source))
        assertEquals(initial, DesktopLanguage.state.version)
        assertTrue(DesktopLanguage.apply("custom", source))
        assertEquals(DesktopLanguage.State("custom", true, initial + 1), DesktopLanguage.state)
        assertEquals("إلغاء", L.common.cancel)
        assertEquals("two", L.settings.setup.built(2))
        assertEquals("few 4", L.settings.setup.built(4))
        assertEquals("many 11", L.settings.setup.built(11))
        assertEquals("!2 app 1", L.settings.extensions.versions("1", "app", "2", "!"))
        assertEquals("days / 3", L.settings.systemPages.cadence(3, "days"))

        assertTrue(DesktopLanguage.saveUserPack("custom", pack("\"common.cancel\":\"edited\""), source))
        assertEquals(initial + 2, DesktopLanguage.state.version)
        assertEquals("edited", L.common.cancel)
        assertEquals("2 APKs built", L.settings.setup.built(2))
        assertTrue(DesktopLanguage.apply("en", source))
        assertNull(I18n.table)
        assertFalse(DesktopLanguage.state.rtl)
        assertEquals("Cancel", L.common.cancel)
        assertEquals("1 APK built", L.settings.setup.built(1))
    }

    @Test
    fun invalidSlotsAndProtectedLabelsFallBackIndividually() = runBlocking {
        source.saveUserPack("partial", pack("""
            "settings.systemPages.restoreReview":"untrusted",
            "settings.systemPages.cadence":"{unknown}",
            "settings.setup.built":{"one":"no other"},
            "settings.shell.antigem":{"other":"wrong kind"},
            "future.key":"ignored",
            "common.cancel":"valid"
        """))
        assertTrue(DesktopLanguage.apply("partial", source))
        assertEquals("Review destinations", L.settings.systemPages.restoreReview)
        assertEquals("every 5 days", L.settings.systemPages.cadence(5, "days"))
        assertEquals("1 APK built", L.settings.setup.built(1))
        assertEquals("AntiGem", L.settings.shell.antigem)
        assertEquals("valid", L.common.cancel)
    }

    @Test
    fun failedSwitchOrWriteKeepsThePreviousPack() = runBlocking {
        source.saveUserPack("custom", pack("\"common.cancel\":\"kept\""))
        assertTrue(DesktopLanguage.apply("custom", source))
        val before = DesktopLanguage.state
        assertFalse(DesktopLanguage.apply("../custom", source))
        assertFalse(DesktopLanguage.apply("repo.missing", source))
        assertFalse(DesktopLanguage.saveUserPack("custom", pack("\"a\":\"x\",\"a\":\"y\""), source))
        assertFalse(DesktopLanguage.saveUserPack("en", pack(""), source))
        assertEquals(before, DesktopLanguage.state)
        assertEquals("kept", L.common.cancel)
        assertTrue(DesktopLanguage.apply("custom", source))
        assertEquals("kept", L.common.cancel)
    }
}
