// Adapted from Mangi-11/Eta 0fbbd4b, MarkdownStyle.kt and MarkdownContent.kt,
// GPL-3.0, 2026-12-15. AntiGem keeps one lazy item per parsed block.
package ai.antigem.ui.components

import ai.antigem.theme.LocalChatType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun Modifier.markerReveal(part: Long): Modifier {
    val block = LocalRevealBlock.current ?: return this
    val key = block.key(part)
    return graphicsLayer { alpha = if (key in block.clock.started.value) 1f else 0f }
}

@Composable
internal fun TaskMarker(checked: Boolean, ink: MessageInk) {
    val height = with(LocalDensity.current) { LocalChatType.current!!.body.lineHeight.toDp() }
    val shape = RoundedCornerShape(4.dp)
    Box(Modifier.markerReveal(0L).padding(end = 6.dp).height(height), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier.size(15.dp).clip(shape)
                .then(if (checked) Modifier.background(ink.primary) else Modifier.border(1.4.dp, ink.marker, shape)),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(rememberSymbolPainter(MiuixIcons.Symbol.Ok), null,
                Modifier.size(11.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}
