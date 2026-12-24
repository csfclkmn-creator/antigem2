// Adapted from Mangi-11/Eta 0fbbd4b, MarkdownStyle.kt and MarkdownContent.kt,
// GPL-3.0, 2026-12-15. AntiGem keeps one lazy item per parsed block.
package ai.antigem.ui.components

import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface

@Immutable
internal data class MessageInk(val base: Color, val primary: Color, val dark: Boolean, val thinking: Boolean) {
    private fun tint(light: Float, night: Float) = base.copy(alpha = if (dark) night else light)
    val body = if (thinking) tint(.56f, .66f) else tint(.86f, .88f)
    val strong = if (thinking) tint(.74f, .80f) else base.copy(alpha = .95f)
    val quote = if (thinking) tint(.52f, .62f) else tint(.76f, .80f)
    val secondary = if (thinking) tint(.44f, .54f) else tint(.52f, .65f)
    val marker = if (thinking) tint(.40f, .48f) else tint(.44f, .54f)
    val border = tint(.075f, .13f)
    val rule = tint(.065f, .11f)
    val quoteFill = tint(.034f, .065f)
    val rail = tint(.18f, .28f)
    val codeHeader = tint(.025f, .045f)
    val tableHeader = tint(.038f, .075f)
    val inlineFill = tint(.045f, .07f)
    val inlineText = lerp(if (dark) Color(0xFFD8C6FA) else Color(0xFF654187), primary, .15f)
        .copy(alpha = if (thinking) strong.alpha else 1f)
}

@Composable
internal fun messageInk(): MessageInk? {
    val type = LocalChatType.current ?: return null
    val colors = MaterialTheme.colorScheme
    val base = colors.onSurface.copy(alpha = 1f)
    val primary = colors.primary
    val surface = colors.surface
    return remember(type, base, primary, surface) {
        MessageInk(base, primary, surface.luminance() < .5f, type === ChatType.thinking)
    }
}

@Composable
internal fun Modifier.messagePanel(): Modifier {
    val colors = MaterialTheme.colorScheme
    return messagePanel(colors.surfaceContainer, messageInk()?.border ?: colors.onSurface.copy(alpha = .1f))
}

@Composable
internal fun Modifier.messagePanel(background: Color, border: Color) =
    squircleSurface(color = background, cornerRadius = 12.dp)
        .squircleBorder(width = .5.dp, color = border, cornerRadius = 12.dp)
