package ai.antigem.ui.files

import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.files.ExplorerSide
import ai.antigem.data.files.FileKinds.formatSize
import ai.antigem.data.files.storage.*
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.io.File
import java.util.concurrent.TimeUnit

internal fun localBridge(ctx: Context) =
    !AuthPreferences.isRemoteEndpoint() && !AuthPreferences(ctx).isChrootModeSync()

internal fun cleanRemoved(ctx: Context, removed: List<BinItem>) {
    val host = removed.firstOrNull()?.location?.bridge
    val local = host?.endpoint?.current() ?: localBridge(ctx)
    fun gone(path: String): Boolean {
        val file = host?.file(path) ?: StorageLocation.resolve(ctx, path)
        return removed.any { file.inside(it.original) }
    }
    if (local) IdeDaemonManager.openTabs.value.filter { !it.isModified && gone(it.path) }.forEach {
        IdeDaemonManager.closeTab(it.path)
    }
    val sameSide = when (ExplorerClipboard.side) {
        ExplorerSide.PHONE -> host == null
        ExplorerSide.BRIDGE -> local
    }
    if (sameSide) ExplorerClipboard.entries.removeAll { gone(it.path) }
}

internal suspend fun SnackbarHostState.removed(ctx: Context, result: BinResult, permanent: Boolean, refresh: () -> Unit) {
    if (result.completed.isEmpty()) {
        showSnackbar(result.message ?: L.storage.blocked)
        return
    }
    if (permanent) {
        showSnackbar(result.message ?: L.storage.deleted(result.completed.size))
        return
    }
    val action = showSnackbar(result.message ?: L.storage.moved(result.completed.size), L.common.undo,
        withDismissAction = true, duration = SnackbarDuration.Long)
    if (action == SnackbarResult.ActionPerformed) {
        val restored = RecycleBin.finish(ctx, result.completed, purge = false)
        refresh()
        showSnackbar(restored.message ?: L.storage.restored(restored.completed.size))
    }
}

@Composable
internal fun StorageDeleteDialog(targets: List<SpaceItem>, dismiss: () -> Unit, confirm: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val host = targets.first().bridge
    val days = remember { if (host == null) RecycleBin.days(ctx) else 0 }
    val shared = remember(targets) { targets.any { it.file.path.startsWith("/storage/") } }
    val openTabs by IdeDaemonManager.openTabs.collectAsState()
    val dirty = remember(targets, openTabs) {
        (host?.endpoint?.current() ?: localBridge(ctx)) && openTabs.any { tab ->
            tab.isModified && (host?.file(tab.path) ?: StorageLocation.resolve(ctx, tab.path)).let { file -> targets.any { file.inside(it.file) } }
        }
    }
    var permanent by remember { mutableStateOf(false) }
    var ack by remember { mutableStateOf(false) }
    val sizeKnown = targets.all { it.bytes >= 0 }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(L.storage.review(targets.size)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (host != null) Text(host.endpoint.title, fontWeight = FontWeight.Bold)
                if (sizeKnown) Text(formatSize(targets.sumOf { it.bytes }), style = MaterialTheme.typography.headlineSmall)
                targets.take(5).forEach { Text(it.file.path, maxLines = 2, overflow = TextOverflow.MiddleEllipsis) }
                if (targets.size > 5) Text(L.files.explorerDialogs.andValueMore(targets.size - 5))
                Text(if (dirty) L.storage.unsaved else L.storage.active, color = MaterialTheme.colorScheme.error)
                listOf(false, true).forEach { option ->
                    Row(Modifier.fillMaxWidth().clickable { permanent = option; ack = false }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(permanent == option, { permanent = option; ack = false })
                        Text(if (option) L.storage.forever else L.storage.move)
                    }
                }
                if (permanent) {
                    Row(Modifier.clickable { ack = !ack }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(ack, { ack = it })
                        Text(L.storage.irreversible, color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Text(L.storage.notFreed)
                    if (shared && host == null) Text(L.storage.sharedWarning)
                    Text(if (days == 0) L.storage.keep else L.storage.expires(days))
                }
            }
        },
        confirmButton = {
            TextButton({ confirm(permanent) }, enabled = !dirty && (!permanent || ack)) {
                Text(if (permanent) L.storage.forever else L.storage.move)
            }
        },
        dismissButton = { TextButton(dismiss) { Text(L.common.cancel) } }
    )
}

@Composable
internal fun StorageWindow(title: String, back: () -> Unit, actions: @Composable RowScope.() -> Unit = {},
    snack: SnackbarHostState, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false, dismissOnClickOutside = false)) {
        Surface(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).heightIn(min = 56.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L.common.back) }
                        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        actions()
                    }
                    content()
                }
                SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
internal fun BinWindow(host: StorageBridge?, close: () -> Unit, changed: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var entries by remember { mutableStateOf<List<BinItem>?>(null) }
    val selected = remember { mutableStateListOf<BinItem>() }
    var days by remember { mutableIntStateOf(if (host == null) RecycleBin.days(ctx) else 0) }
    var pendingDays by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var purge by remember { mutableStateOf<List<BinItem>?>(null) }
    var restoreTo by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { refresh++ }
    suspend fun load(): List<BinItem> = try { host?.list() ?: RecycleBin.list(ctx) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: L.storage.unavailable; emptyList() }
    LaunchedEffect(refresh) {
        val latest = load()
        entries = latest
        selected.retainAll(latest.toSet())
    }
    fun finish(targets: List<BinItem>, delete: Boolean, folder: File? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = RecycleBin.finish(ctx, targets, delete, folder)
                entries = load()
                selected.retainAll(entries.orEmpty().toSet())
                changed()
                error = result.message
                if (result.errors.isEmpty()) launch {
                    snack.showSnackbar(if (delete) L.storage.deleted(targets.size) else L.storage.restored(targets.size))
                }
            } finally { busy = false }
        }
    }
    StorageWindow(if (host == null) L.storage.bin else host.endpoint.title + " · " + L.storage.bin, { if (!busy) { if (selected.isEmpty()) close() else selected.clear() } },
        snack = snack, actions = {
            if (!busy && !entries.isNullOrEmpty()) IconButton({
                if (selected.isEmpty()) selected.addAll(entries.orEmpty()) else selected.clear()
            }) { Icon(if (selected.isEmpty()) Icons.Outlined.SelectAll else Icons.Outlined.Clear, if (selected.isEmpty()) L.common.selectAll else L.common.cancel) }
        }) {
        if (busy || entries == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text((if (entries.orEmpty().any { it.size == null }) "≥ " else "") +
                    formatSize(entries.orEmpty().sumOf { it.size ?: 0L }), style = MaterialTheme.typography.headlineMedium)
                Text(if (host == null) L.storage.binHint else L.storage.hostBin, style = MaterialTheme.typography.bodyMedium)
                if (host == null) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(7, 15, 30, 0).forEach { n ->
                        FilterChip(days == n, { if (n != days) pendingDays = n }, enabled = !busy,
                            label = { Text(if (n == 0) L.storage.never else L.settings.systemPages.days(n)) })
                    }
                }
                if (entries?.isEmpty() == true) Text(L.storage.empty, Modifier.padding(vertical = 24.dp))
                else if (entries != null) TextButton({ purge = entries }, enabled = !busy) { Text(L.storage.emptyBin) }
            }
            items(entries.orEmpty(), key = { it.id }) { item ->
                val checked = item in selected
                Surface(onClick = { if (checked) selected.remove(item) else selected.add(item) }, enabled = !busy,
                    shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, null)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.original.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, fontWeight = FontWeight.Medium)
                            Text(item.original.parent.orEmpty(), maxLines = 2, overflow = TextOverflow.MiddleEllipsis,
                                style = MaterialTheme.typography.bodySmall)
                            Text(listOfNotNull(item.size?.let { formatSize(it) }, formatModified(item.time)).joinToString(" · "),
                                style = MaterialTheme.typography.labelMedium)
                            if (days > 0) Text(L.storage.expiry(formatModified(item.time + TimeUnit.DAYS.toMillis(days.toLong()))),
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        if (selected.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ finish(selected.toList(), false) }, enabled = !busy) { Text(L.storage.restore(selected.size)) }
            OutlinedButton({ restoreTo = true }, enabled = !busy && selected.all { it.location == selected.first().location }) { Text(L.storage.restoreTo) }
            TextButton({ purge = selected.toList() }, enabled = !busy) { Text(L.storage.forever) }
        }
    }
    pendingDays?.let { n ->
        AlertDialog({ pendingDays = null }, title = { Text(L.storage.retention) },
            text = { Text(if (n == 0) L.storage.keep else L.storage.expires(n)) },
            confirmButton = { TextButton({ RecycleBin.retention(ctx, n); days = n; pendingDays = null }) { Text(L.common.ok) } },
            dismissButton = { TextButton({ pendingDays = null }) { Text(L.common.cancel) } })
    }
    if (restoreTo && selected.isNotEmpty()) {
        val loc = selected.first().location
        FileExplorerDialog(
            stateKey = "recycle-destination", title = L.storage.sameVolume, confirmLabel = L.storage.restore(selected.size),
            initialPath = host?.home ?: if (loc.termux) loc.home.path else loc.root.path,
            forcePhone = host == null, showClipboard = false, onDismiss = { restoreTo = false },
            onConfirmFolder = { path ->
                restoreTo = false
                finish(selected.toList(), false, host?.file(path) ?: StorageLocation.resolve(ctx, path))
            }
        )
    }
    purge?.let { targets ->
        AlertDialog({ purge = null }, title = { Text(L.storage.purge(targets.size)) },
            text = { Text(L.storage.noRecovery) }, confirmButton = {
                TextButton({ purge = null; finish(targets, true) }) { Text(L.storage.forever, color = MaterialTheme.colorScheme.error) }
            }, dismissButton = { TextButton({ purge = null }) { Text(L.common.cancel) } })
    }
    error?.let { StorageError(it) { error = null } }
}

@Composable
internal fun StorageError(message: String, dismiss: () -> Unit) {
    AlertDialog(dismiss, text = { Text(message, Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(dismiss) { Text(L.common.ok) } })
}

@Composable
internal fun PackageWindow(close: () -> Unit, changed: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var packages by remember { mutableStateOf<List<SpacePackage>?>(null) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var picked by remember { mutableStateOf<SpacePackage?>(null) }
    var plan by remember { mutableStateOf<String?>(null) }
    var clean by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try { packages = StoragePackages.installed(ctx) }
        catch (e: Exception) { error = e.message; packages = emptyList() }
    }
    StorageWindow(L.storage.installed, { if (!busy) close() }, snack = snack) {
        if (packages == null || busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            label = { Text(L.common.search) }, singleLine = true)
        val shown = remember(query, packages) { packages.orEmpty().filter { it.name.contains(query, ignoreCase = true) } }
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                Text(L.storage.packageHint, style = MaterialTheme.typography.bodyMedium)
                OutlinedButton({ clean = true }, enabled = !busy && !packages.isNullOrEmpty()) {
                    Text(L.storage.aptClean)
                }
            }
            items(shown) { pkg ->
                Row(Modifier.fillMaxWidth().clickable(enabled = !busy) { picked = pkg }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(pkg.name, fontWeight = FontWeight.Medium)
                        Text(pkg.version, style = MaterialTheme.typography.bodySmall)
                    }
                    if (pkg.protected) Icon(Icons.Outlined.Lock, L.storage.protectedItem)
                    Text(formatSize(pkg.size), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (clean) AlertDialog({ clean = false }, title = { Text(L.storage.aptClean) },
        text = { Text(L.storage.aptHint) },
        confirmButton = {
            TextButton({
                clean = false
                busy = true
                scope.launch {
                    try {
                        StoragePackages.clearDownloads(ctx)
                        changed()
                        launch { snack.showSnackbar(L.storage.cleaned) }
                    } catch (e: Exception) { error = e.message }
                    finally { busy = false }
                }
            }) { Text(L.storage.aptClean) }
        }, dismissButton = { TextButton({ clean = false }) { Text(L.common.cancel) } })
    picked?.let { pkg ->
        fun dismiss() { if (!busy) { picked = null; plan = null } }
        AlertDialog(::dismiss, title = { Text(pkg.name) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(pkg.version + " · " + formatSize(pkg.size))
                if (pkg.depends.isNotBlank()) Text(L.storage.depends(pkg.depends))
                if (pkg.protected) Text(L.storage.protectedItem)
                plan?.let { Text(it); Text(L.storage.packageWarning, color = MaterialTheme.colorScheme.error) }
                if (busy) LinearProgressIndicator()
            }
        }, confirmButton = {
            if (!pkg.protected) TextButton({
                busy = true
                val confirm = plan != null
                scope.launch {
                    try {
                        val result = StoragePackages.review(ctx, pkg, confirm)
                        if (confirm) {
                            picked = null
                            plan = null
                            changed()
                            packages = StoragePackages.installed(ctx)
                            launch { snack.showSnackbar(L.storage.uninstalled(pkg.name)) }
                        } else plan = result
                    } catch (e: Exception) { error = e.message; plan = null }
                    finally { busy = false }
                }
            }, enabled = !busy) { Text(if (plan == null) L.storage.preview else L.storage.uninstall) }
        }, dismissButton = { TextButton(::dismiss, enabled = !busy) { Text(L.common.close) } })
    }
    error?.let { StorageError(it) { error = null } }
}
