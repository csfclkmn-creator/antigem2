package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.antigem.BuildConfig
import ai.antigem.data.daemon.IdeDaemonManager
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.StoragePaths
import ai.antigem.ui.components.rememberFilePickerLauncher
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject

private data class ProjectArchive(val mode: String, val projects: List<ProjectBackupManifestItem>)
private data class Destination(val source: String, val target: String, val exists: Boolean)

private fun inspectProjects(file: File): ProjectArchive = ZipFile(file).use { zip ->
    val invalid = L.settings.systemPages.archiveInvalid
    val entry = zip.getEntry("antigem_project_manifest.json")
    if (entry == null) {
        // The bundled restorer extracts a plain ZIP as one unit.
        require(zip.size() > 0) { invalid }
        return@use ProjectArchive("raw", emptyList())
    }
    require(entry.size > 0) { invalid }
    val json = JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
    val items = json.getJSONArray("projects")
    require(items.length() > 0) { invalid }
    val folders = zip.entries().asSequence().map { it.name.trimEnd('/') }.toSet()
    val projects = List(items.length()) { index ->
        val item = items.getJSONObject(index)
        val name = item.optString("name").trim().trimEnd('/').substringAfterLast('/').trimStart('.')
        val folder = item.getString("backup_subpath").trimEnd('/')
        require(name.isNotBlank() && folder.isNotBlank() && !folder.startsWith('/') &&
            ".." !in folder.split('/') && (folder in folders || folders.any { it.startsWith("$folder/") })) { invalid }
        ProjectBackupManifestItem(name, item.optString("original_path"), folder)
    }
    ProjectArchive(json.optString("backup_mode", "git"), projects)
}

private fun destinations(archive: ProjectArchive, home: File, parent: String, zip: String): List<Destination> {
    if (archive.projects.isEmpty()) {
        if (parent.isNotEmpty()) {
            val dir = File(parent).canonicalFile
            // Raw extraction moves the entire target aside. It must not contain the archive or app home.
            require(dir.parentFile != null && dir.parentFile?.parentFile != null &&
                !home.canonicalPath.startsWith(dir.path + "/") && dir != home.canonicalFile &&
                !File(zip).canonicalPath.startsWith(dir.path + "/") && (!dir.exists() || dir.isDirectory)) {
                L.settings.systemPages.unsafeTarget
            }
        }
        return listOf(Destination(zip, parent.ifEmpty { "$home/restored_project_<time>" },
            parent.isNotEmpty() && File(parent).exists()))
    }
    val root = home.canonicalPath
    return archive.projects.map { project ->
        val original = project.originalPath
        val candidate = when {
            parent.isNotEmpty() -> File(parent, project.name)
            original.isEmpty() -> File(home, project.name)
            else -> File(original)
        }
        val path = (if (candidate.isAbsolute) candidate else File(home, candidate.path)).canonicalPath
        val inHome = path.startsWith("$root/") && path.removePrefix("$root/").split('/').none { it.startsWith('.') }
        val target = if (parent.isNotEmpty() || inHome || path.startsWith("/storage/") || path.startsWith("/sdcard/")) path
            else "$root/restored_projects_<time>/${project.name}"
        Destination(original.ifBlank { project.backupSubpath }, target, File(target).exists())
    }
}

private data class ProjectBackupManifestItem(
    val name: String,
    val originalPath: String,
    val backupSubpath: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ProjectsBackupRestoreDialog(
    onDismiss: () -> Unit,
    onRequestStoragePermission: (() -> Unit) -> Unit,
    onExecuteScript: (ScriptExecutionInfo) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Backup, 1 = Restore
    // Projects list from IdeDaemonManager
    val allProjects by IdeDaemonManager.projects.collectAsState()
    val homeDir = remember { LocalEnvironmentManager.getHomeDir(context).absolutePath.trimEnd('/') }

    fun normalizeProjectPath(p: String, home: String): String {
        var clean = p.trim().removePrefix("file://").trim()
        if (clean.startsWith("~/")) {
            clean = home + clean.removePrefix("~")
        } else if (clean == "~") {
            clean = home
        }
        if (clean.startsWith("/data/user/0/")) {
            clean = "/data/data/" + clean.removePrefix("/data/user/0/")
        }
        clean = clean.replace(Regex("/+"), "/")
        return clean.trimEnd('/')
    }

    // Filter out root $HOME, root filesystem paths, and duplicates
    val validProjects = remember(allProjects, homeDir) {
        val normHome = normalizeProjectPath(homeDir, homeDir)
        allProjects.filter { proj ->
            val p = normalizeProjectPath(proj.path, normHome)
            p.isNotBlank() && p != normHome && p != "/" && p != "/data/data/${BuildConfig.APPLICATION_ID}/files" && p != "/data/data/${BuildConfig.APPLICATION_ID}"
        }.distinctBy { normalizeProjectPath(it.path, normHome) }
    }

    LaunchedEffect(Unit) {
        IdeDaemonManager.loadProjects()
    }

    // --- Backup Tab State ---
    val selectedProjectPaths = remember { mutableStateListOf<String>() }
    var hasAutoSelected by remember { mutableStateOf(false) }
    var backupMode by remember { mutableStateOf("git") } // "git" or "full"
    var searchQuery by remember { mutableStateOf("") }

    // Auto-select valid projects by default only once on initial load
    LaunchedEffect(validProjects) {
        if (!hasAutoSelected && validProjects.isNotEmpty()) {
            selectedProjectPaths.clear()
            selectedProjectPaths.addAll(validProjects.map { it.path })
            hasAutoSelected = true
        }
    }

    val filteredProjects = remember(validProjects, searchQuery) {
        if (searchQuery.isBlank()) validProjects
        else validProjects.filter { it.name.contains(searchQuery, ignoreCase = true) || it.path.contains(searchQuery, ignoreCase = true) }
    }

    val selectedCount = remember(selectedProjectPaths.toList(), validProjects) {
        validProjects.count { selectedProjectPaths.contains(it.path) }
    }

    val effectiveBackupPaths = remember(selectedProjectPaths.toList(), validProjects, homeDir) {
        val normHome = normalizeProjectPath(homeDir, homeDir)
        val normMap = validProjects.associateWith { normalizeProjectPath(it.path, normHome) }
        val selected = validProjects.filter { selectedProjectPaths.contains(it.path) }
        selected.filter { item ->
            val itemNorm = normMap[item] ?: ""
            selected.none { other ->
                val otherNorm = normMap[other] ?: ""
                other.path != item.path && otherNorm.isNotBlank() && itemNorm.startsWith("$otherNorm/")
            }
        }.map { it.path }
    }

    // --- Restore Tab State ---
    var restoreZipPath by remember { mutableStateOf("") }
    var conflictStrategy by remember { mutableStateOf("bak") } // "bak" or "overwrite"
    var customRestoreDir by remember { mutableStateOf("") }
    var useCustomRestoreDir by remember { mutableStateOf(false) }
    val t = L.settings.dialog
    val labels = L.settings.systemPages
    val home = remember { File(homeDir) }
    var error by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var copying by remember { mutableStateOf(false) }
    var temp by remember { mutableStateOf<File?>(null) }
    var preparing by remember { mutableStateOf(false) }
    val path = restoreZipPath.trim()
    val parent = if (useCustomRestoreDir) customRestoreDir.trim() else ""
    val invalid = useCustomRestoreDir && (!parent.startsWith("/") || parent.trim('/') == "" ||
        ".." in parent.split('/') || parent.any { it == '"' || it == '\\' || it.isISOControl() })
    val inspection = remember(path) { mutableStateOf<ProjectArchive?>(null) }
    val plan = remember(path, parent, useCustomRestoreDir) { mutableStateOf<List<Destination>>(emptyList()) }
    DisposableEffect(Unit) { onDispose { temp?.delete() } }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            copying = true
            error = null
            val dest = runCatching { File.createTempFile("project_restore_", ".zip", context.cacheDir) }.getOrNull()
            try {
                if (dest == null) error = L.settings.chatBackups.couldNotReadThatFile
                else {
                    withContext(Dispatchers.IO) {
                        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                            dest.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                    temp?.delete()
                    temp = dest
                    restoreZipPath = dest.absolutePath
                }
            } catch (failure: Exception) {
                dest?.delete()
                error = L.settings.chatBackups.couldNotReadThatFile
            } finally { copying = false }
        }
    }
    LaunchedEffect(path) {
        error = null
        conflictStrategy = "bak"
        if (path.isNotBlank()) {
            kotlinx.coroutines.delay(250)
            val file = File(path)
            runCatching {
                withContext(Dispatchers.IO) {
                    require(file.isFile) { t.archiveFileNotFoundAtPath(path) }
                    inspectProjects(file)
                }
            }.onSuccess { inspection.value = it }.onFailure {
                if (it !is kotlinx.coroutines.CancellationException) error = t.errorReadingArchiveMessage(it.message)
            }
        }
    }
    val inspected = inspection.value
    LaunchedEffect(inspected, parent, useCustomRestoreDir, path) {
        if (inspected != null && !invalid) {
            error = null
            runCatching { withContext(Dispatchers.IO) { destinations(inspected, home, parent, path) } }
                .onSuccess { plan.value = it }
                .onFailure { if (it !is kotlinx.coroutines.CancellationException) error = it.message ?: labels.archiveInvalid }
        }
    }
    val targets = plan.value
    val duplicates = targets.distinctBy { it.target }.size != targets.size
    fun close() { if (!preparing) onDismiss() }
    Dialog(onDismissRequest = ::close) {
        Surface(shape = MaterialTheme.shapes.large) {
            LazyColumn(Modifier.fillMaxWidth().imePadding(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Text(t.projectsBackupRestore, style = MaterialTheme.typography.titleLarge)
                    if (!preparing) TargetGrid(selectedTab, listOf(0 to t.backupProjects, 1 to t.restoreProjects)) { selectedTab = it }
                }
                if (selectedTab == 0) {
                    item {
                        TargetGrid(backupMode, listOf("git" to t.gitAwareClean, "full" to t.fullRawArchive)) { backupMode = it }
                        Text(if (backupMode == "git") labels.gitMode else labels.fullMode)
                        Text(t.selectProjectsSelectedcount(selectedCount, validProjects.size))
                        SettingsField(labels.nameFilter, searchQuery, Modifier.fillMaxWidth()) { searchQuery = it }
                        FlowRow {
                            TextButton(onClick = {
                                selectedProjectPaths.clear()
                                selectedProjectPaths.addAll(validProjects.map { it.path })
                            }) { Text(t.selectAll) }
                            TextButton(onClick = { selectedProjectPaths.clear() }) { Text(t.deselectAll) }
                        }
                        if (validProjects.isEmpty()) Text(t.noOpenProjectsOrWorkspacesDetected)
                        else if (filteredProjects.isEmpty()) Text(L.files.fileExplorer.noMatches)
                    }
                    items(filteredProjects, key = { it.path }) { project ->
                        val normalized = normalizeProjectPath(project.path, homeDir)
                        val ancestor = effectiveBackupPaths.firstOrNull { normalized.startsWith(normalizeProjectPath(it, homeDir) + "/") }
                        val checked = project.path in selectedProjectPaths || ancestor != null
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(checked,
                            enabled = ancestor == null, role = Role.Checkbox) { on ->
                            if (on) selectedProjectPaths.add(project.path) else selectedProjectPaths.remove(project.path)
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, null, enabled = ancestor == null)
                            Column(Modifier.weight(1f)) {
                                Text(project.name)
                                Text(project.path, style = MaterialTheme.typography.bodySmall)
                                if (ancestor != null) Text(t.includedWithName(ancestor))
                            }
                        }
                    }
                    item {
                        Text(labels.projectOutput)
                        Text(StoragePaths.defaultBackupDir, fontFamily = FontFamily.Monospace)
                        if (preparing) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Button(enabled = effectiveBackupPaths.isNotEmpty() && !preparing, onClick = {
                            onRequestStoragePermission {
                                preparing = true
                                backupError = null
                                scope.launch {
                                    try {
                                        val file = withContext(Dispatchers.IO) {
                                            File.createTempFile("backup_targets_", ".txt", context.cacheDir).apply {
                                                writeText(effectiveBackupPaths.joinToString("\n"))
                                            }
                                        }
                                        onExecuteScript(ScriptExecutionInfo(t.projectsBackupPackager, "backup_projects",
                                            listOf("", backupMode, "--paths-file", file.absolutePath), listOf(file.absolutePath)))
                                        onDismiss()
                                    } catch (failure: Exception) {
                                        backupError = failure.message ?: labels.backupFailed
                                    } finally { preparing = false }
                                }
                            }
                        }) {
                            Text(if (effectiveBackupPaths.size == selectedCount) t.backupSelectedcountSelectedProjects(selectedCount)
                                else t.backupSelectedcountSelectedProjects2(selectedCount, effectiveBackupPaths.size))
                        }
                    }
                } else {
                    item {
                        OutlinedTextField(restoreZipPath, { restoreZipPath = it }, Modifier.fillMaxWidth(), enabled = !copying,
                            label = { Text(t.projectsArchiveFilePath) }, singleLine = true,
                            trailingIcon = { IconButton(onClick = { picker.launch("*/*") }, enabled = !copying) {
                                Icon(Icons.Outlined.FolderOpen, t.chooseFile)
                            } })
                        if (copying || (path.isNotEmpty() && inspected == null && error == null)) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(if (copying) L.settings.chatBackups.copyingTheFile else t.inspectingArchiveContentsManifest)
                        }
                        if (inspected != null) {
                            Text(if (inspected.projects.isEmpty()) labels.rawArchive else t.modeMode(inspected.mode))
                            SettingsSwitch(if (inspected.projects.isEmpty()) labels.rawTarget else t.restoreToCustomParentDirectory, useCustomRestoreDir, { useCustomRestoreDir = it })
                            if (useCustomRestoreDir) SettingsField(if (inspected.projects.isEmpty()) labels.rawTarget else t.customRestoreDirectory, customRestoreDir, Modifier.fillMaxWidth(),
                                error = if (invalid) labels.customInvalid else null) { customRestoreDir = it }
                            Text(labels.restoreReview, style = MaterialTheme.typography.titleMedium)
                            if (targets.any { it.target.contains("restored_projects_<time>") }) Text(labels.projectFallback)
                        }
                    }
                    items(targets) { target ->
                        Text(target.source)
                        Text(t.targetOriginalpath(target.target), fontFamily = FontFamily.Monospace)
                        if (target.exists) Text(labels.existing, color = MaterialTheme.colorScheme.error)
                    }
                    if (targets.isNotEmpty()) item {
                        if (duplicates) Text(labels.duplicateTargets, color = MaterialTheme.colorScheme.error)
                        Text(t.ifTargetProjectFolderAlreadyExists)
                        TargetGrid(conflictStrategy, listOf("bak" to t.moveExistingToBakTimestampSafe,
                            "overwrite" to t.overwriteFilesInPlace)) { conflictStrategy = it }
                        Text(if (conflictStrategy == "bak") t.preservesExistingCodeInABackup else labels.projectWarning,
                            color = if (conflictStrategy == "bak") MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                        Button(enabled = !invalid && !duplicates && !copying && !preparing && error == null, onClick = {
                            val payload = temp?.takeIf { it.absolutePath == path }
                            if (payload != null) temp = null
                            onExecuteScript(ScriptExecutionInfo(t.projectsArchiveRestorer, "restore_projects",
                                listOf(path, conflictStrategy, parent), listOfNotNull(payload?.absolutePath)))
                            onDismiss()
                        }) { Text(t.startRestore) }
                    }
                }
                item {
                    (if (selectedTab == 0) backupError else error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = ::close, enabled = !preparing) { Text(L.common.cancel) }
                }
            }
        }
    }
}
