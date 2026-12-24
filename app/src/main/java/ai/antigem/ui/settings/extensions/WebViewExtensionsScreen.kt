package ai.antigem.ui.settings

import ai.antigem.ui.settings.agents.AgentCard
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Code
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.semantics.*
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.components.toggleRowSemantics
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ai.antigem.ui.browser.BrowserExtension
import ai.antigem.ui.browser.BrowserExtensionManager
import ai.antigem.ui.browser.PluginRepo
import ai.antigem.ui.browser.PluginRepositories
import ai.antigem.ui.browser.PluginVersions
import ai.antigem.ui.browser.RepoPlugin
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WebViewExtensionsScreen(section: SettingsSection, open: (SettingsSection) -> Unit, onChanged: () -> Unit) {
    val manager = remember { BrowserExtensionManager.instance }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var update by remember { mutableStateOf<BrowserExtension?>(null) }
    var zip by remember { mutableStateOf<Uri?>(null) }
    // Set when a new ZIP matches an installed plugin (same folder or ID): ask to update it or install a separate copy
    var conflict by remember { mutableStateOf<BrowserExtension?>(null) }
    var asNew by remember { mutableStateOf(false) }
    var folder by remember { mutableStateOf("") }
    var zipVersion by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    fun folderTaken(name: String) = manager.extensions.any { it.folderName.equals(name.trim(), ignoreCase = true) }
    fun freeFolder(base: String) = generateSequence(2) { it + 1 }.map { "${base.take(60)}-$it" }.first { !folderTaken(it) }
    var details by remember { mutableStateOf<BrowserExtension?>(null) }
    var manifest by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var installingZip by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    // ID of the plugin being zipped for download, and the plugin waiting for remove confirmation
    var exporting by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<BrowserExtension?>(null) }
    // A repository update waiting on its details dialog: the repository, the offered version, the installed plugin
    var repoUpdate by remember { mutableStateOf<Triple<PluginRepo, RepoPlugin, BrowserExtension>?>(null) }
    var deleteData by remember { mutableStateOf(false) }
    /** Runs a plugin change; the text it returns is shown as a notice. */
    fun runOperation(action: suspend () -> String?) {
        if (busy) return
        busy = true
        scope.launch {
            error = null; notice = null
            runCatching { action() }.onSuccess { notice = it; onChanged() }.onFailure { error = it.message ?: L.settings.webViewExtensions.pluginOperationFailed }
            busy = false
        }
    }
    fun install(uri: Uri, name: String, updateId: String?, copy: Boolean, previousVersion: String?) = runOperation {
        installingZip = true
        val installed = try {
            manager.installArchive(uri, name, updateId, asNew = copy)
        } finally {
            installingZip = false
        }
        if (previousVersion != null) L.settings.targets.updated(installed.folderName, PluginVersions.label(previousVersion), PluginVersions.label(installed.version))
            else L.settings.webViewExtensions.installedFoldernameLabel(installed.folderName, PluginVersions.label(installed.version))
    }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            update = null
            return@rememberFilePickerLauncher
        }
        asNew = false
        val filename = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        folder = update?.folderName ?: filename.orEmpty().substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "-").take(64).ifBlank { "my-extension" }
        scope.launch {
            reading = true
            error = null
            val inspected = runCatching { manager.archiveManifest(uri) }
            reading = false
            val data = inspected.getOrElse {
                error = L.settings.pluginDetails.couldNotRead(it.message.orEmpty())
                return@launch
            }
            manifest = data
            zipVersion = data.optString("version")
            val id = data.optString("id")
            if (update == null) conflict = manager.extensions.firstOrNull { it.folderName.equals(folder, ignoreCase = true) || (id.isNotBlank() && it.id == id) }
            zip = uri
        }
    }
    fun pickZip(extension: BrowserExtension? = null) {
        update = extension
        picker.launch(arrayOf("*/*"))
    }

    if (LocalSettingsReady.current) {
        LaunchedEffect(manager) { runCatching { manager.refreshExtensions() }.onFailure { error = it.message } }
        LaunchedEffect(section) { PluginRepositories.refreshAll() }
    }
    val repositories = section == SettingsSection.PLUGIN_REPOSITORIES
    val blocked = busy || reading || PluginRepositories.installProgress != null
    val feedback: @Composable () -> Unit = {
        val progress = PluginRepositories.installProgress
        val failure = error ?: manager.lastError
        if (failure != null || notice != null || blocked) AgentCard {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                notice?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                if (progress != null) PluginInstallProgress(progress)
                else if (blocked) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(when {
                        reading -> L.settings.pluginDetails.readingThePlugin
                        installingZip -> L.settings.extensions.zipProgress
                        else -> L.common.working
                    })
                }
            }
        }
    }
    if (repositories) {
        PluginRepositoriesTab(blocked, ::runOperation, ::folderTaken, ::freeFolder) {
            DirectoryLinks(SettingsSection.PLUGIN_AUTHORS to Icons.Outlined.Code, open = open)
            feedback()
        }
    } else SettingsList(spacing = SettingsGap) {
        item("sources") {
            DirectoryLinks(SettingsSection.PLUGIN_REPOSITORIES to Icons.Outlined.AccountTree, open = open)
        }
        item("installed") {
            AgentCard {
                Text(L.settings.webViewExtensions.addAnEnabledPluginToYour, style = MaterialTheme.typography.bodySmall)
                TextButton(modifier = Modifier.searchableSetting(
                    SettingsSection.WEBVIEW_EXTENSIONS, L.settings.webViewExtensions.installZip,
                    hint = L.settings.webViewExtensions.installCustomAntigemPluginsFromZip, keywords = "plugin file add"
                ).fillMaxWidth(), enabled = !blocked, onClick = { pickZip() }) { Text(L.settings.webViewExtensions.installZip) }
                SettingsRule(0.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.common.installed, Modifier.weight(1f).searchableSetting(SettingsSection.WEBVIEW_EXTENSIONS, L.common.installed),
                        style = MaterialTheme.typography.titleMedium)
                    TextButton(enabled = !blocked, modifier = Modifier.searchableSetting(SettingsSection.WEBVIEW_EXTENSIONS, L.common.refresh),
                        onClick = { runOperation { manager.refreshExtensions(); PluginRepositories.refreshAll(); null } }) { Text(L.common.refresh) }
                }
                if (manager.extensions.isEmpty() && !blocked) Text(L.settings.webViewExtensions.noPluginsInstalledChooseAZip)
            }
            if (error != null || manager.lastError != null || blocked || notice != null) Spacer(Modifier.height(SettingsGap))
            feedback()
        }
        items(manager.extensions, key = { "plugin:" + it.id }) { extension ->
            AgentCard {
                Row(Modifier.toggleRowSemantics(extension.isEnabled, { enabled -> runOperation { manager.setEnabled(extension.id, enabled); null } }, enabled = !blocked), verticalAlignment = Alignment.CenterVertically) {
                    PluginIcon(extension.iconPath, 24.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(extension.folderName, style = MaterialTheme.typography.titleMedium)
                        Text(L.settings.pluginDetails.pluginId(extension.id), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(L.settings.webViewExtensions.nameLabelToolcountMcpToolsValue(extension.name, PluginVersions.label(extension.version), extension.toolCount, (if (extension.skillCount > 0) L.settings.webViewExtensions.skillsCount(extension.skillCount) else "")), style = MaterialTheme.typography.bodySmall)
                        extension.source?.let { Text(L.settings.webViewExtensions.fromRepoValue(it.repo, (if (it.ref.isNotBlank()) "@${it.ref}" else "")), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (extension.needsApproval) Text(L.settings.webViewExtensions.notApprovedNewInThisFolder, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                    }
                    Switch(checked = extension.isEnabled, enabled = !blocked, onCheckedChange = null, modifier = Modifier.mergedIntoRow())
                }
                if (extension.description.isNotBlank()) Text(extension.description, style = MaterialTheme.typography.bodySmall)
                val source = extension.source
                val repo = source?.let { s -> PluginRepositories.repos.firstOrNull { it.slug.equals(s.repo, ignoreCase = true) && it.ref == s.ref } }
                val offered = PluginRepositories.updateFor(extension)
                offered?.let { Text(L.settings.webViewExtensions.updateAvailableLabelLabel2(PluginVersions.label(extension.version), PluginVersions.label(it.version)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                FlowRow(Modifier.fillMaxWidth()) {
                    TextButton(onClick = { details = extension }) { Text(L.common.details) }
                    if (exporting == extension.id) Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                    else IconButton(enabled = !blocked && exporting == null, onClick = {
                        scope.launch {
                            exporting = extension.id; error = null
                            runCatching {
                                val zip = manager.exportZip(extension.id)
                                try { saveToDownloads(context, zip, "application/zip") } finally { zip.parentFile?.deleteRecursively() }
                            }.onFailure { error = L.settings.webViewExtensions.couldNotZipFoldernameMessage(extension.folderName, it.message) }
                            exporting = null
                        }
                    }) { Icon(Icons.Outlined.Download, L.settings.webViewExtensions.downloadAsZip) }
                    IconButton(enabled = !blocked, onClick = { removing = extension; deleteData = false }) { Icon(Icons.Outlined.Delete, L.common.remove, tint = MaterialTheme.colorScheme.error) }

                    // the details dialog (who made it, what this version asks for) comes first, then the update
                    if (repo != null && offered != null) TextButton(enabled = !blocked, onClick = { repoUpdate = Triple(repo, offered, extension) }) { Text(L.common.update) }
                    TextButton(enabled = !blocked, onClick = { pickZip(extension) }) { Text(L.settings.webViewExtensions.updateZip) }
                    TextButton(enabled = !blocked && extension.isEnabled, onClick = { runOperation { manager.reload(extension.id); null } }) { Text(L.common.reload) }
                }
            }
        }
    }
    if (!LocalSettingsPresented.current) return
    details?.let { InstalledPluginDetails(it) { details = null } }
    val previousZip = if (zip == null) null else conflict ?: update
    val previousAsks by produceState<Set<String>?>(null, previousZip) {
        value = previousZip?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { installedAsks(it) } }
    }
    conflict?.takeIf { zip != null }?.let { existing -> AlertDialog(
        onDismissRequest = { zip = null; conflict = null },
        title = { Text(L.settings.webViewExtensions.pluginAlreadyInstalled) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(L.settings.targets.zipConflict(existing.folderName, existing.name))
            VersionChange(existing.version, zipVersion)
            manifest?.let { ZipReview(it, existing, previousAsks) }
        } },
        confirmButton = { TextButton(enabled = previousAsks != null, onClick = {
            val uri = zip!!; zip = null; conflict = null
            install(uri, existing.folderName, existing.id, copy = false, previousVersion = existing.version)
        }) { Text(L.common.update) } },
        dismissButton = { SettingsActions(horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { zip = null; conflict = null }) { Text(L.common.cancel) }
            TextButton(onClick = { conflict = null; asNew = true; folder = freeFolder(folder) }) { Text(L.settings.webViewExtensions.installAsNew) }
        } }
    ) }
    repoUpdate?.let { (repo, offered, extension) ->
        PluginDetailsDialog(repo, offered, extension, askFirst = true, busy = busy, onInstall = { shown ->
            repoUpdate = null
            runOperation {
                val updated = PluginRepositories.install(repo, offered, extension.folderName, extension.id, shown = shown)
                L.settings.targets.updated(updated.folderName, PluginVersions.label(extension.version), PluginVersions.label(updated.version))
            }
        }, onDismiss = { repoUpdate = null })
    }
    removing?.let { extension -> AlertDialog(
        onDismissRequest = { removing = null },
        title = { Text(L.settings.agentSkills.removeName(extension.folderName)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when (extension.location) {
                BrowserExtension.Location.BUNDLED -> L.settings.webViewExtensions.thisIsBuiltIntoTheApp
                BrowserExtension.Location.USER_FOLDER -> L.settings.webViewExtensions.thisDeletesTheFolderDirpathFrom(extension.dirPath)
                BrowserExtension.Location.INSTALLED -> L.settings.webViewExtensions.deletesThePluginFromDirpath(extension.dirPath)
            })
            Text(L.settings.webViewExtensions.ifYouAddedItInMcp, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.toggleRowSemantics(deleteData, { deleteData = it }, role = Role.Checkbox)) {
                Checkbox(checked = deleteData, onCheckedChange = null, modifier = Modifier.mergedIntoRow())
                Text(L.settings.webViewExtensions.alsoDeleteItsStoredDataOtherwise, style = MaterialTheme.typography.bodySmall)
            }
        } },
        confirmButton = { TextButton(onClick = {
            val wipe = deleteData; removing = null
            runOperation { manager.uninstall(extension.id, wipe); L.settings.webViewExtensions.removedFoldername(extension.folderName) }
        }) { Text(L.common.remove, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { removing = null }) { Text(L.common.cancel) } }
    ) }
    if (zip != null && conflict == null) {
        val taken = update == null && folderTaken(folder)
        AlertDialog(
            onDismissRequest = { zip = null }, title = { Text(if (update != null) L.settings.webViewExtensions.updatePlugin else if (asNew) L.settings.webViewExtensions.installAsNewPlugin else L.settings.webViewExtensions.installPlugin) },
            text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = folder, onValueChange = { folder = it }, enabled = update == null, label = { Text(L.settings.webViewExtensions.folderName) }, singleLine = true,
                    isError = taken, supportingText = if (taken) {{ Text(L.settings.webViewExtensions.aPluginAlreadyUsesThisFolder) }} else null)
                update?.let { VersionChange(it.version, zipVersion) }
                manifest?.let { ZipReview(it, update, previousAsks) }
                if (update == null) Text(L.settings.webViewExtensions.versionLabel(PluginVersions.label(zipVersion)), style = MaterialTheme.typography.bodySmall)
                Text(when {
                    update != null -> L.settings.webViewExtensions.thePluginsIdAndStoredData
                    asNew -> L.settings.webViewExtensions.installedAsASeparatePluginNext
                    else -> L.settings.webViewExtensions.theZipMayContainManifestJson
                })
            } },
            confirmButton = { TextButton(enabled = folder.isNotBlank() && !taken && (update == null || previousAsks != null), onClick = {
                val uri = zip!!; val id = update?.id; val name = folder.trim(); val copy = asNew; val previous = update?.version; zip = null
                install(uri, name, id, copy, previous)
            }) { Text(if (update == null) L.common.install else L.common.update) } },
            dismissButton = { TextButton(onClick = { zip = null }) { Text(L.common.cancel) } }
        )
    }
}

@Composable
fun WebViewExtensionMcpPicker(onDismiss: () -> Unit, onSelect: (BrowserExtension) -> Unit) {
    val manager = remember { BrowserExtensionManager.instance }
    if (!LocalSettingsReady.current) return
    val setup = LocalToolSetup.current
    LaunchedEffect(Unit) { manager.loadExtensions() }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(L.settings.webViewExtensions.customAntigemPluginMcp) },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val available = manager.extensions.filter { it.isEnabled && (it.toolCount > 0 || it.skillCount > 0) }
            if (available.isEmpty()) Text(L.settings.webViewExtensions.enableOrInstallAPluginIn)
            if (setup != null) TextButton({ setup(SettingsSection.WEBVIEW_EXTENSIONS) }) {
                Text(L.settings.extensions.appPlugins)
            }
            available.forEach { extension ->
                OutlinedButton(onClick = { onSelect(extension) }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PluginIcon(extension.iconPath, 28.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                        Text(extension.folderName)
                        Text(L.settings.webViewExtensions.nameTools(extension.toolCount, extension.name) + (if (extension.skillCount > 0) L.settings.webViewExtensions.skillsCount(extension.skillCount) else ""), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } }, confirmButton = { TextButton(onClick = onDismiss) { Text(L.common.close) } })
}
