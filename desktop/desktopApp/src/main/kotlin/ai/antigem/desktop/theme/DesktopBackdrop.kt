package ai.antigem.desktop.theme

import ai.antigem.theme.LocalUiSurfaceConfig
import ai.antigem.theme.UiSurfaceConfig
import ai.antigem.ui.components.ChatMenuHost
import ai.antigem.ui.components.ChatMenuKind
import ai.antigem.ui.components.ChatOverlays
import ai.antigem.ui.components.LocalChatKey
import ai.antigem.ui.components.LocalChatLive
import ai.antigem.ui.components.LocalChatOverlays
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.LocalChatScene
import ai.antigem.ui.components.capturePage
import ai.antigem.ui.components.hiddenWhileOffscreen
import ai.antigem.ui.components.rememberPane
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntSize
import java.awt.GraphicsEnvironment
import kotlinx.coroutines.delay
import org.jetbrains.skia.RuntimeEffect
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

/**
 * Recovery switch for desktop visual effects.
 * Set [allowLiveEffects] to `false` to force flat material globally while keeping themes,
 * fonts, typography, and `appearance.prefs` intact.
 */
internal object DesktopAppearanceDefaults {
    @Volatile
    var allowLiveEffects: Boolean = true
}

/**
 * Probes Skiko / Skia shader capability safely on desktop JVM.
 *
 * Miuix's Skiko implementation unconditionally reports `isRuntimeShaderSupported() == true`;
 * this probe additionally gates out headless sessions, software Skiko renderers, the recovery
 * switch, and environments where Skia `RuntimeEffect` compilation fails.
 */
internal object DesktopBackdropSupport {
    private val shaderProbeOk: Boolean by lazy {
        runCatching {
            val effect = RuntimeEffect.makeForShader(
                "uniform float u_alpha; half4 main(float2 c) { return half4(0.0, 0.0, 0.0, u_alpha); }"
            )
            effect.close()
            true
        }.getOrDefault(false)
    }

    internal fun isSoftwareRenderApi(renderApiProperty: String?): Boolean {
        val normalized = renderApiProperty?.trim()?.uppercase() ?: return false
        return normalized.startsWith("SOFTWARE")
    }

    fun probeEffectsAvailable(
        allowLiveEffects: Boolean = DesktopAppearanceDefaults.allowLiveEffects,
        headless: Boolean = GraphicsEnvironment.isHeadless(),
        renderApi: String? = System.getProperty("skiko.renderApi"),
    ): Boolean {
        if (!allowLiveEffects || headless || isSoftwareRenderApi(renderApi)) return false
        return runCatching {
            isRuntimeShaderSupported() && isRenderEffectSupported() && shaderProbeOk
        }.getOrDefault(false)
    }
}

/**
 * Desktop window host providing shared [ChatOverlays], on-demand scene backdrop capture,
 * and flat material fallback when effects are disabled or unsupported.
 *
 * When `surfaceConfig.live` is `false`, no `LayerBackdrop` is allocated and no shaders are run;
 * all shared components (`ChatHeaderBand`, `ChatCircleButton`, `ChatMenuHost`, `uiSurfacePanel`)
 * automatically render their opaque flat material equivalents.
 */
@Composable
internal fun DesktopBackdropWindow(
    surfaceConfig: UiSurfaceConfig,
    conversationKey: String = "desktop-workspace",
    pageVisible: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val overlays = remember { ChatOverlays() }
    val live = surfaceConfig.live
    val surface = MaterialTheme.colorScheme.surface
    val page = if (live && pageVisible) rememberPane(surface) else null
    val demand = overlays.menu?.let { it.kind != ChatMenuKind.History } == true || overlays.sheets > 0
    val scene = if (live) {
        var retained by remember { mutableStateOf(false) }
        LaunchedEffect(demand) {
            if (!demand && retained) delay(350)
            retained = demand
        }
        if (demand || retained) rememberPane(surface, page) else null
    } else null

    CompositionLocalProvider(
        LocalUiSurfaceConfig provides surfaceConfig,
        LocalChatOverlays provides overlays,
        LocalChatLive provides live,
        LocalChatKey provides conversationKey,
        LocalChatPage provides page,
        LocalChatScene provides scene,
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(surface)
                .onPreviewKeyEvent(overlays::onKey)
                .onGloballyPositioned { coordinates ->
                    if (coordinates.size != IntSize.Zero) overlays.windowSize = coordinates.size
                }
        ) {
            Box(
                Modifier.fillMaxSize()
                    .capturePage(scene)
                    .background(surface)
                    .hiddenWhileOffscreen(overlays.menu == null),
                content = content,
            )
            ChatMenuHost(overlays, scene)
        }
    }
}
