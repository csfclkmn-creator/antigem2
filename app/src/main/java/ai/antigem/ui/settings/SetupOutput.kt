package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.i18n.L
import ai.antigem.data.clipboard.SafeClipboard
import androidx.compose.ui.platform.LocalContext
import ai.antigem.ui.settings.components.SettingsCardRow
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.collect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/** Read-only projection of a manager run. A change of step must not reset the reader's choice. */
@Composable
internal fun SetupOutput(
    tool: String, run: Long, running: Boolean, stage: String?, lines: List<String>,
    message: String?, error: Boolean, dismiss: () -> Unit,
    stopping: Boolean, stop: () -> Unit,
    steps: List<String> = emptyList(), index: Int = 0,
    hidden: Boolean, setHidden: (Boolean) -> Unit,
    recovery: @Composable () -> Unit = {},
    showTerminal: (() -> Unit)? = null
) {
    if (!running && message == null && lines.isEmpty() && showTerminal == null) return
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (running) {
                Text(if (stopping) L.settings.setup.stopping else stage ?: L.common.starting,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.Medium)
                if (steps.size > 1) {
                    LinearProgressIndicator(progress = { index.toFloat() / steps.size }, modifier = Modifier.fillMaxWidth())
                } else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (steps.size > 1 && (running || message != null)) {
                var detail by rememberSaveable(run) { mutableStateOf(false) }
                TextButton(onClick = { detail = !detail }) {
                    Text(if (detail) L.common.hide else L.settings.setup.details)
                }
                if (detail) {
                    steps.forEachIndexed { i, part ->
                        val status = when {
                            i < index || (!running && !error && message != null) -> L.common.done
                            i > index -> L.settings.setup.next
                            running -> L.settings.setup.current
                            else -> L.settings.adbConnect.notChecked
                        }
                        Hint(L.settings.shell.versionStatus(part, status))
                    }
                }
            }
            if (message != null && !stopping) {
                Row {
                    Text(message, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    TextButton(onClick = dismiss) { Text(L.common.dismiss) }
                }
            }
            if (!running && message != null && error) {
                recovery()
                val context = LocalContext.current
                // Only fixed UI labels leave this page. Never copy shell text, URLs, paths or manager exceptions.
                val summary = L.settings.setup.issue(tool, steps.getOrNull(index) ?: L.common.failed)
                TextButton(onClick = { SafeClipboard.copy(context, tool, summary) }) {
                    Text(L.settings.setup.copyIssue)
                }
            }
            if (showTerminal != null) {
                OutlinedButton(onClick = showTerminal) { Text(L.settings.rea.showTerminal) }
            } else if (lines.isNotEmpty()) {
                InstallationLog(lines, run, running, hidden, setHidden)
            }
            if (running) {
                Hint(L.settings.setup.keepOpen)
                TextButton(enabled = !stopping, onClick = stop) { Text(L.common.stop) }
            }
        }
    }
}

/** No PTY or keyboard here. Keep the same position across expand, including when the log rolls over. */
@Composable
internal fun InstallationLog(
    lines: List<String>, run: Long, running: Boolean,
    hidden: Boolean? = null, setHidden: ((Boolean) -> Unit)? = null
) {
    var openedRun by rememberSaveable { mutableLongStateOf(run) }
    var localVisible by rememberSaveable { mutableStateOf(running) }
    if (openedRun != run) SideEffect { openedRun = run; localVisible = running }
    val visible = if (running && hidden != null) !hidden else localVisible
    var expanded by rememberSaveable(run) { mutableStateOf(false) }
    val scroll = key(run) { rememberScrollState() }
    var follow by rememberSaveable(run) { mutableStateOf(true) }
    SettingsActions(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
        TextButton(onClick = {
            localVisible = !visible
            setHidden?.invoke(visible)
        }) {
            Text(if (visible) L.settings.setup.hideLog else L.settings.setup.viewLog)
        }
        if (visible) TextButton(onClick = { expanded = true }) { Text(L.common.expand) }
    }
    if ((!visible && !expanded) || !LocalSettingsReady.current) return
    val latest by rememberUpdatedState(lines)
    var body by remember(run) { mutableStateOf("") }
    LaunchedEffect(run) {
        snapshotFlow { latest }.collect {
            delay(100)
            val snapshot = latest
            body = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                snapshot.takeLast(600).joinToString("\n").takeLast(96_000)
            }
        }
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.isScrollInProgress to scroll.canScrollForward }.collect { (moving, below) ->
            if (moving) follow = !below
        }
    }
    LaunchedEffect(scroll.maxValue, follow) {
        if (follow && !scroll.isScrollInProgress && scroll.maxValue != Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue)
    }
    val reader: @Composable (Modifier) -> Unit = { modifier ->
        if (body.isEmpty()) Text(L.common.loading) else LogText(body, scroll, modifier)
        TextButton(onClick = { follow = !follow }) {
            Text(if (follow) L.settings.setup.pause else L.settings.setup.latest)
        }
    }
    if (expanded) {
        Dialog(onDismissRequest = { expanded = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.safeDrawingPadding().padding(16.dp)) {
                    Row {
                        Text(L.settings.setup.log, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        TextButton(onClick = { expanded = false }) { Text(L.common.close) }
                    }
                    reader(Modifier.weight(1f))
                }
            }
        }
    } else reader(Modifier.heightIn(max = 224.dp))
}

@Composable
private fun LogText(body: String, scroll: ScrollState, modifier: Modifier) {
    SelectionContainer(modifier.fillMaxWidth().verticalScroll(scroll)) {
        Text(body, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 17.sp)
    }
}

@Composable
internal fun InstallReview(
    source: String, location: String, parts: List<String>, needsFiles: Boolean,
    onCancel: () -> Unit, onInstall: () -> Unit, action: String? = null, total: String? = null
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(L.settings.setup.review) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(location)
                Text(L.settings.rea.fromSource(source))
                if (total != null) Text(L.settings.setup.total(total))
                if (needsFiles) Text(L.settings.rea.theSetupFilesAreDownloadedFirst)
                parts.forEachIndexed { i, part -> Text(L.settings.shell.step(i + 1, part)) }
            }
        },
        confirmButton = { Button(onClick = onInstall) { Text(action ?: L.settings.shell.installSelected(parts.size)) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(L.common.cancel) } }
    )
}

@Composable
internal fun DoctorResult(at: Long?, passed: Boolean, output: List<String>) {
    if (at == null) return
    val whenChecked = remember(at) { java.text.DateFormat.getDateTimeInstance().format(java.util.Date(at)) }
    Text(L.settings.setup.checked(whenChecked, if (passed) L.common.ready else L.settings.setup.failed),
        color = if (passed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
    if (output.isNotEmpty()) {
        val versions = remember(at) {
            val version = Regex("""\d+\.\d+""")
            output.asSequence().filter { line ->
                line.length < 160 && !line.startsWith("$") && version.containsMatchIn(line)
            }.take(10).toList()
        }
        if (versions.isNotEmpty()) Mono(versions.joinToString("\n"))
        InstallationLog(output, at, running = false)
    }
}

@Composable
internal fun <T : Any> rememberSetupChoices(vararg defaults: T): androidx.compose.runtime.snapshots.SnapshotStateList<T> {
    // Preserve an explicitly empty selection too. listSaver treats an empty saved list as no state.
    val saver = androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.snapshots.SnapshotStateList<T>, ArrayList<T>>(
        save = { ArrayList(it) },
        restore = { it.toMutableStateList() }
    )
    return rememberSaveable(saver = saver) { mutableStateListOf(*defaults) }
}

@Composable
internal fun SetupDisclosure(title: String, expanded: Boolean, change: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    SettingsCardRow {
        TextButton(onClick = { change(!expanded) }, modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp)
            Text(if (expanded) L.common.hide else L.common.show)
        }
    }
}

/** A visit may still be composed behind search, another page, or Android's permission activity.
 * Only passive local reads can start before the transition finishes. */
@Composable
internal fun setupForeground(waitForTransition: Boolean = true): Boolean {
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var resumed by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return resumed && (if (waitForTransition) LocalSettingsReady.current else LocalSettingsPresented.current)
}

/** Compact steps keep the selected plan outside the disclosure. Hidden source drafts stay visit-owned. */
@Composable
internal fun SetupStep(
    number: Int, title: String, badge: String?,
    initiallyOpen: Boolean = false, reveal: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    LaunchedEffect(target?.token, reveal) {
        if (reveal || target?.title == title) open = true
    }
    SettingsCardRow {
        Column(Modifier.fillMaxWidth()) {
            TextButton(onClick = { open = !open }, modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp)) {
                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(L.settings.shell.step(number, title), color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp, lineHeight = 21.sp)
                    if (badge != null) Hint(badge)
                }
                Text(if (open) L.common.hide else L.common.show)
            }
            if (open) holder.SaveableStateProvider("details") {
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
            }
        }
    }
}
