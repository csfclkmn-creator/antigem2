package ai.antigem.ui.settings.appearance

import ai.antigem.i18n.L
import ai.antigem.ui.components.pet.PetPower
import ai.antigem.ui.components.pet.PetSettings
import ai.antigem.ui.components.pet.pack.PackPower
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchDependency
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt

@Composable
internal fun PetBehavior(s: PetSettings, update: PetUpdate) {
    var reset by rememberSaveable { mutableStateOf(false) }
    searchDependency(!s.speech, "pets.settings.speech", L.pets.settings.speech) { it == "pets.settings.bubbleTime" }
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var tab by rememberSaveable { mutableIntStateOf(when (target?.substringAfterLast('.')) {
        "activity", "wander", "sleepAfter", "agentReact" -> 1
        "speech", "bubbleTime", "effects", "haptics" -> 2
        else -> 0
    }) }
    var size by remember(s.size) { mutableFloatStateOf(s.size) }
    var opacity by remember(s.opacity) { mutableFloatStateOf(s.opacity) }
    SettingsForm {
        part("area", "selector") {
            SettingsCardRow {
                TargetGrid(tab, listOf(0 to L.pets.settings.sizeLook, 1 to L.pets.settings.activityGroup, 2 to L.pets.settings.feedback)) { tab = it }
            }
        }
        part("stage", "preview") {
            SettingsPreview {
                Box(Modifier.fillMaxWidth().height(148.dp), contentAlignment = Alignment.Center) {
                    SettingsPetSample(s.kind, s.look(), Modifier.alpha(opacity), zoom = size,
                        packId = s.packId.takeIf { s.usesPack }, packLook = s.packLook(), workAnim = s.workAnim,
                        interactive = false, haptics = false, settings = s, live = tab != 1 || s.activity != 0,
                        attempt = when (tab) { 1 -> if (s.agentReact) 1 else 2; 2 -> if (s.speech) 3 else 4; else -> 0 }) { controller ->
                        if (tab == 2 && s.speech) controller.sayName()
                        if (tab == 1 && s.agentReact) controller.toggleThinking()
                    }
                }
                if (tab == 1) Text(listOf(L.common.off, L.pets.settings.activityRare,
                    L.pets.settings.activityNormal, L.pets.settings.activityOften)[s.activity] + " · " + secondsLabel(s.sleepAfterS))
            }
        }
        if (tab == 0) part("visibility", "sliders", "pets.settings.size", "pets.settings.opacity", "pets.settings.hideKeyboard") {
            SettingsCardRow {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.size, keywords = "pet bigger smaller scale") {
                        SettingsSlider(L.pets.settings.size, size, PetSettings.SIZES, 9, { L.pets.settings.multiplier("%.1f".format(it)) },
                            { size = (it * 10).roundToInt() / 10f }, onFinished = { update { it.copy(size = size) } })
                    }
                    SettingsRule(0.dp)
                    SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.opacity, keywords = "pet transparent fade") {
                        SettingsSlider(L.pets.settings.opacity, opacity, PetSettings.OPACITIES, 12, ::percent,
                            { opacity = it }, onFinished = { update { it.copy(opacity = opacity) } })
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.hideKeyboard, hint = L.pets.settings.hideKeyboardSub,
                    keywords = "pet keyboard input") {
                    SettingsSwitch(L.pets.settings.hideKeyboard, s.hideWithKeyboard,
                        { v -> update { it.copy(hideWithKeyboard = v) } }, hint = L.pets.settings.hideKeyboardSub)
                }
            }
        }
        if (tab == 1) part("activity", "choices", "pets.settings.activity", "pets.settings.wander", "pets.settings.sleepAfter", "pets.settings.agentReact") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.activity, keywords = "pet activity idle animations") {
                    val labels = listOf(L.common.off, L.pets.settings.activityRare, L.pets.settings.activityNormal, L.pets.settings.activityOften)
                    SettingsChoice(L.pets.settings.activity, s.activity, labels.mapIndexed { i, label -> i to label }) { v ->
                        update { it.copy(activity = v) }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.wander, hint = L.pets.settings.wanderSub, keywords = "pet walk move roam") {
                    SettingsSwitch(L.pets.settings.wander, s.wander, { v -> update { it.copy(wander = v) } }, hint = L.pets.settings.wanderSub)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.sleepAfter, keywords = "pet idle nap timeout") {
                    SettingsChoice(L.pets.settings.sleepAfter, s.sleepAfterS, PetSettings.SLEEP_AFTER.map { it to secondsLabel(it) }) { v ->
                        update { it.copy(sleepAfterS = v) }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.agentReact, hint = L.pets.settings.agentReactSub, keywords = "pet working celebrate") {
                    SettingsSwitch(L.pets.settings.agentReact, s.agentReact, { v -> update { it.copy(agentReact = v) } }, hint = L.pets.settings.agentReactSub)
                }
            }
        }
        if (tab == 2) part("feedback", "switches", "pets.settings.speech", "pets.settings.bubbleTime", "pets.settings.effects", "pets.settings.haptics") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.speech, keywords = "pet talk text lines") {
                    SettingsSwitch(L.pets.settings.speech, s.speech, { v -> update { it.copy(speech = v) } })
                }
                if (s.speech) SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.bubbleTime, keywords = "pet speech duration seconds") {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        SliderRow(L.pets.settings.bubbleTime, s.bubbleTime, .5f..2.5f, 7,
                            { L.pets.settings.multiplier("%.2f".format(it)) }) { v -> update { it.copy(bubbleTime = (v * 4).roundToInt() / 4f) } }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.effects, hint = L.pets.settings.effectsSub, keywords = "pet particles hearts sparkles") {
                    SettingsSwitch(L.pets.settings.effects, s.effects, { v -> update { it.copy(effects = v) } }, hint = L.pets.settings.effectsSub)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.haptics, keywords = "pet buzz haptic") {
                    SettingsSwitch(L.pets.settings.haptics, s.haptics, { v -> update { it.copy(haptics = v) } })
                }
            }
        }
        part("reset", "action", "pets.settings.restoreDefaults") {
            SearchableSetting(SettingsSection.PET_BEHAVIOR, L.pets.settings.restoreDefaults, keywords = "reset pet settings") {
                SettingsCardRow { TextButton({ reset = true }, Modifier.fillMaxWidth()) { Text(L.pets.settings.restoreDefaults) } }
            }
        }
    }
    if (reset && LocalSettingsPresented.current) AlertDialog(
        onDismissRequest = { reset = false }, title = { Text(L.pets.settings.restoreDefaults) },
        text = { Text(L.pets.settings.resetScope) },
        confirmButton = { Button(onClick = {
            update { PetSettings(kind = it.kind, looks = it.looks, packId = it.packId, packLooks = it.packLooks) }
            reset = false
        }) { Text(L.settings.dialog.reset) } },
        dismissButton = { TextButton({ reset = false }) { Text(L.common.cancel) } }
    )
}

@Composable
internal fun PetOutside(s: PetSettings, enabled: Boolean, update: PetUpdate) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    var failed by rememberSaveable { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = android.provider.Settings.canDrawOverlays(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    searchDependency(!s.outside, "pets.settings.showOutside", L.pets.settings.showOutside) {
        it == "pets.settings.showOutsideWhen" || it == "pets.settings.outsideDoubleTap"
    }
    searchDependency(!s.outside || allowed, "pets.settings.showOutside", L.pets.settings.showOutside) { it == "common.allow" }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
        SettingsPreview {
            Box(Modifier.fillMaxWidth().height(96.dp).background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))) {
                Column(Modifier.padding(12.dp)) {
                    Text(L.settings.alpha.outside, style = MaterialTheme.typography.labelMedium)
                    repeat(2) { Spacer(Modifier.padding(top = 8.dp).fillMaxWidth(.58f).height(6.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))) }
                }
                if (s.outside && enabled && allowed) SettingsPetSample(s.kind, s.look(), Modifier.align(Alignment.BottomEnd),
                    zoom = .85f, packId = s.packId.takeIf { s.usesPack }, packLook = s.packLook(),
                    workAnim = s.workAnim, interactive = false, haptics = false, live = false)
            }
            Text(when {
                !enabled -> L.pets.settings.disabled
                !s.outside -> L.pets.settings.overlayOff
                !allowed -> L.pets.settings.needsOverlay
                s.outsideWhen == PetSettings.OUTSIDE_WORKING -> L.pets.settings.whileAgentWorksSub
                else -> L.pets.settings.alwaysOutsideSub
            }, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(SettingsGap))
        SettingsCardRow {
            SearchableSetting(SettingsSection.PET_OUTSIDE, L.pets.settings.showOutside, hint = L.pets.settings.showOutsideSub, keywords = "pet overlay home screen") {
                SettingsSwitch(L.pets.settings.showOutside, s.outside, { v -> update { it.copy(outside = v) } },
                    hint = L.pets.settings.showOutsideSub)
            }
            if (s.outside && !allowed) {
                Text(L.pets.settings.overlayHint, Modifier.padding(horizontal = 16.dp))
                SearchableSetting(SettingsSection.PET_OUTSIDE, L.common.allow, keywords = "pet overlay permission") {
                    TextButton(onClick = {
                        failed = runCatching {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:${context.packageName}")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                        }.isFailure
                    }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(L.common.allow) }
                }
                if (failed) Text(L.pets.settings.overlayError, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            }
        }
        if (s.outside) {
            Spacer(Modifier.height(SettingsGap))
            SettingsCardRow {
                SearchableSetting(SettingsSection.PET_OUTSIDE, L.pets.settings.showOutsideWhen, keywords = "pet overlay agent") {
                    SettingsChoice(L.pets.settings.showOutsideWhen, s.outsideWhen,
                        listOf(PetSettings.OUTSIDE_ALWAYS to L.common.always, PetSettings.OUTSIDE_WORKING to L.pets.settings.whileAgentWorks)) { v ->
                        update { it.copy(outsideWhen = v) }
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.PET_OUTSIDE, L.pets.settings.outsideDoubleTap, keywords = "pet outside action gesture") {
                    SettingsChoice(L.pets.settings.outsideDoubleTap, s.outsideDoubleTap,
                        listOf(PetSettings.TAP_NOTHING to L.pets.settings.tapNothing, PetSettings.TAP_FLOAT to L.pets.settings.tapFloat,
                            PetSettings.TAP_APP to L.pets.settings.tapApp)) { v -> update { it.copy(outsideDoubleTap = v) } }
                }
                Text(if (s.outsideDoubleTap == PetSettings.TAP_NOTHING) L.pets.settings.tapNothingSub else L.pets.settings.tapChatSub,
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun PetPowerPage(s: PetSettings, update: PetUpdate) {
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
        SettingsPreview {
            val move = if (s.moveFps == 0) L.pets.settings.screenRate else L.pets.settings.fps(s.moveFps)
            Text(L.settings.alpha.powerIdle + " · " + L.pets.settings.fps(s.idleFps) +
                " → " + L.settings.alpha.powerMove + " · " + move +
                " → " + L.settings.alpha.powerStop + " · " + secondsLabel(s.restAfterS))
        }
        SearchableSetting(SettingsSection.PET_POWER, L.pets.settings.power, hint = L.pets.settings.powerSub, keywords = "fps frame rate cpu saver") {
            SettingsCardRow {
                SettingsGroupLabel(L.pets.settings.power)
                Column(Modifier.selectableGroup()) {
                    PetPower.entries.forEach { p ->
                        val (name, hint) = when (p) {
                            PetPower.SAVER -> L.pets.settings.saver to L.pets.settings.saverSub
                            PetPower.BALANCED -> L.pets.settings.balanced to L.pets.settings.balancedSub
                            PetPower.LIVELY -> L.pets.settings.lively to L.pets.settings.livelySub
                            PetPower.ALWAYS -> L.pets.settings.always to L.pets.settings.alwaysSub
                        }
                        if (p.ordinal > 0) SettingsRule()
                        CheckedSetting(name, s.power == p) { update { it.withPower(p) } }
                        if (s.power == p) Text(hint, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (s.power == null) Text(L.pets.settings.customSub, Modifier.padding(16.dp))
                if (s.restAfterS == 0) Text(L.pets.settings.alwaysWarning(s.idleFps), Modifier.padding(16.dp),
                    color = ai.antigem.theme.AppColors.warning)
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.PET_POWER, L.pets.settings.goStill, keywords = "pet stop moving") {
                SettingsChoice(L.pets.settings.goStill, s.restAfterS, PetSettings.REST_AFTER.map { it to secondsLabel(it) }) { v ->
                    update { it.copy(restAfterS = v) }
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.PET_POWER, L.pets.settings.idleFps, keywords = "pet idle fps") {
                SettingsChoice(L.pets.settings.idleFps, s.idleFps, PetSettings.IDLE_FPS.map { it to L.pets.settings.fps(it) }) { v ->
                    update { it.copy(idleFps = v) }
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.PET_POWER, L.pets.settings.moveFps, keywords = "pet motion fps") {
                SettingsChoice(L.pets.settings.moveFps, s.moveFps, PetSettings.MOVE_FPS.map {
                    it to if (it == 0) L.pets.settings.screenRate else L.pets.settings.fps(it)
                }) { v -> update { it.copy(moveFps = v) } }
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.PET_POWER, L.pets.packs.workAnim, keywords = "pet working calm still") {
                WorkAnimation(s, update)
            }
        }
    }
}

@Composable
internal fun WorkAnimation(s: PetSettings, update: PetUpdate) {
    var reason by remember { mutableStateOf(PackPower.reason()) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val refresh = { PackPower.still(); reason = PackPower.reason() }
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh() }
        owner.lifecycle.addObserver(observer)
        PackPower.listen(refresh)
        onDispose { PackPower.unlisten(refresh); owner.lifecycle.removeObserver(observer) }
    }
    Column {
        SettingsChoice(L.pets.packs.workAnim, s.workAnim, listOf(0 to L.pets.packs.workFull, 1 to L.pets.packs.workCalm,
            2 to L.pets.packs.workStill)) { v -> update { it.copy(workAnim = v) } }
        Text(when (s.workAnim) {
            0 -> L.pets.packs.workFullSub
            2 -> L.pets.packs.workStillSub
            else -> L.pets.packs.workCalmSub
        }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
        reason?.let {
            Text(L.pets.packs.stillNow(when (it) {
                "saver" -> L.pets.packs.reasonSaver
                "animations" -> L.pets.packs.reasonAnimations
                else -> L.pets.packs.reasonHot
            }), Modifier.padding(16.dp), color = ai.antigem.theme.AppColors.warning)
        }
    }
}

private fun secondsLabel(s: Int): String = when {
    s <= 0 -> L.common.never
    s < 60 -> L.pets.settings.secondsShort(s)
    else -> L.pets.settings.minutesShort(s / 60)
}
