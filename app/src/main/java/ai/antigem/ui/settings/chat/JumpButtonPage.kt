package ai.antigem.ui.settings.chat

import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.components.chatSymbolVector
import ai.antigem.ui.chat.jumpPlacement
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.data.preferences.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import top.yukonga.miuix.kmp.icon.symbol.ArrowDown
import kotlin.math.roundToInt

private fun formatJumpDelay(delayMs: Long): String = when {
    delayMs <= 0L -> L.common.never
    delayMs % 1000L == 0L -> L.settings.chrootSettingsScreens.ageSeconds(delayMs / 1000L)
    else -> L.settings.chrootSettingsScreens.ageSeconds(delayMs / 1000.0)
}

@Composable
internal fun JumpButtonPage(onDismiss: () -> Unit) {
    val config by ai.antigem.data.preferences.JumpButtonSetting.config.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(
        config.position == ai.antigem.data.preferences.JumpButtonPosition.CENTER,
        "settings.dialog.jumpButtonPosition", L.settings.dialog.jumpButtonPosition
    ) { it == "settings.personal.edge" }
    var previewIdle by remember(config.idleDelayMs) { mutableStateOf(false) }
    val idleFadeActive = config.idleOpacity < 1f && config.idleDelayMs > 0L
    val effectivePreviewIdle = previewIdle && idleFadeActive
    val previewAlpha by animateFloatAsState(
        targetValue = if (effectivePreviewIdle) config.idleOpacity else 1f,
        animationSpec = tween(if (effectivePreviewIdle) 220 else 90),
        label = "Jump preview alpha"
    )
    val defaultConfig = remember { ai.antigem.data.preferences.JumpButtonConfig() }

    var trial by remember(config) { mutableStateOf(false) }
    val ready = ai.antigem.ui.settings.LocalSettingsReady.current
    LaunchedEffect(trial, ready) {
        if (trial && ready) {
            previewIdle = false
            kotlinx.coroutines.delay(config.idleDelayMs)
            previewIdle = true
            kotlinx.coroutines.delay(1000)
            previewIdle = false
            trial = false
        }
    }
    ai.antigem.ui.settings.search.searchDependency(!idleFadeActive, "settings.dialog.jumpButtonFadeAfter",
        L.settings.dialog.jumpButtonFadeAfter) { it == "settings.alpha.tryFade" }
    val preview: @Composable () -> Unit = {
        SettingsCardRow {
            SearchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.livePreview) {
                Column(Modifier.fillMaxWidth()) {
                    SettingsGroupLabel(L.settings.dialog.livePreview)
                    Box(Modifier.padding(horizontal = 16.dp)) { JumpDiagram(previewAlpha) }
                    if (idleFadeActive) TargetGrid(effectivePreviewIdle,
                        listOf(false to L.common.active, true to L.settings.dialog.jumpButtonIdle)) {
                        trial = false
                        previewIdle = it
                    }
                }
            }
            if (idleFadeActive) SearchableSetting(SettingsSection.CHAT_JUMP, L.settings.alpha.tryFade) {
                TextButton({ trial = true }, enabled = !trial, modifier = Modifier.padding(horizontal = 8.dp)) { Text(L.settings.alpha.tryFade) }
            }
        }
    }
    val controls: @Composable () -> Unit = {
        SettingsCardRow {
            SearchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonPosition) {
                Column {
                    SettingsGroupLabel(L.settings.dialog.jumpButtonPosition)
                    val choices = listOf(JumpButtonPosition.LEFT to L.settings.dialog.jumpButtonLeft,
                        JumpButtonPosition.CENTER to L.settings.dialog.jumpButtonCenter,
                        JumpButtonPosition.RIGHT to L.settings.dialog.jumpButtonRight)
                    TargetGrid(config.position, if (LocalLayoutDirection.current == LayoutDirection.Rtl) choices.reversed() else choices) {
                        JumpButtonSetting.update(config.copy(position = it))
                    }
                }
            }
            SettingsRule()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (config.position != ai.antigem.data.preferences.JumpButtonPosition.CENTER) {
                    val sideLabel = if (config.position == ai.antigem.data.preferences.JumpButtonPosition.LEFT) {
                        L.settings.dialog.jumpButtonFromLeftEdge
                    } else {
                        L.settings.dialog.jumpButtonFromRightEdge
                    }
                    JumpSliderControl(
                        modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.personal.edge, keywords = "left right"),
                        label = L.settings.personal.edge + " · " + sideLabel,
                        valueText = L.settings.shell.distance(config.sideOffsetDp),
                        value = config.sideOffsetDp.toFloat(),
                        valueRange = 0f..48f,
                        steps = 23,
                        onValueChange = { v ->
                            val snapped = ((v / 2f).roundToInt() * 2).coerceIn(0, 48)
                            ai.antigem.data.preferences.JumpButtonSetting.update(config.copy(sideOffsetDp = snapped))
                        }
                    )
                }

                if (config.position != JumpButtonPosition.CENTER) SettingsRule(0.dp)
                // Height above input (0..48 dp, 2 dp steps)
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonBottomGap),
                    label = L.settings.dialog.jumpButtonBottomGap,
                    valueText = L.settings.shell.distance(config.bottomOffsetDp),
                    value = config.bottomOffsetDp.toFloat(),
                    valueRange = 0f..48f,
                    steps = 23,
                    onValueChange = { v ->
                        val snapped = ((v / 2f).roundToInt() * 2).coerceIn(0, 48)
                        ai.antigem.data.preferences.JumpButtonSetting.update(config.copy(bottomOffsetDp = snapped))
                    }
                )
            }
        }
        SettingsCardRow {
            SettingsGroupLabel(L.settings.alpha.visibility)
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonBackgroundOpacity),
                    label = L.settings.dialog.jumpButtonBackgroundOpacity,
                    valueText = L.settings.shell.percent((config.defaultOpacity * 100).roundToInt()),
                    value = config.defaultOpacity,
                    valueRange = 0.5f..1f,
                    steps = 9,
                    onValueChange = { v ->
                        previewIdle = false
                        val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.5f, 1f)
                        ai.antigem.data.preferences.JumpButtonSetting.update(config.copy(defaultOpacity = snapped))
                    }
                )

                SettingsRule(0.dp)
                // Idle opacity (25%..100%, 5% steps)
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonIdleOpacity),
                    label = L.settings.dialog.jumpButtonIdleOpacity,
                    valueText = L.settings.shell.percent((config.idleOpacity * 100).roundToInt()),
                    value = config.idleOpacity,
                    valueRange = 0.25f..1f,
                    steps = 14,
                    onValueChange = { v ->
                        val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0.25f, 1f)
                        previewIdle = snapped < 1f && config.idleDelayMs > 0L
                        ai.antigem.data.preferences.JumpButtonSetting.update(config.copy(idleOpacity = snapped))
                    }
                )

                SettingsRule(0.dp)
                // Fade after delay (0 = Never, 0.5s..10s in 0.5s steps)
                if (config.idleOpacity >= 1f) Text(L.settings.alpha.fadeReason, style = MaterialTheme.typography.bodySmall)
                val delayHalfSeconds = (config.idleDelayMs / 500L).toInt().coerceIn(0, 20)
                JumpSliderControl(
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.jumpButtonFadeAfter),
                    label = L.settings.dialog.jumpButtonFadeAfter,
                    valueText = formatJumpDelay(config.idleDelayMs),
                    value = delayHalfSeconds.toFloat(),
                    valueRange = 0f..20f,
                    steps = 19,
                    onValueChange = { v ->
                        val units = v.roundToInt().coerceIn(0, 20)
                        val ms = units * 500L
                        if (ms == 0L) previewIdle = false
                        ai.antigem.data.preferences.JumpButtonSetting.update(config.copy(idleDelayMs = ms))
                    }
                )
            }
        }
        SettingsCardRow {
            SettingsActions(Modifier.fillMaxWidth().padding(horizontal = 8.dp), Arrangement.SpaceBetween) {
                TextButton({ previewIdle = false; JumpButtonSetting.reset() },
                    modifier = Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.settings.dialog.reset),
                    enabled = config != defaultConfig) { Text(L.settings.dialog.reset) }
                TextButton(onDismiss, Modifier.searchableSetting(SettingsSection.CHAT_JUMP, L.common.done)) { Text(L.common.done) }
            }
        }
    }
    val scroll = rememberScrollState()
    // Pin only when there is room for both the example and the focused control.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        if (maxHeight >= 650.dp && maxWidth >= 320.dp && scale <= 1.3f) {
            Column(Modifier.fillMaxSize().padding(settingsPadding(scroll, true))) {
                preview()
                Spacer(Modifier.height(SettingsGap))
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(SettingsGap)) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
                preview()
                controls()
            }
        }
    }
}

@Composable
internal fun JumpDiagram(opacity: Float, handle: String? = null, edge: Boolean = false) {
    val config by JumpButtonSetting.config.collectAsState()
    val c = MaterialTheme.colorScheme
    val label = when (config.position) {
        JumpButtonPosition.LEFT -> L.settings.dialog.jumpButtonLeft
        JumpButtonPosition.RIGHT -> L.settings.dialog.jumpButtonRight
        JumpButtonPosition.CENTER -> L.settings.dialog.jumpButtonCenter
    }
    val description = L.chat.screen.jumpToBottom + " · " + label + " · " + L.settings.shell.distance(config.bottomOffsetDp)
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description }) {
        Box(Modifier.fillMaxWidth().height(94.dp)) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                listOf(.65f, .87f, .42f, .74f).forEach {
                    Spacer(Modifier.fillMaxWidth(it).height(6.dp).background(c.onSurface.copy(.14f), CircleShape))
                }
            }
            Box(Modifier.align(Alignment.BottomStart).jumpPlacement(config)
                .padding(bottom = config.bottomOffsetDp.dp).size(40.dp).alpha(opacity)
                .background(c.surface.copy(config.defaultOpacity), CircleShape), contentAlignment = Alignment.Center) {
                Icon(chatSymbolVector(MiuixIcons.Symbol.ArrowDown), null, Modifier.size(18.dp))
            }
            if (handle != null) SavedHandle(handle, edge)
        }
        Spacer(Modifier.fillMaxWidth().height(16.dp).background(c.surface, CircleShape))
    }
}

@Composable
private fun JumpSliderControl(modifier: Modifier, label: String, valueText: String, value: Float,
    valueRange: ClosedFloatingPointRange<Float>, steps: Int, onValueChange: (Float) -> Unit) {
    Box(modifier) { SettingsSlider(label, value, valueRange, steps, { valueText }, onValueChange) }
}
