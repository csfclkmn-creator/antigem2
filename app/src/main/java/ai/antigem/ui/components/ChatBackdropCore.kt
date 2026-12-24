package ai.antigem.ui.components

import ai.antigem.theme.AppColors
import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.adjustBlur
import ai.antigem.theme.isAppInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape

/** Each window owns the finished scene. Each scrolling pane owns a separate page. */
internal val LocalChatLive = compositionLocalOf { false }
internal val LocalChatPage = compositionLocalOf<ChatBackdrop?> { null }
internal val LocalChatScene = compositionLocalOf<ChatBackdrop?> { null }
internal val LocalChatOverlays = staticCompositionLocalOf<ChatOverlays?> { null }
internal val LocalChatKey = compositionLocalOf<String?> { null }

/**
 * A TextureView or WebView may be rendered independently of Compose. A consumer over
 * one of those slots gets the pane color instead of an empty or stale texture.
 */
internal class ChatBackdrop(
    val source: LayerBackdrop,
    private val surface: Color,
    val nativeSlots: MutableMap<Any, Rect>
) : Backdrop by source {
    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float
    ) {
        if (coordinates == null || !coordinates.isAttached || source.backdropCoordinates == null) {
            drawRect(surface)
            return
        }
        if (nativeSlots.isNotEmpty()) {
            val area = coordinates.boundsInWindow()
            if (nativeSlots.values.any { it.overlaps(area) }) {
                drawRect(surface)
                return
            }
        }
        with(source) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

@Composable
internal fun rememberPane(surface: Color, page: ChatBackdrop? = null): ChatBackdrop {
    val layer = rememberLayerBackdrop(backgroundColor = surface)
    val slots = page?.nativeSlots ?: remember { mutableStateMapOf<Any, Rect>() }
    return remember(layer, surface, page) { ChatBackdrop(layer, surface, slots) }
}

internal fun Modifier.capturePage(page: ChatBackdrop?): Modifier =
    if (page == null) this else clipToBounds().layerBackdrop(page.source)

/** Part of the header fade drawn below the measured bar, over the chat viewport. */
@Composable
internal fun chatHeaderOverhang() =
    if (LocalChatPage.current == null) GlassTopAppBarDefaults.BandOverhang else 20.dp

@Composable
internal fun ChatHeaderBand(content: @Composable (Backdrop?) -> Unit) {
    // Eta HomeTopBar samples the already softened band for the buttons. Its own
    // underlay comes from the page, never from the controls or the popup scene.
    val page = LocalChatPage.current
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val band = if (page == null) null else key(page) {
        rememberLayerBackdrop(onDrawUnderlay = {
            with(page) {
                drawBackdrop(this@rememberLayerBackdrop, coordinates?.takeIf { it.isAttached })
            }
        })
    }
    val capture = if (band == null) Modifier else Modifier
        .onGloballyPositioned { coordinates = it }
        .layerBackdrop(band)
    Box {
        ChatBand(capture)
        content(band)
    }
}

@Composable
private fun BoxScope.ChatBand(capture: Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    val page = LocalChatPage.current
    val overhang = chatHeaderOverhang()
    val blurPercent = LocalUiSurfaceConfig.current.blurPercent
    val paint = if (page == null || blurPercent == 0) {
        // Without progressive blur, the feed would be legible through the project
        // and title. Keep the entire measured header opaque and fade only below it.
        Modifier.drawWithCache {
            val fade = Brush.verticalGradient(
                colors = listOf(surface, surface.copy(alpha = 0f)),
                startY = (size.height - overhang.roundToPx()).coerceAtLeast(0f),
                endY = size.height
            )
            onDrawBehind { drawRect(fade) }
        }
    } else {
        val gradient = remember(surface) {
            Brush.verticalGradient(
                0f to surface.copy(alpha = .50f), .25f to surface.copy(alpha = .44f),
                .50f to surface.copy(alpha = .32f), .75f to surface.copy(alpha = .16f),
                .90f to surface.copy(alpha = .05f), 1f to surface.copy(alpha = 0f)
            )
        }
        val tint = remember(surface) { listOf(BlendColorEntry(surface.copy(alpha = .20f))) }
        Modifier.progressiveTextureBlur(
            backdrop = page,
            shape = RectangleShape,
            blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value * (blurPercent / 100f),
            gradient = ProgressiveBlur.Top.copy(curve = .25f),
            colors = BlurDefaults.blurColors(blendColors = tint)
        ).background(gradient)
    }
    Spacer(Modifier.matchParentSize().layout { measurable, constraints ->
        val extra = overhang.roundToPx()
        val band = measurable.measure(Constraints.fixed(constraints.maxWidth, constraints.maxHeight + extra))
        layout(band.width, constraints.maxHeight) { band.place(0, 0) }
    }.then(capture).then(paint))
}

/** One optical treatment for panels and buttons. Only sample layers below the controls. */
@Composable
internal fun Modifier.appGlassPanel(
    backdrop: Backdrop,
    shape: GlassShape,
    style: GlassStyle,
    material: GlassMaterial?,
    stroke: EdgeStroke?,
    shadow: GlassShadow? = GlassShadows.Regular,
    alpha: Float = 1f,
): Modifier {
    val config = LocalUiSurfaceConfig.current
    val liquid = config.liquid
    val body = material?.adjustBlur(config.blurPercent)
    if (liquid == null) {
        return glassPanel(backdrop, shape, style, alpha, body, stroke, shadow, shading = false)
    }
    val surface = MaterialTheme.colorScheme.surface
    val lens = remember(liquid, style, surface) { liquid.style(style, surface) }
    // Preserve the difference between popup and control blur, but leave detail for the rim to bend.
    val thin = remember(body) { body?.copy(blurRadius = body.blurRadius * .3f) }
    return glassPanel(backdrop, shape, lens, alpha, thin, stroke, shadow, shading = true)
}

@Composable
internal fun Modifier.uiGlassPanel(
    page: Backdrop,
    shape: CornerBasedShape,
    opacity: Float = 1f,
    popup: Boolean = false
): Modifier {
    val dark = isAppInDarkTheme()
    val outline = remember(shape) {
        GlassShape(shape.topStart, shape.topEnd, shape.bottomEnd, shape.bottomStart, smoothing = 0f)
    }
    return appGlassPanel(
        backdrop = page,
        shape = outline,
        style = GlassDefaults.style(dark),
        alpha = opacity,
        material = if (popup) GlassMaterials.popupViewGlass(dark) else GlassMaterials.puredThinGlass(dark),
        stroke = GlassEdgeStrokes.forTheme(dark, GlassEdgeStrokes.SmallLight, GlassEdgeStrokes.SmallDark),
    )
}

/** Flat material fallback when blur effects are off or unsupported on the graphics device. */
@Composable
internal fun Modifier.uiFlatSurface(shape: Shape, opacity: Float = 1f): Modifier {
    val base = AppColors.card
    val ink = MaterialTheme.colorScheme.onSurface
    return clip(shape).background(base.copy(alpha = opacity)).border(1.dp, ink.copy(alpha = .13f), shape)
}

@Composable
internal fun Modifier.uiSurfacePanel(
    shape: Shape,
    opacity: Float = 1f,
    popup: Boolean = false,
    backdrop: ChatBackdrop? = if (popup) LocalChatScene.current else LocalChatPage.current,
): Modifier {
    val config = LocalUiSurfaceConfig.current
    return if (backdrop != null && shape is CornerBasedShape && config.live) {
        uiGlassPanel(backdrop, shape, opacity, popup)
    } else {
        uiFlatSurface(shape, opacity)
    }
}
