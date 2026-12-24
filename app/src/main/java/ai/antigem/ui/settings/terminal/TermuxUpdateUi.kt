package ai.antigem.ui.settings.terminal

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.TermuxSystemUpdate
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.pc.PcConnect
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.setupForeground
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.SetupPtyDialog
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.PriorityHigh
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Re-evaluate on foreground entry, including when the app was left open for several weeks. */
@Composable
internal fun dueTermuxUpdatePeriod(prefs: AuthPreferences): Long? {
    val app = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pc by PcConnect.activeId.collectAsState()
    val path by ChrootManager.activePath.collectAsState()
    var due by remember(prefs, pc, path) { mutableStateOf<Long?>(null) }
    LaunchedEffect(prefs, lifecycle, pc, path) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            prefs.termuxReminderBase.distinctUntilChanged().collectLatest { base ->
                due = null
                if (!withContext(Dispatchers.IO) { TermuxSystemUpdate.available(app, prefs) }) return@collectLatest
                val now = System.currentTimeMillis()
                if (base <= 0 || base > now) {
                    // A legacy install without a recorded date starts its first interval today.
                    try {
                        prefs.resetTermuxReminder()
                    } catch (_: java.io.IOException) {
                        // Try again on the next foreground entry.
                    }
                    return@collectLatest
                }
                delay(TermuxSystemUpdate.INTERVAL_MS - (now - base))
                if (withContext(Dispatchers.IO) { TermuxSystemUpdate.available(app, prefs) }) due = base
            }
        }
    }
    return if (AuthPreferences.currentRemoteMode || prefs.isChrootModeSync()) null else due
}

/** The same consent and terminal are used by the scheduled reminder and the manual Settings action. */
@Composable
internal fun TermuxUpdatePrompt(
    prefs: AuthPreferences, reminder: Boolean, onStart: () -> Unit, onDismiss: () -> Unit
) {
    val text = L.settings.terminal
    val scope = rememberCoroutineScope()
    var declining by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf("") }
    val phrase = TermuxSystemUpdate.SKIP_PHRASE
    fun back() {
        if (saving) return
        if (declining) {
            declining = false
            typed = ""
        } else if (!reminder) onDismiss()
    }
    AlertDialog(
        onDismissRequest = ::back,
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = !reminder || declining),
        icon = { Icon(Icons.Outlined.SystemUpdateAlt, null) },
        title = { Text(if (declining) text.skipUpdateTitle else text.updateTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (declining) {
                    Text(text.skipUpdateReason)
                    Text(phrase, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = typed, onValueChange = { typed = it },
                        label = { Text(text.confirmSkip) }, singleLine = true, enabled = !saving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(text.updateReason)
                }
            }
        },
        confirmButton = {
            if (declining) {
                TextButton(enabled = typed == phrase && !saving, onClick = {
                    if (typed == phrase && !saving) {
                        saving = true
                        scope.launch {
                            try {
                                prefs.resetTermuxReminder()
                                onDismiss()
                            } catch (_: java.io.IOException) {
                                ai.antigem.ui.components.AppToastHelper.showToast(text.writeFailed)
                            } finally {
                                saving = false
                            }
                        }
                    }
                }) { Text(text.skipUpdate) }
            } else {
                Button(onClick = onStart) { Text(L.common.update) }
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = {
                if (reminder && !declining) declining = true else back()
            }) {
                Text(when {
                    declining -> L.common.back
                    reminder -> text.declineUpdate
                    else -> L.common.cancel
                })
            }
        }
    )
}

/** The window owns visibility across screen changes. The update manager owns the shell. */
internal enum class UpdateView { CLOSED, EXPANDED, MINIMIZED }

internal val LocalUpdateView = staticCompositionLocalOf<MutableState<UpdateView>> { error("No update window") }

@Composable
internal fun TermuxUpdateHost(prefs: AuthPreferences) {
    var view by LocalUpdateView.current
    if (view == UpdateView.CLOSED) return
    val x = rememberSaveable { mutableFloatStateOf(1f) }
    val y = rememberSaveable { mutableFloatStateOf(.34f) }
    val app = LocalContext.current.applicationContext
    val state by TermuxSystemUpdate.state.collectAsState()
    val terminal = state.session
    val text = L.settings.terminal
    if (view == UpdateView.MINIMIZED) {
        if (state.running || state.error != null) {
            TermuxUpdateBubble(state.error != null, x, y) { view = UpdateView.EXPANDED }
        } else {
            LaunchedEffect(terminal) {
                view = UpdateView.CLOSED
                if (terminal != null) ai.antigem.ui.components.AppToastHelper.showToast(text.upToDate)
            }
        }
        return
    }
    val dismiss = { view = if (state.running) UpdateView.MINIMIZED else UpdateView.CLOSED }
    val retry = { TermuxSystemUpdate.start(app, prefs) }
    if (terminal != null) {
        SetupPtyDialog(
            session = terminal, title = text.updateLinux,
            onDismiss = dismiss, showProgress = state.running
        ) {
            if (state.error != null) TextButton(onClick = retry) { Text(L.common.retry) }
        }
    } else if (state.running || state.error != null) {
        AlertDialog(
            onDismissRequest = dismiss,
            properties = DialogProperties(dismissOnClickOutside = false),
            title = { Text(text.updateLinux) },
            text = { if (state.running) LinearProgressIndicator(Modifier.fillMaxWidth()) else Text(state.error.orEmpty()) },
            confirmButton = { if (!state.running) TextButton(onClick = retry) { Text(L.common.retry) } },
            dismissButton = {
                TextButton(onClick = dismiss) { Text(if (state.running) text.minimizeUpdate else L.common.close) }
            }
        )
    } else {
        // Activity state may have survived a process restart. Never run an update from restored UI state.
        LaunchedEffect(Unit) { dismiss() }
    }
}

/** No timers or animation. Only the icon handles input, so the rest of the window stays usable. */
@Composable
private fun TermuxUpdateBubble(
    failed: Boolean, x: MutableFloatState, y: MutableFloatState, restore: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accent = if (failed) colors.error else colors.primary
    val label = if (failed) L.settings.terminal.restoreFailedUpdate else L.settings.terminal.restoreUpdate
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val size = 48.dp
    val side = with(LocalDensity.current) { size.toPx() }
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp)) {
        val width = (constraints.maxWidth - side).coerceAtLeast(0f)
        val height = (constraints.maxHeight - side).coerceAtLeast(0f)
        Box(
            Modifier.offset { IntOffset((width * x.floatValue).roundToInt(), (height * y.floatValue).roundToInt()) }
                .size(size)
                .pointerInput(width, height, rtl) {
                    detectDragGestures { change, drag ->
                        change.consume()
                        if (width > 0f) {
                            val dx = if (rtl) -drag.x else drag.x
                            x.floatValue = (x.floatValue + dx / width).coerceIn(0f, 1f)
                        }
                        if (height > 0f) y.floatValue = (y.floatValue + drag.y / height).coerceIn(0f, 1f)
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null,
                    role = Role.Button, onClick = restore
                )
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(), shape = CircleShape, color = colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, accent.copy(alpha = .45f)), shadowElevation = 5.dp
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Terminal, label, Modifier.size(24.dp), tint = accent)
                }
            }
            Box(
                Modifier.align(Alignment.BottomEnd).size(19.dp).background(accent, CircleShape)
                    .border(1.5.dp, colors.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (failed) Icons.Default.PriorityHigh else Icons.Default.ArrowDownward,
                    null, Modifier.size(13.dp), tint = if (failed) colors.onError else colors.onPrimary
                )
            }
        }
    }
}

@Composable
internal fun TermuxUpdateAction(prefs: AuthPreferences, terminal: TerminalSettingsState, installed: Boolean?) {
    val app = LocalContext.current.applicationContext
    val installer by LocalEnvironmentManager.installerState.collectAsState()
    val path by ChrootManager.activePath.collectAsState()
    val pc by PcConnect.activeId.collectAsState()
    if (!TermuxSystemUpdate.supported(prefs, installer)) return
    // Keep the last file check through navigation. The manager checks again before upgrading.
    if (setupForeground(waitForTransition = false)) LaunchedEffect(app, installer, installed, path, pc) {
        terminal.termuxInstalled = withContext(Dispatchers.IO) { LocalEnvironmentManager.isTermuxInstalled(app) }
    }
    if ((terminal.termuxInstalled ?: installed) != true) return
    val state by TermuxSystemUpdate.state.collectAsState()
    var prompt by rememberSaveable { mutableStateOf(false) }
    var view by LocalUpdateView.current
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL, L.settings.terminal.updateLinux, keywords = "termux pkg upgrade packages") {
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    if (state.running || view == UpdateView.MINIMIZED) view = UpdateView.EXPANDED else prompt = true
                }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.SystemUpdateAlt, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                Text(L.settings.terminal.updateLinux, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                if (state.running) Text(L.common.updating, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (!LocalSettingsPresented.current) return
    if (prompt) TermuxUpdatePrompt(prefs, reminder = false, onStart = {
        prompt = false
        TermuxSystemUpdate.start(app, prefs)
        view = UpdateView.EXPANDED
    }, onDismiss = { prompt = false })
}
