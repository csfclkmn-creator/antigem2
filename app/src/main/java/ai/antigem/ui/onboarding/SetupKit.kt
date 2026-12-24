package ai.antigem.ui.onboarding

import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.chatGlass
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.glass.glassPress

/** Material's emphasized curves: a page arriving slows into place, a page leaving speeds away. */
internal val EnterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
internal val ExitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)

/** The widest the setup's pages get (tablets, foldables, landscape). */
internal val SetupMaxWidth = 560.dp

/**
 * Standard setup heading, content and optional actions. Installing pages can omit [bottom].
 */
@Composable
internal fun SetupPage(
    icon: ImageVector?,
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    hero: (@Composable () -> Unit)? = null,
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    SetupBody(modifier, bottom) {
        when {
            hero != null -> hero()
            icon != null -> HeroIcon(icon, tint)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() }.staggerIn(0)
        )
        if (subtitle != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                subtitle,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.73f),
                modifier = Modifier.padding(horizontal = 4.dp).staggerIn(1)
            )
        }
        Spacer(Modifier.height(22.dp))
        content()
    }
}

/** A glass badge with the step symbol centered above the heading. */
@Composable
internal fun HeroCircle(tint: Color, size: Int = 76, content: @Composable BoxScope.() -> Unit) {
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        pop.animateTo(1f, spring(dampingRatio = .88f, stiffness = 360f))
    }
    Box(
        Modifier
            .size(size.dp)
            .graphicsLayer {
                val s = .84f + .16f * pop.value
                scaleX = s; scaleY = s
                alpha = pop.value.coerceIn(0f, 1f)
            }
            .chatGlass(CircleShape)
            .background(tint.copy(alpha = .10f), CircleShape)
            .border(1.dp, tint.copy(alpha = .18f), CircleShape),
        contentAlignment = Alignment.Center,
        content = content
    )
}

/** The page's round icon (see [HeroCircle]); a new icon on the same page springs in. */
@Composable
internal fun HeroIcon(icon: ImageVector, tint: Color, size: Int = 76) {
    HeroCircle(tint, size) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (scaleIn(initialScale = 0.5f, animationSpec = spring(dampingRatio = 0.5f)) + fadeIn(tween(180))) togetherWith fadeOut(tween(120))
            },
            label = "heroIcon"
        ) { shown ->
            Icon(shown, contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.47f).dp))
        }
    }
}

/** Keep the stagger inside Compose's motion scale, including when animations are off. */
@Composable
internal fun Modifier.staggerIn(index: Int): Modifier {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        p.animateTo(1f, tween(280, delayMillis = index.coerceAtMost(5) * 35, easing = EnterEasing))
    }
    val shift = with(LocalDensity.current) { 10.dp.toPx() }
    return this.graphicsLayer {
        alpha = p.value
        translationY = (1f - p.value) * shift
    }
}

@Composable
internal fun SetupPrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    SetupAction(text, onClick, Modifier.fillMaxWidth(), icon, primary = true, enabled = enabled)
}

/** The visible capsule is 36 dp tall at normal text scale. Its full 48 dp slot responds to taps. */
@Composable
internal fun PermissionAllowButton(onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.widthIn(min = 72.dp).heightIn(min = 48.dp)
            .glassPress(interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp)
            .setupGlass(radius = 18)
            .background(ink.copy(alpha = .06f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            L.common.allow, color = ink, fontSize = 14.sp, lineHeight = 20.sp,
            fontWeight = FontWeight.Medium, textAlign = TextAlign.Center
        )
    }
}

@Composable
internal fun SetupTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    icon: ImageVector? = null,
    destructive: Boolean = false
) {
    SetupAction(text, onClick, modifier, icon, primary = false, destructive = destructive)
}

@Composable
private fun SetupAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    icon: ImageVector?,
    primary: Boolean,
    enabled: Boolean = true,
    destructive: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val ink = when {
        !enabled -> colors.onSurface.copy(alpha = .48f)
        destructive -> colors.error
        primary -> colors.onSurface
        else -> colors.onSurfaceVariant
    }
    val action = if (primary) {
        val interaction = remember { MutableInteractionSource() }
        modifier.heightIn(min = 56.dp)
            .glassPress(interaction, enabled = enabled)
            .setupGlass(radius = 28)
            .clickable(
                interactionSource = interaction, indication = null, enabled = enabled,
                role = Role.Button, onClick = onClick
            )
    } else {
        // Secondary actions have no resting surface. Keep the full touch target and press feedback.
        modifier.heightIn(min = 48.dp).clip(SetupShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Row(
        action.padding(horizontal = if (primary) 20.dp else 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(if (primary) 20.dp else 18.dp), tint = ink)
        AnimatedContent(
            targetState = text,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(120)) },
            label = "setupActionLabel"
        ) { label ->
            Text(
                label, color = ink, textAlign = TextAlign.Center,
                fontSize = if (primary) 16.sp else 14.sp,
                lineHeight = if (primary) 22.sp else 19.sp,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal
            )
        }
    }
}

/** Grouped content uses the theme card surface. Status messages keep their semantic tint. */
@Composable
internal fun SetupCard(modifier: Modifier = Modifier, tint: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val tone = if (tint == null) Modifier else Modifier.background(tint.copy(alpha = .08f), SetupShape)
        .border(1.dp, tint.copy(alpha = .32f), SetupShape)
    Column(
        modifier.fillMaxWidth().clip(SetupShape).background(MaterialTheme.colorScheme.surfaceContainer)
            .then(tone).padding(16.dp),
        content = content
    )
}

/** A section heading for grouped setup choices. */
@Composable
internal fun SetupSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = .75f),
        modifier = modifier.fillMaxWidth().padding(start = 2.dp, top = 8.dp, bottom = 8.dp).semantics { heading() }
    )
}

/** A switch row: [leading], title and a line of text, the switch. TalkBack reads it as one switch. */
@Composable
internal fun SetupSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    leading: (@Composable () -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().toggleRowSemantics(checked, onChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = AppColors.textSecondary)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.mergedIntoRow())
    }
}

/** A small round icon on a soft tint, at the start of a row. */
@Composable
internal fun RowIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary, size: Int = 38) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(tint.copy(alpha = 0.13f)).clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.52f).dp))
    }
}

/** Stable back slot while an install or safety question owns navigation. */
@Composable
internal fun SetupStepBar(step: Int, total: Int, onBack: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.widthIn(max = SetupMaxWidth).fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Box(Modifier.size(40.dp).setupGlass(20), contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, L.common.back, Modifier.size(20.dp), tint = colors.onSurface)
                    }
                }
            }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (i in 1..total) {
                val fill by animateFloatAsState(
                    if (i <= step) 1f else 0f, tween(320, easing = EnterEasing), label = "stepFill$i"
                )
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = .12f))) {
                    Box(Modifier.fillMaxWidth(fill).height(5.dp).background(colors.primary))
                }
            }
        }
        Text(
            L.onboarding.host.stepOfTotal(step.coerceAtLeast(1), total),
            modifier = Modifier.widthIn(max = 124.dp),
            fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium,
            color = colors.onSurface.copy(alpha = .8f)
        )
    }
}

/** Runs [block] once when [key] turns true (e.g. a light vibration when something finished). */
@Composable
internal fun OnBecameTrue(key: Boolean, block: () -> Unit) {
    // what it was when last seen (not state: changing it must not recompose)
    val was = remember { booleanArrayOf(key) }
    LaunchedEffect(key) {
        if (key && !was[0]) block()
        was[0] = key
    }
}

/** A short "done" vibration (Android's confirm effect where there is one). */
internal fun confirmHaptic(view: android.view.View) {
    val effect = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        android.view.HapticFeedbackConstants.CONFIRM
    } else {
        android.view.HapticFeedbackConstants.VIRTUAL_KEY
    }
    view.performHapticFeedback(effect)
}

/**
 * A check drawn in: the circle sweeps round, the tick follows, and a soft ring bursts out once. Plays when shown.
 */
@Composable
internal fun AnimatedCheckMark(size: Dp, color: Color, modifier: Modifier = Modifier) {
    val circle = remember { Animatable(0f) }
    val tick = remember { Animatable(0f) }
    val ring = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        coroutineScope {
            launch { circle.animateTo(1f, tween(520, delayMillis = 120, easing = FastOutSlowInEasing)) }
            launch { ring.animateTo(1f, tween(760, delayMillis = 500, easing = LinearOutSlowInEasing)) }
            tick.animateTo(1f, tween(340, delayMillis = 500, easing = FastOutSlowInEasing))
        }
    }
    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        val r = this.size.minDimension / 2f
        val c = center
        val inner = r * 0.8f
        if (ring.value > 0f && ring.value < 1f) {
            drawCircle(color.copy(alpha = 0.35f * (1f - ring.value)), radius = inner + r * 0.45f * ring.value, style = Stroke(width = r * 0.05f))
        }
        drawCircle(color.copy(alpha = 0.14f * circle.value), radius = inner)
        drawArc(
            color,
            startAngle = -90f,
            sweepAngle = 360f * circle.value,
            useCenter = false,
            topLeft = Offset(c.x - inner, c.y - inner),
            size = Size(inner * 2, inner * 2),
            style = Stroke(width = r * 0.08f, cap = StrokeCap.Round)
        )
        if (tick.value > 0f) {
            val path = Path().apply {
                moveTo(c.x - r * 0.36f, c.y + r * 0.02f)
                lineTo(c.x - r * 0.1f, c.y + r * 0.28f)
                lineTo(c.x + r * 0.38f, c.y - r * 0.24f)
            }
            val measure = PathMeasure().apply { setPath(path, false) }
            val part = Path()
            measure.getSegment(0f, measure.length * tick.value, part, true)
            drawPath(part, color, style = Stroke(width = r * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private class ConfettiPiece(val vx: Float, val vy: Float, val rot: Float, val spin: Float, val w: Float, val h: Float, val color: Int)

/** One burst of confetti from near the top of [modifier]'s area, falling away in about 1.7 s. Draws nothing after. */
@Composable
internal fun ConfettiBurst(modifier: Modifier = Modifier, originY: Float = 0.2f) {
    val palette = listOf(MaterialTheme.colorScheme.primary, AppColors.success, AppColors.warning, AppColors.info, AppColors.accentPink)
    val density = LocalDensity.current.density
    val pieces = remember {
        val rnd = kotlin.random.Random(System.nanoTime())
        List(90) {
            ConfettiPiece(
                vx = rnd.nextFloat() * 0.9f - 0.45f,
                vy = -(0.3f + rnd.nextFloat() * 0.6f),
                rot = rnd.nextFloat() * 360f,
                spin = rnd.nextFloat() * 720f - 360f,
                w = (6f + rnd.nextFloat() * 5f) * density,
                h = (3f + rnd.nextFloat() * 3f) * density,
                color = rnd.nextInt(5)
            )
        }
    }
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(1700, delayMillis = 350, easing = LinearEasing))
    }
    Canvas(modifier.fillMaxSize().clearAndSetSemantics { }) {
        val p = t.value
        if (p <= 0f || p >= 1f) return@Canvas
        val ox = size.width / 2f
        val oy = size.height * originY
        val time = p * 1.6f
        val alpha = (1f - p * p).coerceIn(0f, 1f)
        pieces.forEach { q ->
            val x = ox + q.vx * size.width * time
            val y = oy + q.vy * size.height * time + 0.55f * size.height * time * time
            rotate(q.rot + q.spin * p, Offset(x, y)) {
                drawRect(palette[q.color].copy(alpha = alpha), topLeft = Offset(x - q.w / 2f, y - q.h / 2f), size = Size(q.w, q.h))
            }
        }
    }
}
