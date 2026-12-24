// Metrics adapted from Mangi-11/Eta 0fbbd4b, MarkdownStyle.kt and EtaFonts.kt,
// 2026-12-15, GPL-3.0. JetBrains Mono NL is distributed under the SIL OFL.
package ai.antigem.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

/** Null outside the feed so shared Markdown in Settings and the IDE keeps its own metrics. */
internal val LocalChatType = staticCompositionLocalOf<ChatType?> { null }

internal val ChatMono: FontFamily get() = ThemeFonts.monoFamily

private val centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

internal class ChatType private constructor(thinking: Boolean, family: FontFamily, mono: FontFamily) {
    val body = TextStyle(
        fontFamily = family,
        fontSize = if (thinking) 13.5.sp else 16.sp,
        lineHeight = if (thinking) 21.sp else 25.sp,
        letterSpacing = if (thinking) 0.sp else 0.1.sp,
        lineHeightStyle = centered,
        textDirection = TextDirection.Content
    )
    val code = TextStyle(
        fontFamily = mono, fontSize = if (thinking) 12.sp else 13.sp,
        lineHeight = if (thinking) 18.sp else 20.sp, lineHeightStyle = centered,
        textDirection = TextDirection.Ltr
    )
    val table = body.copy(fontSize = if (thinking) 13.sp else 14.sp, lineHeight = if (thinking) 19.sp else 21.sp)
    private val bold = body.copy(fontWeight = FontWeight.Bold)
    private val headings = if (thinking) listOf(bold.copy(fontSize = 14.sp)) else listOf(
        bold.copy(fontSize = 20.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
        bold.copy(fontSize = 18.sp, lineHeight = 26.sp, letterSpacing = (-0.1).sp),
        bold.copy(fontSize = 16.5.sp, lineHeight = 24.sp),
        bold.copy(fontSize = 16.sp, lineHeight = 24.sp)
    )
    fun heading(level: Int) = headings[(level - 1).coerceIn(headings.indices)]

    companion object {
        val answer by derivedStateOf { ChatType(false, ThemeFonts.chatFamily, ThemeFonts.monoFamily) }
        val thinking by derivedStateOf { ChatType(true, ThemeFonts.chatFamily, ThemeFonts.monoFamily) }
        val user by derivedStateOf {
            TextStyle(fontFamily = ThemeFonts.chatFamily, fontSize = 16.sp, lineHeight = 23.sp, lineHeightStyle = centered)
        }
        val editor by derivedStateOf { user.copy(lineHeight = 22.sp) }
        private fun interfaceStyle(style: TextStyle) = derivedStateOf { style.copy(fontFamily = ThemeFonts.appFamily) }

        val title by interfaceStyle(TextStyle(fontSize = 15.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold))
        val project by interfaceStyle(TextStyle(fontSize = 11.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.Normal))
        val effort by interfaceStyle(TextStyle(fontSize = 12.5.sp, lineHeight = 16.sp))
        val history by interfaceStyle(TextStyle(fontSize = 15.5.sp))
        val subtitle by interfaceStyle(TextStyle(fontSize = 12.sp))
        val section by interfaceStyle(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium))
    }
}
