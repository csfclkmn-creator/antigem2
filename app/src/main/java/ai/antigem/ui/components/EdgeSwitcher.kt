package ai.antigem.ui.components

import ai.antigem.data.preferences.EdgeExpansion
import ai.antigem.data.preferences.EdgeHandleDesign
import ai.antigem.data.preferences.SwitcherAppearance
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

// The glass lens reads logical corners from the shape. Keep its rounding and the
// content clip together on the physical left side in both layout directions.
@Composable
private fun edgeShape(radius: Dp) = if (LocalLayoutDirection.current == LayoutDirection.Rtl)
    RoundedCornerShape(topEnd = radius, bottomEnd = radius)
else RoundedCornerShape(topStart = radius, bottomStart = radius)

@Composable
internal fun EdgeGrip(
    appearance: SwitcherAppearance,
    modifier: Modifier = Modifier,
    expanded: Boolean = false,
    locked: Boolean = false,
    talkBack: Boolean = false,
    backdrop: ChatBackdrop? = null,
    interaction: MutableInteractionSource? = null,
) {
    val design = appearance.design
    val scale = appearance.edgeScale
    val bar = design == EdgeHandleDesign.EDGE_BAR && !expanded
    val (width, height) = when (design) {
        EdgeHandleDesign.CAPSULE -> 24 to 48
        EdgeHandleDesign.COMPACT_PILL -> 22 to 42
        EdgeHandleDesign.SLIM_NOTCH -> 16 to 52
        EdgeHandleDesign.HALF_MOON -> 22 to 44
        EdgeHandleDesign.DUAL_LINE -> 18 to 58
        EdgeHandleDesign.EDGE_BAR -> if (expanded) 22 to 48 else 12 to 52
    }
    val moon = design == EdgeHandleDesign.HALF_MOON
    val radius = if (design == EdgeHandleDesign.COMPACT_PILL) 16.dp else 12.dp
    val shape = if (moon) CircleShape else edgeShape(radius * scale)
    val ink = ClaudeTerracotta
    // A thin or nearly transparent grip still has a comfortably sized hit area.
    Box(modifier.a11yMinTouchTarget(talkBack)
        .sizeIn(minWidth = 32.dp, minHeight = 48.dp)
        .absolutePadding(left = 8.dp, top = 6.dp, bottom = 6.dp),
        contentAlignment = AbsoluteAlignment.CenterRight) {
        val plate = if (bar) Modifier else Modifier.navigationPillGlass(shape, backdrop)
            .then(if (locked) Modifier.border(1.2.dp, ink.copy(alpha = .65f), shape) else Modifier)
            .clip(shape)
        // A 22 x 44 rounded rectangle clamps its corner radius to 11. Crop a
        // full circle at its diameter instead, keeping the glyph and hit area in place.
        val bounds = Modifier.size(width.dp * scale, height.dp * scale)
        val feedback = if (interaction == null) Modifier else Modifier.indication(interaction, ripple())
        val grip = if (moon) bounds.clipToBounds() else bounds.then(plate).then(feedback)
        Box(grip, contentAlignment = Alignment.Center) {
            if (moon) {
                Spacer(Modifier.matchParentSize().wrapContentSize(AbsoluteAlignment.CenterLeft, unbounded = true)
                    .size(height.dp * scale).then(plate).then(feedback))
            }
            val capsule = design == EdgeHandleDesign.CAPSULE
            val arrow = expanded || capsule || design == EdgeHandleDesign.COMPACT_PILL || moon
            if (capsule) {
                Spacer(Modifier.align(AbsoluteAlignment.CenterLeft).absolutePadding(left = 2.dp * scale)
                    .size(3.dp * scale, 18.dp * scale).background(ink.copy(alpha = if (locked) 1f else .75f), CircleShape))
            }
            if (arrow) {
                Icon(if (expanded) Icons.Outlined.ChevronRight else Icons.Outlined.ChevronLeft, null,
                    Modifier.absolutePadding(left = if (capsule) 3.dp * scale else 0.dp)
                        .padding(bottom = if (locked) 10.dp * scale else 0.dp).size(14.dp * scale), tint = ink)
            } else if (bar) {
                Spacer(Modifier.align(AbsoluteAlignment.CenterRight).absolutePadding(right = 3.dp * scale)
                    .padding(bottom = if (locked) 14.dp * scale else 0.dp)
                    .size(4.dp * scale, 52.dp * scale).background(ink, CircleShape))
            } else {
                val dual = design == EdgeHandleDesign.DUAL_LINE
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp * scale)) {
                    Spacer(Modifier.size((if (dual) 2.5.dp else 3.dp) * scale, 22.dp * scale).background(ink, CircleShape))
                    if (dual) Spacer(Modifier.size(2.5.dp * scale, 22.dp * scale).background(ink.copy(alpha = .45f), CircleShape))
                }
            }
            if (locked) Icon(Icons.Outlined.Lock, null, Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 3.dp * scale).size(10.dp * scale), tint = ink)
        }
    }
}

/** The real panel scrolls only the pages and lock, keeping the closer outside
 * the scrolling region. A preview can handle local taps without owning system gestures. */
@Composable
internal fun EdgeDock(
    appearance: SwitcherAppearance,
    vertical: Boolean,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    talkBack: Boolean = false,
    backdrop: ChatBackdrop? = null,
    scroll: ScrollState? = null,
    onClose: (() -> Unit)? = null,
    onRotate: (() -> Unit)? = null,
    lock: (@Composable () -> Unit)? = null,
    pages: @Composable () -> Unit,
) {
    val anchored = appearance.expansion == EdgeExpansion.ANCHORED
    val detached = appearance.expansion == EdgeExpansion.DETACHED
    val unified = appearance.expansion == EdgeExpansion.UNIFIED
    val endButton = detached || appearance.expansion == EdgeExpansion.INLINE
    val shape = if (anchored || detached) RoundedCornerShape(24.dp)
        else edgeShape(22.dp)
    val density = LocalDensity.current
    val scale = appearance.iconScale
    val target = (48f / scale).dp
    val interaction = remember { MutableInteractionSource() }
    val edgeGesture = if (scroll == null) Modifier else Modifier.systemGestureExclusion()
    val close = if (onClose == null) Modifier else edgeGesture.semantics {
        contentDescription = L.components.floatingSwitcherWidget.collapseSwitcher
    }.combinedClickable(
        interactionSource = interaction, indication = if (anchored) null else ripple(),
        role = Role.Button, onClickLabel = L.components.floatingSwitcherWidget.collapseSwitcher,
        onLongClickLabel = if (onRotate == null) null else L.components.floatingSwitcherWidget.toggleSwitcherOrientation,
        onLongClick = onRotate, onClick = onClose
    )
    val closer: @Composable () -> Unit = {
        Box(Modifier.a11yMinTouchTarget(talkBack, target)
            .size(if (unified) 24.dp else 36.dp, if (unified) 48.dp else 36.dp)
            .clip(CircleShape).then(close), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.ChevronRight, null,
                Modifier.size(18.dp), tint = if (unified) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface)
        }
    }
    val items: @Composable () -> Unit = {
        pages()
        if (lock != null) {
            val color = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f)
            if (vertical) HorizontalDivider(Modifier.width(22.dp).padding(vertical = 2.dp), color = color)
            else VerticalDivider(Modifier.height(22.dp).padding(horizontal = 2.dp), color = color)
            lock()
        }
    }
    val enter = remember { Animatable(0f) }
    LaunchedEffect(appearance.expansion, vertical) {
        enter.snapTo(0f)
        enter.animateTo(1f, tween(180))
    }
    Row(modifier.absolutePadding(right = if (detached) 14.dp else 0.dp),
        horizontalArrangement = Arrangement.Absolute.Left, verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale)) {
            Row(Modifier.weight(1f, fill = false).graphicsLayer {
                transformOrigin = TransformOrigin(1f, .5f)
                scaleX = .88f + .12f * enter.value
                scaleY = .94f + .06f * enter.value
            }.navigationPillGlass(shape, backdrop).clip(shape),
                horizontalArrangement = Arrangement.Absolute.Left, verticalAlignment = Alignment.CenterVertically) {
                val gap = Arrangement.spacedBy(4.dp)
                if (vertical) {
                    Column(Modifier.weight(1f, fill = false).padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = gap) {
                        SwitcherPageStrip(true, scroll, Modifier.weight(1f, fill = false), items)
                        if (endButton) closer()
                    }
                } else {
                    Row(Modifier.weight(1f, fill = false).padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = gap) {
                        SwitcherPageStrip(false, scroll, Modifier.weight(1f, fill = false), items)
                        if (endButton) closer()
                    }
                }
                if (unified) closer()
            }
        }
        if (anchored) EdgeGrip(appearance, close, expanded = true, locked = locked, talkBack = talkBack,
            backdrop = backdrop, interaction = interaction)
    }
}

/** Keep ordinary drags available for moving the switcher until its pages actually overflow. */
@Composable
internal fun SwitcherPageStrip(
    vertical: Boolean, scroll: ScrollState?, modifier: Modifier, pages: @Composable () -> Unit
) {
    val enabled = scroll != null && (scroll.canScrollBackward || scroll.canScrollForward)
    if (vertical) {
        Column(if (scroll == null) modifier else modifier.verticalScroll(scroll, enabled = enabled),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) { pages() }
    } else {
        Row(if (scroll == null) modifier else modifier.horizontalScroll(scroll, enabled = enabled),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) { pages() }
    }
}
