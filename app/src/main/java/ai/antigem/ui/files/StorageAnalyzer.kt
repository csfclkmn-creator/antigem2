package ai.antigem.ui.files

import ai.antigem.data.files.FileKinds.formatSize
import ai.antigem.data.files.ExplorerEntry
import ai.antigem.data.files.ExplorerSide
import ai.antigem.data.files.FileOpener
import ai.antigem.data.files.storage.*
import ai.antigem.data.local.TermuxStorageSetupManager
import ai.antigem.i18n.L
import android.os.StatFs
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.*
import java.io.File
import kotlin.math.abs

private enum class ViewMode { OVERVIEW, CONTENTS, FILES, FOLDERS, CLEANUP, GROWTH, MAP }
private val ViewMode.label get() = when (this) {
    ViewMode.OVERVIEW -> L.storage.overview
    ViewMode.CONTENTS -> L.storage.contents
    ViewMode.FILES -> L.storage.largest
    ViewMode.FOLDERS -> L.storage.folders
    ViewMode.CLEANUP -> L.storage.cleanup
    ViewMode.GROWTH -> L.storage.growth
    ViewMode.MAP -> L.storage.map
}
private val SpaceGroup.label get() = when (this) {
    SpaceGroup.PROJECTS -> L.common.projects
    SpaceGroup.DEPENDENCIES -> L.storage.deps
    SpaceGroup.BUILDS -> L.storage.builds
    SpaceGroup.CACHE -> L.storage.cache
    SpaceGroup.PACKAGES -> L.storage.runtime
    SpaceGroup.AGENTS -> L.storage.agents
    SpaceGroup.MODELS -> L.storage.models
    SpaceGroup.HISTORY -> L.storage.history
    SpaceGroup.TEMP -> L.storage.temp
    SpaceGroup.VIDEO -> L.storage.videos
    SpaceGroup.IMAGE -> L.storage.photos
    SpaceGroup.AUDIO -> L.storage.audio
    SpaceGroup.DOCUMENT -> L.storage.docs
    SpaceGroup.ARCHIVE -> L.storage.archives
    SpaceGroup.APPS -> L.storage.apps
    SpaceGroup.OTHER -> L.storage.other
}

private data class Visit(val report: ScanReport, val mode: ViewMode, val group: SpaceGroup?)

@Composable
internal fun StorageAnalyzer(initialPath: String? = null, startBin: Boolean = false, phone: Boolean = false,
    expectedOwner: StorageEndpoint? = null, expectedInstance: String? = null,
    onChanged: () -> Unit = {}, close: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val endpoint = remember { expectedOwner ?: StorageEndpoint(ctx) }
    var owner by remember { mutableStateOf<StorageBridge?>(null) }
    var connecting by remember { mutableStateOf(!endpoint.local && !phone) }
    val snack = remember { SnackbarHostState() }
    var locations by remember { mutableStateOf<List<StorageLocation>>(emptyList()) }
    var location by remember { mutableStateOf<StorageLocation?>(null) }
    var folder by remember { mutableStateOf<File?>(null) }
    var progress by remember { mutableStateOf<ScanProgress?>(null) }
    var report by remember { mutableStateOf<ScanReport?>(null) }
    var scan by remember { mutableStateOf<Job?>(null) }
    var free by remember { mutableLongStateOf(0L) }
    var allowed by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(ViewMode.OVERVIEW) }
    var group by remember { mutableStateOf<SpaceGroup?>(null) }
    var bin by remember { mutableStateOf(startBin && !connecting) }
    var packages by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<SpaceItem?>(null) }
    var browse by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<List<SpaceItem>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    var dirty by remember { mutableStateOf(false) }
    var binIndex by remember { mutableStateOf<List<BinItem>>(emptyList()) }
    val history = remember { mutableStateListOf<Visit>() }
    val selection = remember { mutableStateMapOf<File, SpaceItem>() }

    fun stop() {
        scan?.cancel()
        scan = null
        progress = null
    }
    fun start(loc: StorageLocation, target: File = loc.root) {
        stop()
        selection.clear()
        error = null
        folder = target
        location = loc
        report = null
        mode = ViewMode.OVERVIEW
        group = null
        allowed = loc.accessible(ctx)
        if (!allowed) return
        val task = scope.launch(start = CoroutineStart.LAZY) {
            val mine = currentCoroutineContext().job
            try {
                if (loc.bridge == null) free = withContext(Dispatchers.IO) { StatFs(loc.root.path).availableBytes }
                report = StorageScan.run(ctx, loc, target) { update ->
                    if (mine.isActive) progress = update
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: L.storage.blocked
            } finally {
                if (scan === mine) { scan = null; progress = null }
            }
        }
        scan = task
        task.start()
    }
    fun reset() {
        dirty = false
        history.clear()
        location?.let { start(it, folder ?: it.root) }
    }
    fun changed() {
        dirty = true
        onChanged()
    }
    fun back() {
        when {
            busy -> return
            selection.isNotEmpty() -> selection.clear()
            group != null -> group = null
            mode != ViewMode.OVERVIEW -> mode = ViewMode.OVERVIEW
            history.isNotEmpty() -> {
                stop()
                val prior = history.removeAt(history.lastIndex)
                report = prior.report
                folder = prior.report.folder
                mode = prior.mode
                group = prior.group
            }
            else -> { stop(); close() }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    LaunchedEffect(revision) {
        val local = withContext(Dispatchers.IO) { StorageLocation.locations(ctx) }
        val current = location
        if (current == null && !endpoint.local && !phone) {
            try {
                val host = endpoint.connect(expectedInstance)
                owner = host
                locations = listOf(host.location) + local
                if (startBin) {
                    location = host.location
                    bin = true
                } else {
                    val target = initialPath?.takeUnless { it == "~" }?.let(host::file) ?: host.location.root
                    start(host.location, target)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { locations = local; error = e.message ?: L.storage.unavailable }
            connecting = false
            return@LaunchedEffect
        }
        locations = listOfNotNull(owner?.location) + local
        if (current == null) {
            val wanted = initialPath?.let { path ->
                withContext(Dispatchers.IO) { StorageLocation.fromExplorer(ctx, path, true, local) }
            }
            val loc = local.firstOrNull { wanted != null && it.includes(wanted) }
            if (wanted != null && loc == null) error = L.storage.blocked
            else if (!startBin) {
                val chosen = loc ?: if (phone) local.first { !it.termux } else local.first()
                start(chosen, wanted ?: chosen.root)
            }
        } else if (current !in locations || !current.accessible(ctx)) {
            stop()
            report = null
            allowed = false
        } else if (!allowed) start(current, folder ?: current.root)
    }
    LaunchedEffect(bin, report, revision) {
        if (!bin && report != null) {
            binIndex = try { location?.bridge?.list() ?: RecycleBin.list(ctx) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { emptyList() }
        }
    }
    if (bin) {
        BinWindow(location?.bridge, {
            bin = false
            if (startBin) close() else if (dirty) reset()
        }, ::changed)
    }
    if (packages) PackageWindow({ packages = false; if (dirty) reset() }, ::changed)
    if (bin || packages) return
    if (connecting) {
        AlertDialog(close, title = { Text(endpoint.title) }, text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(close) { Text(L.common.cancel) } })
        return
    }
    if (startBin) {
        error?.let { StorageError(it, close) }
        return
    }

    StorageWindow(if (selection.isEmpty()) L.storage.title else L.storage.selected(selection.size), ::back,
        snack = snack, actions = {
            if (selection.isEmpty()) {
                IconButton({ stop(); bin = true }, enabled = !busy) { Icon(Icons.Outlined.DeleteOutline, L.storage.bin) }
                IconButton({ reset() }, enabled = !busy && scan == null && location != null) {
                    Icon(Icons.Outlined.Refresh, L.common.refresh)
                }
            } else IconButton({ deleting = selection.values.toList() }, enabled = !busy) {
                Icon(Icons.Outlined.Delete, L.common.delete, tint = MaterialTheme.colorScheme.error)
            }
        }) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            locations.forEach { loc ->
                FilterChip(selected = loc == location, enabled = !busy,
                    onClick = { if (loc != location || folder != loc.root) { history.clear(); start(loc) } },
                    leadingIcon = { Icon(if (loc.bridge != null) Icons.Outlined.Computer else if (loc.termux) Icons.Outlined.Terminal else Icons.Outlined.Storage, null, Modifier.size(18.dp)) },
                    label = { Text(loc.title) })
            }
        }
        val current = location
        val data = report
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (current != null && folder != current.root) {
            Text(folder?.path.orEmpty(), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                maxLines = 2, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.labelMedium)
        }
        when {
            current == null -> if (locations.isEmpty()) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                else Text(L.storage.unavailable, Modifier.padding(16.dp))
            !allowed -> Column(Modifier.padding(16.dp)) {
                Text(if (current in locations) L.files.fileExplorer.antigemNeedsAllFilesAccessTo else L.storage.unmounted)
                if (current in locations) Button({ TermuxStorageSetupManager.requestStoragePermission(ctx) }) { Text(L.common.allow) }
            }
            scan != null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val p = progress
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatSize(p?.bytes ?: 0), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    OutlinedButton(::stop) { Text(L.common.cancel) }
                }
                Text(L.storage.scanning(p?.count ?: 0))
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(p?.path.orEmpty(), maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                    style = MaterialTheme.typography.bodySmall)
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    p?.groups?.entries?.sortedByDescending { it.value }?.forEach {
                        Text(it.key.label + "   " + formatSize(it.value), Modifier.padding(vertical = 4.dp))
                    }
                }
            }
            data == null -> Column(Modifier.padding(16.dp)) {
                Text(L.storage.stopped)
                Button({ reset() }) { Text(L.storage.scan) }
            }
            else -> {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ViewMode.entries.forEach { page ->
                        if (page != ViewMode.CLEANUP || current.termux || current.bridge != null) FilterChip(mode == page && group == null, {
                            group = null
                            mode = page
                            selection.clear()
                        }, label = { Text(page.label) })
                    }
                }
                val category = group
                val rows = when {
                    category != null -> data.grouped[category].orEmpty()
                    mode == ViewMode.FILES -> data.largest
                    mode == ViewMode.FOLDERS -> data.folders
                    mode == ViewMode.CLEANUP -> data.cleanup
                    mode == ViewMode.GROWTH -> data.growth
                    else -> data.children
                }
                fun toggle(item: SpaceItem) {
                    if (busy || !current.removable(item)) return
                    if (selection.remove(item.file) != null) return
                    selection.keys.filter { it.inside(item.file) || item.file.inside(it) }.forEach { selection.remove(it) }
                    selection[item.file] = item
                }
                fun open(item: SpaceItem) {
                    if (busy) return
                    if (selection.isNotEmpty()) toggle(item)
                    else if (!item.directory) details = item
                    else {
                        if (history.size == 6) history.removeAt(0)
                        history.add(Visit(data, mode, category))
                        start(current, item.file)
                    }
                }
                if (selection.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(formatSize(selection.values.sumOf { it.bytes }), Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        TextButton({ selection.clear() }) { Text(L.common.cancel) }
                        TextButton({ deleting = selection.values.toList() }, enabled = !busy) { Text(L.common.delete) }
                    }
                }
                key(data.folder, mode, category) {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (mode == ViewMode.OVERVIEW && category == null) {
                            if (current.bridge != null) item { Text(L.storage.hostScope, style = MaterialTheme.typography.bodySmall) }
                            item { Breakdown(data, data.available ?: free) { group = it; selection.clear() } }
                            if (current.termux && data.folder == current.root) item {
                                OutlinedButton({ packages = true }, Modifier.fillMaxWidth(), enabled = !busy) {
                                    Icon(Icons.Outlined.Inventory2, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(L.storage.installed)
                                }
                            }
                            if (data.folder == current.root) item {
                                val items = binIndex.filter { it.location.root == current.root }
                                if (items.isNotEmpty()) {
                                    OutlinedButton({ bin = true }, Modifier.fillMaxWidth(), enabled = !busy) {
                                        Icon(Icons.Outlined.DeleteOutline, null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(L.storage.binSummary(items.size, (if (items.any { it.size == null }) "≥ " else "") +
                                            formatSize(items.sumOf { it.size ?: 0L })))
                                    }
                                }
                            }
                            if (current.bridge == null && data.folder == current.root) item {
                                var enabled by remember(current) { mutableStateOf(ScanSchedule.enabled(ctx, current)) }
                                Row(Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch) {
                                    ScanSchedule.set(ctx, current, it)
                                    enabled = it
                                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(L.storage.idle, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    Switch(enabled, null)
                                }
                            }
                            item { SectionLabel(L.storage.contents) }
                        } else {
                            item {
                                Text(category?.label ?: mode.label, style = MaterialTheme.typography.titleLarge)
                                if (category != null) Text(formatSize(data.groups[category] ?: 0L))
                                if (mode == ViewMode.CLEANUP) Text(L.storage.cleanupWarning)
                                if (mode == ViewMode.GROWTH) Text(if (data.skipped > 0) L.storage.partial(data.skipped) else if (data.since == 0L) L.storage.baseline
                                    else L.storage.compared(formatModified(data.since)))
                            }
                            if (mode == ViewMode.MAP) item { StorageMap(rows, ::open) }
                            if (mode == ViewMode.GROWTH && data.trend.isNotEmpty()) item { Trend(data.trend) }
                        }
                        if (rows.isEmpty()) item { Text(L.storage.noItems, Modifier.padding(vertical = 16.dp)) }
                        else item { Text(L.storage.ranked(rows.size), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(rows, key = { it.file.path }) { item ->
                            SpaceRow(item, data.bytes, current.removable(item), selection.containsKey(item.file),
                                { open(item) }, { toggle(item) }, { if (!busy) details = item })
                        }
                    }
                }
            }
        }
    }
    error?.let { StorageError(it) { error = null; if (location == null && initialPath != null) close() } }
    details?.let { item ->
        AlertDialog({ details = null }, title = { Text(item.file.name, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(item.file.path)
                    Text(L.storage.onDisk(formatSize(item.bytes), formatSize(item.logical)))
                    Text(formatModified(item.modified * 1000))
                    if (item.bridge == null && !item.directory && location?.termux == false) TextButton({
                        details = null
                        scope.launch {
                            FileOpener.uriFor(ctx, item.file.path, item.logical, local = true)
                                .onSuccess { error = FileOpener.view(ctx, it, item.file.name) }
                                .onFailure { error = it.message ?: L.storage.blocked }
                        }
                    }) { Text(L.common.open) }
                    if (location?.removable(item) == true) TextButton({
                        details = null; deleting = listOf(item)
                    }) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) }
                    else Text(L.storage.protectedItem)
                }
            }, confirmButton = {
                TextButton({
                    details = null
                    if (item.bridge?.endpoint?.current() == false) error = L.storage.wrongHost
                    else browse = if (item.directory) item.file else item.file.parentFile
                }) {
                    Text(L.storage.show)
                }
            }, dismissButton = { TextButton({ details = null }) { Text(L.common.close) } })
    }
    browse?.let {
        val host = location?.bridge
        FileExplorerDialog(if (host == null) "analyzer-local" else "analyzer-host", { browse = null; if (dirty) reset() },
            initialPath = host?.native(it) ?: it.path, forcePhone = host == null, showClipboard = false, onFilesChanged = ::changed)
    }
    deleting?.let { targets ->
        StorageDeleteDialog(targets, { deleting = null }) { permanent ->
            deleting = null
            busy = true
            scope.launch {
                val result = try { RecycleBin.remove(ctx, targets, permanent) } finally { busy = false }
                if (result.completed.isNotEmpty()) {
                    cleanRemoved(ctx, result.completed)
                    changed()
                    reset()
                }
                snack.removed(ctx, result, permanent) { changed(); reset() }
            }
        }
    }
}

@Composable
private fun palette(): List<Color> = with(MaterialTheme.colorScheme) {
    listOf(primary, tertiary, secondary, primaryContainer, tertiaryContainer, secondaryContainer)
}

@Composable
private fun Breakdown(data: ScanReport, free: Long, show: (SpaceGroup) -> Unit) {
    val colors = palette()
    val groups = remember(data.groups) { data.groups.entries.sortedByDescending { it.value } }
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(L.storage.allocated, style = MaterialTheme.typography.labelLarge)
            Text(formatSize(data.bytes), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
            Text(L.storage.summary(data.count, formatSize(data.logical), formatSize(free)), style = MaterialTheme.typography.bodySmall)
            data.delta?.let {
                Text(L.storage.difference((if (it > 0) "+" else if (it < 0) "−" else "") + formatSize(abs(it)),
                    formatModified(data.since)), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }
            if (data.trend.size >= 2 && data.trend.last().bytes - data.trend.first().bytes >= 1_073_741_824L)
                Text(L.storage.increase(formatSize(data.trend.last().bytes - data.trend.first().bytes),
                    formatModified(data.trend.first().time)), color = MaterialTheme.colorScheme.error)
            if (data.skipped > 0) Text(L.storage.partial(data.skipped), color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(18.dp).clip(RoundedCornerShape(9.dp))) {
                groups.forEachIndexed { i, entry ->
                    if (entry.value > 0) Box(Modifier.weight(entry.value.toFloat() / data.bytes.coerceAtLeast(1))
                        .fillMaxHeight().background(colors[i % colors.size]))
                }
            }
            groups.forEachIndexed { i, entry ->
                Row(Modifier.fillMaxWidth().clickable { show(entry.key) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(12.dp).background(colors[i % colors.size], RoundedCornerShape(4.dp)))
                    Text(entry.key.label, Modifier.weight(1f))
                    Text(formatSize(entry.value), fontWeight = FontWeight.Medium)
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null)
                }
            }
        }
    }
}

@Composable
private fun SpaceRow(item: SpaceItem, total: Long, removable: Boolean, selected: Boolean,
    open: () -> Unit, toggle: () -> Unit, info: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow)
        .combinedClickableCompat(onClick = open, onLongClick = if (removable) toggle else info,
            onLongClickLabel = if (removable) L.storage.selectItem else L.common.details)
        .padding(start = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val action = if (removable) L.storage.selectItem else L.storage.protectedItem
        IconButton(if (removable) toggle else info, Modifier.semantics { contentDescription = action }) {
            if (!removable || selected) {
                Icon(if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.Lock, null, tint = scheme.primary)
            } else {
                val entry = remember(item) { ExplorerEntry(item.file.name, item.file.path, item.directory,
                    item.logical, item.modified * 1000) }
                CompositionLocalProvider(LocalExplorerSide provides ExplorerSide.PHONE) {
                    EntryIcon(entry, 36.dp, thumbnails = item.bridge == null)
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(item.file.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(item.file.parent.orEmpty(), maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            Text(formatSize(item.bytes) + (item.change?.let { "   +" + formatSize(it) } ?: ""),
                style = MaterialTheme.typography.labelLarge, color = scheme.primary)
            Box(Modifier.fillMaxWidth().height(4.dp).background(scheme.surfaceContainerHighest)) {
                Box(Modifier.fillMaxWidth((item.bytes.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f))
                    .fillMaxHeight().background(scheme.primary))
            }
        }
        IconButton(info) { Icon(Icons.Outlined.Info, L.common.details) }
    }
}

/** Binary treemap. Partition by bytes, splitting along the longer edge of each remaining rectangle. */
@Composable
private fun StorageMap(rows: List<SpaceItem>, open: (SpaceItem) -> Unit) {
    val entries = remember(rows) { rows.filter { it.bytes > 0 }.take(16) }
    if (entries.isEmpty()) return
    val colors = palette()
    Text(L.storage.mapHint(entries.size), style = MaterialTheme.typography.bodySmall)
    BoxWithConstraints(Modifier.fillMaxWidth().height(278.dp).clip(RoundedCornerShape(18.dp))) {
        val width = maxWidth
        val height = maxHeight
        @Composable
        fun tile(start: Int, end: Int, x: Float, y: Float, w: Float, h: Float) {
            if (end - start == 1) {
                val item = entries[start]
                val bg = colors[start % colors.size]
                Box(Modifier.offset(width * x, height * y).size(width * w, height * h).padding(1.dp)
                    .background(bg, RoundedCornerShape(6.dp)).clickable { open(item) }.padding(5.dp)) {
                    if (width * w > 40.dp && height * h > 24.dp) {
                        Text(item.file.name + "\n" + formatSize(item.bytes), maxLines = 2,
                            overflow = TextOverflow.Ellipsis, color = contentColorFor(bg),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            } else {
                val sum = entries.subList(start, end).sumOf { it.bytes }
                var split = start
                var part = 0L
                do { part += entries[split++].bytes } while (split < end - 1 && part < sum / 2)
                val ratio = part.toFloat() / sum
                if (width * w > height * h) {
                    tile(start, split, x, y, w * ratio, h)
                    tile(split, end, x + w * ratio, y, w * (1 - ratio), h)
                } else {
                    tile(start, split, x, y, w, h * ratio)
                    tile(split, end, x, y + h * ratio, w, h * (1 - ratio))
                }
            }
        }
        tile(0, entries.size, 0f, 0f, 1f, 1f)
    }
}

@Composable
private fun Trend(points: List<SpaceSample>) {
    val peak = points.maxOf { it.bytes }.coerceAtLeast(1)
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(L.storage.recent, fontWeight = FontWeight.Medium)
            points.asReversed().forEach { point ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(formatModified(point.time), style = MaterialTheme.typography.labelMedium)
                    Box(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth(point.bytes.toFloat() / peak).height(10.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(5.dp)))
                    }
                    Text(formatSize(point.bytes), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
