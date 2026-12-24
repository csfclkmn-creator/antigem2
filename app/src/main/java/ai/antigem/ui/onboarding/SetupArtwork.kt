// Mode preview layout adapted from Mangi-11/Eta 0fbbd4b,
// screens/settings/AppearanceSettingsScreen.kt (GPL-3.0). Original AntiGem artwork.
package ai.antigem.ui.onboarding

import ai.antigem.i18n.L
import ai.antigem.theme.ThemeManager
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.components.AppIconImage
import ai.antigem.ui.components.chatGlass
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The original launcher icon floats gently over a breathing glow. */
@Composable
internal fun WelcomeLogo() {
    val motion = rememberInfiniteTransition(label = "logoFloat")
    val phase by motion.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "logoPhase"
    )
    val primary = MaterialTheme.colorScheme.primary
    Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
        Spacer(
            Modifier.matchParentSize()
                .graphicsLayer { alpha = .22f + .16f * phase }
                .background(Brush.radialGradient(listOf(primary, primary.copy(alpha = 0f))), CircleShape)
        )
        AppIconImage(
            contentDescription = null,
            modifier = Modifier.size(104.dp)
                .graphicsLayer { translationY = -6.dp.toPx() * phase }
                .clip(RoundedCornerShape(30.dp))
        )
    }
}

@Composable
internal fun SetupModePicker(onThemeMode: (String) -> Unit) {
    val dark = isAppInDarkTheme()
    BoxWithConstraints(Modifier.fillMaxWidth().staggerIn(2)) {
        val stack = maxWidth < 240.dp || LocalDensity.current.fontScale > 1.5f
        if (stack) {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ModeCard(false, !dark, Modifier.fillMaxWidth(), onThemeMode)
                ModeCard(true, dark, Modifier.fillMaxWidth(), onThemeMode)
            }
        } else {
            Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeCard(false, !dark, Modifier.weight(1f), onThemeMode)
                ModeCard(true, dark, Modifier.weight(1f), onThemeMode)
            }
        }
    }
}

@Composable
private fun ModeCard(dark: Boolean, selected: Boolean, modifier: Modifier, onThemeMode: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val scheme = ThemeManager.schemeOf(ThemeManager.themeFor(dark))
    val rim by animateColorAsState(if (selected) colors.primary else Color.Transparent, tween(180), label = "modeRim")
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier.chatGlass(shape).border(2.dp, rim, shape)
            .selectable(selected, role = Role.RadioButton) { onThemeMode(if (dark) "DARK" else "LIGHT") }
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            Spacer(
                Modifier.fillMaxWidth().height((maxWidth / 1.24f).coerceAtMost(154.dp))
                    .clip(RoundedCornerShape(20.dp))
                    .chatIllustration(dark, scheme.background, scheme.surfaceContainer, scheme.primary, scheme.onSurface)
            )
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(9.dp).size(24.dp)
                        .background(colors.primary, CircleShape).border(1.dp, colors.onPrimary.copy(alpha = .6f), CircleShape),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = colors.onPrimary) }
            }
        }
        Text(
            if (dark) L.settings.dialog.dark else L.settings.dialog.light,
            Modifier.padding(horizontal = 6.dp, vertical = 9.dp), textAlign = TextAlign.Center,
            color = if (selected) colors.primary else colors.onSurface,
            fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

/** A miniature conversation and composer under a day or night sky. */
private fun Modifier.chatIllustration(dark: Boolean, base: Color, card: Color, accent: Color, ink: Color) =
    drawWithCache {
        val sky = Brush.verticalGradient(listOf(lerp(base, accent, if (dark) .28f else .21f), base))
        val u = minOf(size.width / 150f, size.height / 120f).coerceAtLeast(.01f)
        val x = size.width / 2f - 75f * u
        val y = size.height / 2f - 60f * u
        fun point(a: Float, b: Float) = Offset(x + a * u, y + b * u)
        val light = if (dark) Color(0xFFFFF3CE) else Color(0xFFFFB126)
        val halo = Brush.radialGradient(listOf(light.copy(alpha = .38f), light.copy(alpha = 0f)), point(38f, 27f), 31f * u)
        val moon = Path().apply {
            moveTo(x + 40 * u, y + 14 * u)
            cubicTo(x + 21 * u, y + 14 * u, x + 21 * u, y + 40 * u, x + 38 * u, y + 40 * u)
            quadraticBezierTo(x + 49 * u, y + 40 * u, x + 51 * u, y + 30 * u)
            cubicTo(x + 40 * u, y + 34 * u, x + 34 * u, y + 22 * u, x + 40 * u, y + 14 * u)
            close()
        }
        val mirror = layoutDirection == LayoutDirection.Rtl
        onDrawBehind {
            drawRect(sky)
            scale(if (mirror) -1f else 1f, 1f, center) {
                fun pill(a: Float, b: Float, w: Float, h: Float, color: Color) =
                    drawRoundRect(color, point(a, b), Size(w * u, h * u), CornerRadius(h * u / 2))
                drawRect(halo)
                if (dark) {
                    drawPath(moon, light)
                    drawCircle(light, 1.5f * u, point(57f, 16f))
                    drawCircle(light, 1f * u, point(19f, 32f))
                    drawCircle(light, 2f * u, point(66f, 29f))
                } else {
                    drawCircle(light, 12 * u, point(38f, 27f))
                    drawCircle(Color.White, 6 * u, point(50f, 35f))
                    pill(37f, 34f, 26f, 6f, Color.White)
                }
                pill(69f, 43f, 62f, 17f, accent)
                pill(80f, 50f, 39f, 3f, base.copy(alpha = .85f))
                drawCircle(accent.copy(alpha = .5f), 7 * u, point(26f, 74f))
                pill(39f, 67f, 70f, 4f, ink.copy(alpha = .60f))
                pill(39f, 76f, 46f, 4f, ink.copy(alpha = .32f))
                pill(16f, 90f, 118f, 22f, lerp(card, ink, .07f))
                pill(27f, 99f, 34f, 3f, ink.copy(alpha = .32f))
                drawCircle(accent, 8 * u, point(122f, 101f))
                drawLine(base, point(122f, 105f), point(122f, 97f), 1.5f * u, StrokeCap.Round)
                drawLine(base, point(119f, 100f), point(122f, 97f), 1.5f * u, StrokeCap.Round)
                drawLine(base, point(125f, 100f), point(122f, 97f), 1.5f * u, StrokeCap.Round)
            }
        }
    }
