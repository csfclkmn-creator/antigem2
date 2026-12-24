package ai.antigem.ui.jarvis

import ai.antigem.data.jarvis.JarvisPreferences as P
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ai.antigem.data.jarvis.JarvisAvatar
import ai.antigem.ui.components.AppDropdownMenu
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.settings.search.searchDependency
import ai.antigem.ui.settings.search.searchableSetting
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun ScreenPreview() {
    val size by P.orbSize.state.collectAsState()
    val style by P.orbStyle.state.collectAsState()
    val status by P.showActivity.state.collectAsState()
    val transcript by P.showTranscript.state.collectAsState()
    SettingsPreview {
        Text(if (style == "floating") L.jarvis.settings.floatingCard else L.jarvis.settings.fullScreen)
        Row(Modifier.heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (size != "hidden") IdleOrb(idleOrbSize(size), 0, false)
            Column {
                if (size == "hidden") Text(L.jarvis.settings.hidden)
                if (status) Text(L.settings.assistants.working, style = MaterialTheme.typography.labelLarge)
                if (transcript) Text(L.settings.assistants.speech)
            }
        }
    }
}

@Composable
internal fun ConversationDisplay() {
    ScreenPreview()
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.keepTheScreenOn, hint = L.jarvis.settings.whileItsActiveWhileJarvisListens, keywords = "awake display wake lock", jarvis = "jarvis_keep_screen_on") {
            SettingsChoice(L.jarvis.settings.keepTheScreenOn, P.keepScreenOn.state.collectAsState().value,
                listOf("always" to L.jarvis.settings.whileJarvisIsOn, "active" to L.jarvis.settings.whileItsActive, "off" to L.common.never), P.keepScreenOn::set)
        }
        JarvisHint(L.jarvis.settings.whileItsActiveWhileJarvisListens)
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.settings.assistants.display, jarvis = "jarvis_orb_style") {
            SettingsChoice(L.settings.assistants.display, P.orbStyle.state.collectAsState().value,
                listOf("floating" to L.jarvis.settings.floatingCard, "fullscreen" to L.jarvis.settings.fullScreen), P.orbStyle::set)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.orbWhileIdle, hint = L.jarvis.settings.dragTheOrbAnywhereItRests, keywords = "size bubble hide tiny", jarvis = "jarvis_idle_orb") {
            SettingsChoice(L.jarvis.settings.orbWhileIdle, P.orbSize.state.collectAsState().value,
                listOf("tiny" to L.jarvis.settings.tiny, "small" to L.jarvis.settings.small, "normal" to L.jarvis.settings.normal, "hidden" to L.jarvis.settings.hidden), P.orbSize::set)
        }
        JarvisHint(L.jarvis.settings.dragTheOrbAnywhereItRests)
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.vibrateWhenListeningStarts, keywords = "haptic buzz", jarvis = "jarvis_haptics") {
            SettingsSwitch(L.jarvis.settings.vibrateWhenListeningStarts, P.haptics.state.collectAsState().value, P.haptics::set)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.showWhatJarvisIsDoing, hint = L.jarvis.settings.aSlimStatusLineCheckingThe, keywords = "activity status line", jarvis = "jarvis_show_activity") {
            SettingsSwitch(L.jarvis.settings.showWhatJarvisIsDoing, P.showActivity.state.collectAsState().value, P.showActivity::set, hint = L.jarvis.settings.aSlimStatusLineCheckingThe)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.JARVIS_CONVERSATION, L.jarvis.settings.showWhatJarvisHeardAndSaid, keywords = "transcript captions subtitles", jarvis = "jarvis_show_transcript") {
            SettingsSwitch(L.jarvis.settings.showWhatJarvisHeardAndSaid, P.showTranscript.state.collectAsState().value, P.showTranscript::set)
        }
    }
}

@Composable
internal fun OutsideApp() {
    val context = LocalContext.current
    val floating by P.floating.state.collectAsState()
    var canDraw by remember { mutableStateOf(android.provider.Settings.canDrawOverlays(context)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) canDraw = android.provider.Settings.canDrawOverlays(context)
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    searchDependency(canDraw, "jarvis.settings.floatOverOtherApps", L.jarvis.settings.floatOverOtherApps) {
        it == "common.allow"
    }
    val openOverlaySettings = {
        runCatching {
            context.startActivity(
                android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}"))
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        Unit
    }
    SettingsCardRow {
        SearchableSetting(
            SettingsSection.JARVIS_OUTSIDE, L.jarvis.settings.floatOverOtherApps, hint = L.jarvis.settings.outsideAntigemTheOrbFloatsOver,
            keywords = "overlay draw orb bubble"
        ) {
            SettingsSwitch(
                L.jarvis.settings.floatOverOtherApps,
                floating, onChange = { on ->
                    P.floating.set(on)
                    if (on) P.floatingHidden.set(false)
                    if (on && !canDraw) openOverlaySettings()
                }, hint = L.jarvis.settings.outsideAntigemTheOrbFloatsOver
            )
        }
        JarvisHint(if (canDraw) L.common.allowed else L.jarvis.settings.needsDisplayOverOtherAppsFor)
        if (!canDraw) JarvisInset {
            TextButton(onClick = openOverlaySettings, modifier = Modifier.searchableSetting(
                SettingsSection.JARVIS_OUTSIDE, L.common.allow, keywords = "overlay permission")) { Text(L.common.allow) }
        }
    }
}

@Composable
internal fun JarvisAvatarSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val on by P.avatarEnabled.state.collectAsState()
    val fill by P.avatarScale.state.collectAsState()
    val version by JarvisAvatar.version.collectAsState()
    var previews by remember { mutableStateOf<Map<JarvisAvatar.Slot, androidx.compose.ui.graphics.ImageBitmap>>(emptyMap()) }
    var loaded by remember(version) { mutableStateOf(false) }
    LaunchedEffect(version) {
        previews = JarvisAvatar.loadAll()
        loaded = true
    }
    // survives the activity being recreated while the system picker is open
    var pickFor by rememberSaveable { mutableStateOf<JarvisAvatar.Slot?>(null) }
    var crop by remember { mutableStateOf<Pair<JarvisAvatar.Slot, android.graphics.Bitmap>?>(null) }
    var removing by remember { mutableStateOf<JarvisAvatar.Slot?>(null) }
    var menuFor by remember { mutableStateOf<JarvisAvatar.Slot?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val picker = rememberFilePickerLauncher(ActivityResultContracts.GetContent()) { uri ->
        val slot = pickFor
        pickFor = null
        if (uri == null || slot == null) return@rememberFilePickerLauncher
        busy = true
        scope.launch {
            val bmp = JarvisAvatar.decodeSource(context, uri)
            busy = false
            if (bmp == null) toast(L.jarvis.settings.avatarCouldNotRead) else crop = slot to bmp
        }
    }
    val folderPicker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberFilePickerLauncher
        busy = true
        scope.launch {
            val n = JarvisAvatar.importFolder(context, uri)
            busy = false
            if (n > 0) {
                if (!P.avatarEnabled.value) P.avatarEnabled.set(true)
                toast(L.jarvis.settings.avatarImported(n))
            } else {
                toast(L.jarvis.settings.avatarNoneFound)
            }
        }
    }
    fun pick(slot: JarvisAvatar.Slot) {
        pickFor = slot
        try { picker.launch("image/*") } catch (_: Throwable) { pickFor = null; toast(L.jarvis.settings.avatarNoPicker) }
    }
    fun label(slot: JarvisAvatar.Slot) = when (slot) {
        JarvisAvatar.Slot.IDLE -> L.jarvis.settings.avatarIdle
        JarvisAvatar.Slot.LISTENING -> L.jarvis.settings.avatarListening
        JarvisAvatar.Slot.THINKING -> L.jarvis.settings.avatarThinking
        JarvisAvatar.Slot.SPEAKING -> L.jarvis.settings.avatarSpeaking
        JarvisAvatar.Slot.ATTENTION -> L.jarvis.settings.avatarAttention
        JarvisAvatar.Slot.BANNER -> L.jarvis.settings.avatarBanner
    }

    SettingsCardRow {
        SearchableSetting(
            SettingsSection.JARVIS_AVATAR, L.jarvis.settings.customAvatar, hint = L.jarvis.settings.customAvatarHint,
            keywords = "picture image photo face orb"
        ) {
            SettingsSwitch(L.jarvis.settings.customAvatar, on, P.avatarEnabled::set, hint = L.jarvis.settings.customAvatarHint)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            JarvisAvatar.Slot.entries.forEach { slot ->
                val img = previews[slot]
                val target = when (slot) {
                    JarvisAvatar.Slot.IDLE -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarIdle)
                    JarvisAvatar.Slot.LISTENING -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarListening)
                    JarvisAvatar.Slot.THINKING -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarThinking)
                    JarvisAvatar.Slot.SPEAKING -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarSpeaking)
                    JarvisAvatar.Slot.ATTENTION -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarAttention)
                    JarvisAvatar.Slot.BANNER -> Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarBanner)
                }
                Column(target.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box {
                        Box(
                            Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                .semantics { contentDescription = label(slot) }
                                .border(1.dp, MaterialTheme.colorScheme.outline, androidx.compose.foundation.shape.CircleShape)
                                .clickable(enabled = !busy) { if (img != null) menuFor = slot else pick(slot) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (img != null) androidx.compose.foundation.Image(img, null, Modifier.fillMaxSize())
                            else Icon(Icons.Outlined.Add, L.common.add)
                        }
                        AppDropdownMenu(expanded = menuFor == slot, onDismissRequest = { menuFor = null }) {
                            DropdownMenuItem(text = { Text(L.common.change) }, onClick = { menuFor = null; pick(slot) })
                            DropdownMenuItem(text = { Text(L.jarvis.settings.avatarAdjust) }, onClick = {
                                menuFor = null
                                busy = true
                                scope.launch {
                                    val src = JarvisAvatar.loadSource(slot)
                                    busy = false
                                    if (src == null) toast(L.jarvis.settings.avatarCouldNotRead) else crop = slot to src
                                }
                            })
                            DropdownMenuItem(text = { Text(L.common.remove) }, onClick = {
                                menuFor = null
                                removing = slot
                            })
                        }
                    }
                    Text(label(slot), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        JarvisHint(L.jarvis.settings.avatarSlotsHint)
        if (on && JarvisAvatar.Slot.IDLE !in previews) JarvisHint(L.jarvis.settings.avatarNoIdleHint)
        searchDependency(!on || (loaded && previews.isEmpty()), "jarvis.settings.customAvatar", L.jarvis.settings.customAvatar) {
            it == "jarvis.settings.avatarSize"
        }
        if (on && previews.isNotEmpty()) JarvisInset {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.searchableSetting(SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarSize, keywords = "avatar scale").weight(1f)) {
                    SettingsSlider(L.jarvis.settings.avatarSize, fill, 0.6f..1f, 0,
                        format = { L.settings.shell.percent((it * 100).roundToInt()) },
                        adjustment = .01f, onChange = P.avatarScale::set)
                }
                Spacer(Modifier.width(12.dp))
                IdleOrb(54.dp, 0, false)
            }
        }
        TextButton(modifier = Modifier.padding(horizontal = 8.dp).searchableSetting(
            SettingsSection.JARVIS_AVATAR, L.jarvis.settings.avatarImportFolder, hint = L.jarvis.settings.avatarImportFolderHint,
            keywords = "avatar pictures images"
        ), enabled = !busy, onClick = {
            try { folderPicker.launch(null) } catch (_: Throwable) { toast(L.jarvis.settings.avatarNoPicker) }
        }) { Text(L.jarvis.settings.avatarImportFolder) }
        JarvisHint(L.jarvis.settings.avatarImportFolderHint)
    }

    removing?.let { slot ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text(label(slot)) },
            text = { Text(L.settings.assistants.removePicture) },
            confirmButton = { TextButton(onClick = {
                removing = null
                scope.launch { JarvisAvatar.remove(slot) }
            }) { Text(L.common.remove) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(L.common.cancel) } })
    }
    crop?.let { (slot, bmp) ->
        AvatarCropDialog(bmp, onDismiss = { crop = null }) { source, round ->
            crop = null
            scope.launch {
                if (JarvisAvatar.save(slot, source, round)) {
                    if (!P.avatarEnabled.value) P.avatarEnabled.set(true)
                } else {
                    toast(L.jarvis.settings.avatarCouldNotSave)
                }
            }
        }
    }
}
