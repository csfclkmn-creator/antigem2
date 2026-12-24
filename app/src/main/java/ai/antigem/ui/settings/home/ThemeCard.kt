// Theme preview approach adapted from Mangi-11/Eta 0fbbd4b,
// screens/settings/AppearanceSettingsScreen.kt (GPL-3.0). Original AntiGem landscape.
package ai.antigem.ui.settings.home

import ai.antigem.i18n.L
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.settings.components.settingsFocusRing
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A single navigation action. The illustration follows the resolved app mode, including System. */
@Composable
internal fun ThemeCard(iconTint: Color, onOpen: () -> Unit) {
    val dark = isAppInDarkTheme()
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val availableArt = maxWidth - 96.dp - 164.dp * scale
        val art = if (availableArt >= 60.dp && scale <= 1.3f)
            minOf(maxWidth * .26f, availableArt, 144.dp) else 0.dp
        val sky = lerp(colors.surfaceContainer, colors.primary, if (dark) .09f else .07f)
        val mode = if (dark) L.settings.home.darkMode else L.settings.home.lightMode
        Row(
            Modifier.fillMaxWidth().heightIn(min = 104.dp)
                .clip(RoundedCornerShape(16.dp))
                .landscape(sky, colors.primary, dark, with(LocalDensity.current) { art.toPx() })
                .semantics { stateDescription = mode }
                .settingsFocusRing().clickable(role = Role.Button, onClick = onOpen)
                .padding(start = 16.dp, end = art + 12.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(SettingsHomeIcons.Theme, null, Modifier.size(24.dp), tint = iconTint)
            Text(L.common.theme, Modifier.weight(1f, fill = false),
                color = colors.onSurface, fontWeight = FontWeight.Medium,
                fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = 0.sp)
            HomeChevron()
        }
    }
}

/** Cache the brushes and silhouettes at the card's measured size. Keep the text area clear. */
internal fun Modifier.landscape(base: Color, accent: Color, dark: Boolean, art: Float) = drawWithCache {
    val w = size.width
    val h = size.height
    val rtl = layoutDirection == LayoutDirection.Rtl
    if (art == 0f) {
        onDrawBehind { drawRect(base) }
    } else {
        val horizon = lerp(base, accent, if (dark) .29f else .19f)
        val wash = Brush.horizontalGradient(listOf(base, horizon), startX = w - art * 1.8f, endX = w)
        val x = w - art * .54f
        val y = h * .39f
        val r = minOf(art * .155f, h * .19f)
        val light = if (dark) lerp(accent, Color.White, .84f) else Color(0xFFFFB938)
        val glow = Brush.radialGradient(
            listOf(light.copy(alpha = if (dark) .22f else .38f), light.copy(alpha = 0f)),
            center = Offset(x, y), radius = r * 2.7f
        )
        val moon = if (!dark) null else Path().apply {
            moveTo(x + .22f * r, y - r)
            cubicTo(x - 1.35f * r, y - 1.03f * r, x - 1.36f * r, y + r, x + .04f * r, y + r)
            cubicTo(x + .52f * r, y + r, x + .93f * r, y + .68f * r, x + r, y + .27f * r)
            cubicTo(x + .12f * r, y + .52f * r, x - .38f * r, y - .36f * r, x + .22f * r, y - r)
            close()
        }
        val details = Path().apply {
            if (dark) {
                fun star(cx: Float, cy: Float, radius: Float) {
                    moveTo(cx, cy - radius)
                    quadraticBezierTo(cx, cy, cx + radius * .8f, cy)
                    quadraticBezierTo(cx, cy, cx, cy + radius)
                    quadraticBezierTo(cx, cy, cx - radius * .8f, cy)
                    quadraticBezierTo(cx, cy, cx, cy - radius)
                    close()
                }
                star(x - 1.74f * r, y - .76f * r, .26f * r)
                star(x + 1.62f * r, y - .68f * r, .34f * r)
                star(x - 2.4f * r, y + .58f * r, .16f * r)
                star(x + .64f * r, y - .49f * r, .16f * r)
            } else {
                // A low streak of cloud in front of the sun.
                moveTo(x - 2.5f * r, y + .6f * r)
                cubicTo(x - 2.4f * r, y + .36f * r, x - 2f * r, y + .32f * r, x - 1.8f * r, y + .4f * r)
                cubicTo(x - 1.55f * r, y - .32f * r, x - .8f * r, y - .26f * r, x - .65f * r, y + .38f * r)
                quadraticBezierTo(x - .18f * r, y + .29f * r, x, y + .6f * r)
                close()
            }
        }
        val distant = Path().apply {
            moveTo(w - art * 1.48f, h)
            cubicTo(w - art * 1.06f, h * .97f, w - art, h * .47f, w - art * .62f, h * .68f)
            cubicTo(w - art * .35f, h * .86f, w - art * .26f, h * .42f, w, h * .5f)
            lineTo(w, h)
            close()
        }
        val near = Path().apply {
            moveTo(w - art * 1.1f, h)
            cubicTo(w - art * .84f, h * .73f, w - art * .68f, h * .96f, w - art * .4f, h * .79f)
            quadraticBezierTo(w - art * .16f, h * .64f, w, h * .7f)
            lineTo(w, h)
            close()
        }
        val farColor = lerp(base, accent, if (dark) .46f else .32f)
        val nearColor = lerp(base, accent, if (dark) .22f else .53f)
        onDrawBehind {
            scale(if (rtl) -1f else 1f, 1f, center) {
                drawRect(wash)
                drawRect(glow)
                if (moon != null) drawPath(moon, light) else drawCircle(light, r, Offset(x, y))
                drawPath(details, if (dark) light else Color.White.copy(alpha = .9f))
                drawPath(distant, farColor)
                drawPath(near, nearColor)
            }
        }
    }
}
