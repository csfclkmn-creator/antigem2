package ai.antigem.ui.donate

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// The donate colors: warm pink to orange, a little violet.
internal val DonatePink = Color(0xFFFF6B8A)
internal val DonateOrange = Color(0xFFFF9E5E)
internal val DonateViolet = Color(0xFFA78BFA)
internal val DonateGradient = Brush.horizontalGradient(listOf(DonatePink, DonateOrange))

/** False when the phone's "Remove animations" is on: no particles, no steam, no bobbing. */
@Composable
internal fun motionOn(): Boolean {
    val context = LocalContext.current
    return remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) != 0f
    }
}

/** Shrinks a little while pressed and springs back. */
@Composable
internal fun Modifier.pressBounce(interaction: MutableInteractionSource): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.45f, stiffness = 600f), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }
}

/** The big warm button (Buy a momo, Love it). */
@Composable
internal fun GradientButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .fillMaxWidth()
            .pressBounce(interaction)
            .clip(RoundedCornerShape(16.dp))
            .background(DonateGradient)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

/** The quiet button next to it (Maybe later, It's okay). */
@Composable
internal fun SoftButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .pressBounce(interaction)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center, maxLines = 1
        )
    }
}

/** A momo that bobs gently with steam curling up from it. Draws only while on screen (no recomposition per frame). */
@Composable
internal fun SteamingMomo(size: Dp, modifier: Modifier = Modifier, motion: Boolean = motionOn()) {
    val transition = if (motion) rememberInfiniteTransition(label = "momo") else null
    val bob = transition?.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob"
    )
    val steamColor = MaterialTheme.colorScheme.onSurface
    Box(modifier.size(width = size * 1.3f, height = size * 1.55f), contentAlignment = Alignment.BottomCenter) {
        if (transition != null) {
            val steam = transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "steam")
            Canvas(Modifier.size(width = size * 1.3f, height = size * 1.55f)) {
                val unit = this.size.width / 10f
                for (i in 0 until 3) {
                    val p = (steam.value + i / 3f) % 1f
                    val x = this.size.width * (0.36f + 0.14f * i) + sin(p * 2f * PI.toFloat()) * unit * 0.4f + p * unit * 0.6f
                    val y = this.size.height * 0.5f - p * this.size.height * 0.42f
                    drawLine(
                        color = steamColor.copy(alpha = 0.32f * sin(p * PI.toFloat())),
                        start = Offset(x, y),
                        end = Offset(x + unit * 0.2f, y - unit * 1.3f),
                        strokeWidth = unit * (0.45f + 0.5f * p),
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        Text(
            "🥟",
            fontSize = (size.value * 0.8f).sp,
            modifier = Modifier.graphicsLayer { translationY = -(bob?.value ?: 0f) * 6.dp.toPx() }
        )
    }
}

/** [emoji] flying out from the middle of the box, once for each new [key] (0: nothing). */
@Composable
internal fun EmojiBurst(key: Int, emoji: String, modifier: Modifier = Modifier, count: Int = 14) {
    if (key == 0 || !motionOn()) return
    val progress = remember(key) { Animatable(0f) }
    val parts = remember(key) {
        List(count) {
            val angle = Random.nextFloat() * 2f * PI.toFloat()
            floatArrayOf(cos(angle), sin(angle), 0.55f + Random.nextFloat() * 0.65f)
        }
    }
    LaunchedEffect(key) { progress.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val density = LocalDensity.current.density
    Box(modifier, contentAlignment = Alignment.Center) {
        parts.forEach { (dx, dy, reach) ->
            Text(emoji, fontSize = 20.sp, modifier = Modifier.graphicsLayer {
                val p = progress.value
                val distance = 130f * density * reach * p
                translationX = dx * distance
                translationY = dy * distance - 50f * density * p
                alpha = if (p >= 1f) 0f else 1f - p * p
                val scale = 0.4f + 0.9f * minOf(1f, p * 3f)
                scaleX = scale
                scaleY = scale
                rotationZ = dx * 120f * p
            })
        }
    }
}

/** Momos (and a few hearts) falling down the whole box, once for each new [key] (0: nothing). */
@Composable
internal fun EmojiRain(key: Int, modifier: Modifier = Modifier, count: Int = 26) {
    if (key == 0 || !motionOn()) return
    val time = remember(key) { Animatable(0f) }
    val drops = remember(key) {
        List(count) {
            // x (share of the width), start (share of the run), spin, size, heart or momo
            floatArrayOf(
                Random.nextFloat() * 0.92f, Random.nextFloat() * 0.3f, Random.nextFloat() * 540f - 270f,
                18f + Random.nextFloat() * 14f, if (Random.nextFloat() < 0.75f) 0f else 1f
            )
        }
    }
    LaunchedEffect(key) { time.animateTo(1f, tween(3400, easing = LinearEasing)) }
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        drops.forEach { d ->
            Text(if (d[4] == 0f) "🥟" else "❤️", fontSize = d[3].sp, modifier = Modifier.graphicsLayer {
                val local = ((time.value - d[1]) / 0.7f).coerceIn(0f, 1f)
                translationX = d[0] * width
                translationY = -120f + local * local * (height + 240f)
                rotationZ = d[2] * local
                alpha = if (local <= 0f || local >= 1f) 0f else 1f
            })
        }
    }
}
