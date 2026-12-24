// Adapted from Mangi-11/Eta 0fbbd4b, AgentWorkProcess.kt, GPL-3.0, 2026-12-15.
package ai.antigem.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.MemoryFunction
import top.yukonga.miuix.kmp.icon.symbol.MultiSelect
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

internal class WorkContext(val onExpand: () -> Unit) {
    val thoughts = mutableStateMapOf<String, Boolean>()
}
internal data class WorkStep(val id: String, val active: Boolean, val connect: Boolean)
internal val LocalWorkContext = staticCompositionLocalOf<WorkContext?> { null }
internal val LocalWorkStep = compositionLocalOf<WorkStep?> { null }

internal val WorkEnter = fadeIn(tween(160)) + expandVertically(
    spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), expandFrom = Alignment.Top
)
internal val WorkExit = fadeOut(tween(120)) + shrinkVertically(
    spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), shrinkTowards = Alignment.Top
)

@Composable
internal fun Modifier.workConnector(expanded: Boolean): Modifier {
    val step = LocalWorkStep.current ?: return this
    val ink = messageInk() ?: return this
    val color = ink.base.copy(alpha = if (ink.dark) .12f else .085f)
    return drawBehind {
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - 9.dp.toPx() else 9.dp.toPx()
        val start = 26.dp.toPx()
        drawLine(color, Offset(x, 0f), Offset(x, 4.dp.toPx()), 1.dp.toPx(), StrokeCap.Round)
        if ((step.connect || expanded) && size.height > start) {
            drawLine(color, Offset(x, start), Offset(x, size.height), 1.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable
internal fun Modifier.workShimmer(active: Boolean): Modifier {
    if (!active) return this
    val highlight = MaterialTheme.colorScheme.onSurface
    val transition = rememberInfiniteTransition(label = "work")
    val phase = transition.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "shimmer"
    )
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val band = maxOf(size.width * .35f, 72.dp.toPx())
        val center = -band + (size.width + 2f * band) * phase.value
        drawRect(
            brush = Brush.horizontalGradient(listOf(Color.Transparent, highlight, Color.Transparent),
                startX = center - band, endX = center + band),
            blendMode = BlendMode.SrcAtop
        )
    }
}

@Composable
internal fun WorkIcon(active: Boolean, thought: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) {
        Icon(
            rememberSymbolPainter(if (thought || active) MiuixIcons.Symbol.MemoryFunction else MiuixIcons.Symbol.MultiSelect),
            null, Modifier.size(14.5.dp), tint = if (active) colors.primary else colors.onSurfaceVariant
        )
    }
    Spacer(Modifier.width(8.dp))
}

@Composable
internal fun WorkChevron(expanded: Boolean) {
    val angle = animateFloatAsState(
        if (expanded) 90f else 0f,
        spring(stiffness = Spring.StiffnessMediumLow), label = "workChevron"
    )
    Icon(
        rememberSymbolPainter(MiuixIcons.Symbol.ChevronForward), null,
        Modifier.padding(horizontal = 4.dp).size(13.dp).graphicsLayer { rotationZ = angle.value },
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
