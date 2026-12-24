package ai.antigem.desktop.theme

import ai.antigem.desktop.profile.DesktopAppearancePrefs
import ai.antigem.domain.model.AgentKind
import ai.antigem.theme.ChatMono
import ai.antigem.theme.ChatType
import ai.antigem.theme.FontOption
import ai.antigem.theme.MAX_FONT_BYTES
import ai.antigem.theme.ThemeFonts
import ai.antigem.theme.hasValidFontHeader
import ai.antigem.theme.hasValidFontSize
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DesktopFontsTest {
    @Rule
    @JvmField
    val temp = TemporaryFolder()

    @Rule
    @JvmField
    val compose = createComposeRule()

    @Test
    fun bundledJetBrainsMonoAndLicensesAndLogosArePackaged() {
        val regular = DesktopFonts.loadBundledResourceBytes("/fonts/jetbrains_mono_regular.ttf")
        val bold = DesktopFonts.loadBundledResourceBytes("/fonts/jetbrains_mono_bold.ttf")
        assertNotNull("Bundled JetBrains Mono Regular must be packaged", regular)
        assertNotNull("Bundled JetBrains Mono Bold must be packaged", bold)
        assertTrue(hasValidFontSize(regular!!.size.toLong()))
        assertTrue(hasValidFontHeader(regular))
        assertTrue(hasValidFontSize(bold!!.size.toLong()))
        assertTrue(hasValidFontHeader(bold))

        for (license in listOf("eta-GPL-3.0.txt", "eta-ui.txt", "jetbrains-mono-OFL.txt", "miuix-Apache-2.0.txt")) {
            val bytes = DesktopFonts.loadBundledResourceBytes("/licenses/$license")
            assertNotNull("Missing packaged license /licenses/$license", bytes)
            assertTrue(bytes!!.isNotEmpty())
        }

        for (kind in listOf(AgentKind.AGY, AgentKind.CLAUDE, AgentKind.CODEX, AgentKind.DSH)) {
            val bmp = DesktopAgentLogoPainter.loadBitmap(kind, onDark = false)
            assertNotNull("Logo bitmap for $kind must decode", bmp)
            assertTrue(bmp!!.width > 0 && bmp.height > 0)
        }
        assertNotNull(DesktopAgentLogoPainter.loadBitmap(AgentKind.OPENCODE, onDark = true))
        assertNotNull(DesktopAgentLogoPainter.loadBitmap(AgentKind.OPENCODE, onDark = false))
        assertNull(DesktopAgentLogoPainter.loadBitmap(AgentKind.LOCAL, onDark = false))
    }

    @Test
    fun sfntHeaderAndSizeValidationAcceptsValidMagicAndRejectsMalformedData() {
        assertTrue(hasValidFontHeader(byteArrayOf(0x00, 0x01, 0x00, 0x00)))
        assertTrue(hasValidFontHeader("OTTO".toByteArray()))
        assertTrue(hasValidFontHeader("true".toByteArray()))
        assertTrue(hasValidFontHeader("ttcf".toByteArray()))
        assertTrue(hasValidFontHeader("typ1".toByteArray()))

        assertFalse(hasValidFontHeader(byteArrayOf()))
        assertFalse(hasValidFontHeader(byteArrayOf(0x00, 0x01, 0x00)))
        assertFalse(hasValidFontHeader("PNG!".toByteArray()))
        assertFalse(hasValidFontSize(0L))
        assertFalse(hasValidFontSize(11L))
        assertTrue(hasValidFontSize(12L))
        assertTrue(hasValidFontSize(MAX_FONT_BYTES))
        assertFalse(hasValidFontSize(MAX_FONT_BYTES + 1))
    }

    @Test
    fun customFontLoadsValidTtfAndFallsBackSafelyForMissingOrCorruptFiles() {
        val regularBytes = requireNotNull(DesktopFonts.loadBundledResourceBytes("/fonts/jetbrains_mono_regular.ttf"))
        val validFile = File(temp.root, "valid-jb.ttf").apply { writeBytes(regularBytes) }
        val corruptFile = File(temp.root, "corrupt.ttf").apply { writeBytes(byteArrayOf(0x00, 0x01, 0x00, 0x00, 1, 2, 3, 4, 5, 6, 7, 8, 9)) }
        val nonFontFile = File(temp.root, "not-a-font.txt").apply { writeText("hello world this is not a font file") }
        val missingFile = File(temp.root, "does-not-exist.ttf")

        assertNotNull(DesktopFonts.loadCustomFont(validFile.absolutePath))
        assertNull(DesktopFonts.loadCustomFont(corruptFile.absolutePath))
        assertNull(DesktopFonts.loadCustomFont(nonFontFile.absolutePath))
        assertNull(DesktopFonts.loadCustomFont(missingFile.absolutePath))

        assertEquals(FontFamily.Default, DesktopFonts.resolveFamily(FontOption.FILE, missingFile.absolutePath))
        assertEquals(FontFamily.Default, DesktopFonts.resolveFamily(FontOption.FILE, corruptFile.absolutePath))

        DesktopFonts.apply(
            DesktopAppearancePrefs(
                appFont = FontOption.SERIF.name,
                chatFont = FontOption.JETBRAINS.name,
            )
        )
        assertEquals(FontFamily.Serif, ThemeFonts.appFamily)
        assertEquals(DesktopFonts.jetBrainsMono, ThemeFonts.chatFamily)
        assertEquals(DesktopFonts.jetBrainsMono, ChatMono)
        assertEquals(DesktopFonts.jetBrainsMono, ChatType.answer.code.fontFamily)

        // Reset back to defaults so subsequent tests start cleanly.
        DesktopFonts.apply(DesktopAppearancePrefs())
    }

    @Test
    fun shapesLatinCjkArabicRtlAndEmojiWithOsFallback() {
        DesktopFonts.ensureBound()
        var latinWidth = 0
        var cjkWidth = 0
        var arabicWidth = 0
        var emojiWidth = 0
        var codeWidth = 0

        compose.setContent {
            val measurer = rememberTextMeasurer()
            latinWidth = measurer.measure("Hello AntiGem", TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp)).size.width
            cjkWidth = measurer.measure("日本語テスト 中文测试", TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp)).size.width
            arabicWidth = measurer.measure("مرحبا بالعالم", TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp)).size.width
            emojiWidth = measurer.measure("🚀 ✅ 🎨", TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp)).size.width
            codeWidth = measurer.measure("val x = 42 // 日本語", TextStyle(fontFamily = ChatMono, fontSize = 13.sp)).size.width
        }
        compose.waitForIdle()

        assertTrue("Latin text must shape with positive width", latinWidth > 0)
        assertTrue("CJK fallback text must shape with positive width", cjkWidth > 0)
        assertTrue("Arabic RTL fallback text must shape with positive width", arabicWidth > 0)
        assertTrue("Emoji fallback text must shape with positive width", emojiWidth > 0)
        assertTrue("Bundled JetBrains Mono + fallback must shape with positive width", codeWidth > 0)
    }
}
