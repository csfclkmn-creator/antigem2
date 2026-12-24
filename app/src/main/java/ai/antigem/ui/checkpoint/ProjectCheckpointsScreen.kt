package ai.antigem.ui.checkpoint

import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.LocalSettingsPresented
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AllInclusive
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.checkpoint.CheckpointProjectInfo
import ai.antigem.data.checkpoint.CheckpointProjectState
import ai.antigem.data.checkpoint.CheckpointSettings
import ai.antigem.data.checkpoint.CheckpointSummary
import ai.antigem.data.checkpoint.ProjectCheckpoints
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.ui.components.accent
import ai.antigem.ui.components.bouncyVerticalScroll
import ai.antigem.ui.components.label
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState

/**
 * Settings → Project checkpoints: on / off / per project, how long checkpoints are kept, and every project's
 * checkpoints (space used, history with restore, clean up, delete).
 */
@Composable
fun ProjectCheckpointsScreen() {
    val scope = rememberCoroutineScope()
    val settings by ProjectCheckpoints.settings.collectAsState()
    val changes by ProjectCheckpoints.changes.collectAsState()
    var projects by remember { mutableStateOf<List<CheckpointProjectInfo>?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var historyFor by remember { mutableStateOf<CheckpointProjectInfo?>(null) }
    var cleanFor by remember { mutableStateOf<CheckpointProjectInfo?>(null) }
    var deleteAllFor by remember { mutableStateOf<CheckpointProjectInfo?>(null) }
    var refresh by remember { mutableIntStateOf(0) }

    if (LocalSettingsReady.current) LaunchedEffect(changes, refresh) {
        ProjectCheckpoints.projects().fold({ projects = it; loadError = null }, { loadError = it.message ?: L.checkpoint.projectCheckpoints.theBridgeDidNotAnswer })
    }

    val t = L.checkpoint.projectCheckpoints
    val s = settings
    val mode = s?.mode ?: CheckpointSettings.MODE_OFF
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsForm {
        part("mode", "choice", "checkpoint.projectCheckpoints.checkpoints", "common.tryAgain") {
            SettingsPreview() {
                Text(L.settings.systemPages.checkpointExample)
                Text(t.beforeEveryMessageYouSendClaude, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(SettingsGap))
            SettingsCardRow {
                SearchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.checkpoint.projectCheckpoints.checkpoints,
                    hint = L.checkpoint.projectCheckpoints.checkpointsWorkInGitProjectsOnly, keywords = "restore undo git snapshot") {
                    if (s == null || loadError != null) {
                        Text(if (loadError == null) L.common.loading else t.checkpoints, Modifier.padding(16.dp))
                    } else SettingsChoice(t.checkpoints, mode, listOf(
                        CheckpointSettings.MODE_OFF to L.common.off,
                        CheckpointSettings.MODE_SELECTED to t.projectsIChoose,
                        CheckpointSettings.MODE_ALL to t.allGitProjects
                    )) { value ->
                        if (mode != value) scope.launch { ProjectCheckpoints.updateSettings(mode = value).onFailure(::toastError) }
                    }
                }
                Text(t.checkpointsWorkInGitProjectsOnly, Modifier.padding(16.dp), color = muted)
                loadError?.let {
                    Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { refresh++ }, modifier = Modifier.padding(horizontal = 16.dp)
                        .searchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.common.tryAgain)) { Text(L.common.tryAgain) }
                }
            }
        }
        part("limits", "retention", "settings.systemPages.retention", "checkpoint.projectCheckpoints.deleteCheckpointsOlderThan",
            "checkpoint.projectCheckpoints.atMostPerChat", "checkpoint.projectCheckpoints.spacePerProject",
            "checkpoint.projectCheckpoints.skipFilesLargerThan") {
            if (s != null && loadError == null) {
                SearchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.settings.systemPages.retention) {
                    SettingsGroupLabel(L.settings.systemPages.retention)
                }
                SettingsCardRow {
                    SearchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.checkpoint.projectCheckpoints.deleteCheckpointsOlderThan, hint = L.checkpoint.projectCheckpoints.oldCheckpointsAreRemovedAutomaticallyThe, keywords = "retention days age cleanup") {
                        SettingsChoice(L.checkpoint.projectCheckpoints.deleteCheckpointsOlderThan, s.retentionDays, listOf(7 to L.settings.systemPages.days(7), 30 to L.settings.systemPages.days(30), 90 to L.settings.systemPages.days(90), 0 to L.common.never)) {
                            scope.launch { ProjectCheckpoints.updateSettings(retentionDays = it).onFailure(::toastError) }
                        }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.checkpoint.projectCheckpoints.atMostPerChat, keywords = "limit count maximum") {
                        SettingsChoice(L.checkpoint.projectCheckpoints.atMostPerChat, s.maxPerChat, listOf(50 to "50", 100 to "100", 200 to "200", 0 to L.checkpoint.projectCheckpoints.noLimit)) {
                            scope.launch { ProjectCheckpoints.updateSettings(maxPerChat = it).onFailure(::toastError) }
                        }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.checkpoint.projectCheckpoints.spacePerProject, keywords = "storage size limit disk") {
                        SettingsChoice(L.checkpoint.projectCheckpoints.spacePerProject, s.maxProjectMb, listOf(200 to "200 MB", 500 to "500 MB", 1024 to "1 GB", 2048 to "2 GB", 0 to L.checkpoint.projectCheckpoints.noLimit)) {
                            scope.launch { ProjectCheckpoints.updateSettings(maxProjectMb = it).onFailure(::toastError) }
                        }
                    }
                    SettingsRule()
                    SearchableSetting(SettingsSection.PROJECT_CHECKPOINTS, L.checkpoint.projectCheckpoints.skipFilesLargerThan, keywords = "file size limit big") {
                        SettingsChoice(L.checkpoint.projectCheckpoints.skipFilesLargerThan, s.maxFileMb, listOf(5 to "5 MB", 20 to "20 MB", 50 to "50 MB", 100 to "100 MB")) {
                            scope.launch { ProjectCheckpoints.updateSettings(maxFileMb = it).onFailure(::toastError) }
                        }
                    }
                    Text(t.oldCheckpointsAreRemovedAutomaticallyThe, Modifier.padding(16.dp), color = muted)
                }
            } else ConnectionCard { Text(if (loadError == null) L.common.loading else t.theBridgeDidNotAnswer) }
        }
        part("projects", "heading") {
            SettingsGroupLabel(L.common.projects)
            if (projects.isNullOrEmpty() && loadError == null) ConnectionCard {
                Text(when {
                    projects == null -> L.common.loading
                    mode == CheckpointSettings.MODE_OFF -> t.turnCheckpointsOnAboveThenStart
                    else -> t.noProjectHasCheckpointsYetThey
                })
            }
        }
        if (loadError == null) projects.orEmpty().forEach { p ->
            part("project:" + p.path, "project") {
                ProjectCard(p, mode,
                    onToggle = { on -> scope.launch { ProjectCheckpoints.setDecision(p.path, if (on) "on" else "off").onFailure(::toastError) } },
                    onHistory = { historyFor = p }, onClean = { cleanFor = p }, onDeleteAll = { deleteAllFor = p })
            }
        }
        part("scope", "note") {
            ConnectionCard {
                Text(t.goodToKnow, style = MaterialTheme.typography.titleMedium)
                listOf(t.onlyFilesInsideTheProjectGo, t.filesYourGitignoreIgnoresAndNode, t.aRestoreFirstSavesTheFiles,
                    t.goingBackInAChatEdit, t.theCopiesLiveWithTheBridge).forEach { Text(it, color = muted) }
            }
        }
    }
    if (!LocalSettingsPresented.current) return
    historyFor?.let { selected ->
        val project = projects?.find { it.path == selected.path } ?: selected
        Dialog(onDismissRequest = { historyFor = null }) {
            Surface(shape = RoundedCornerShape(16.dp)) {
                CheckpointHistory(project, onBack = { historyFor = null }, onClean = { cleanFor = project },
                    onDeleteAll = { deleteAllFor = project })
            }
        }
    }
    cleanFor?.let { p ->
        CleanOldDialog(p, onDismiss = { cleanFor = null }) { days ->
            cleanFor = null
            scope.launch {
                ProjectCheckpoints.delete(p.path, olderThanDays = days).fold(
                    { r -> AppToastHelper.showToast(L.checkpoint.projectCheckpoints.deletedCheckpointsFreed(r.deleted, formatBytes((r.sizeBefore - r.sizeAfter).coerceAtLeast(0))), ChatToastType.SUCCESS) },
                    ::toastError
                )
            }
        }
    }
    deleteAllFor?.let { p ->
        var forget by remember(p.path) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { deleteAllFor = null },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(L.checkpoint.projectCheckpoints.deleteAllCheckpoints, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
            text = {
                Column {
                    Text(L.checkpoint.projectCheckpoints.everyCheckpointOfNameIsDeleted(p.name, formatBytes(p.sizeBytes)), fontSize = 14.sp, lineHeight = 20.sp)
                    Row(Modifier.padding(top = 10.dp).clickable { forget = !forget }.semantics { role = Role.Checkbox; toggleableState = ToggleableState(forget) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = forget, onCheckedChange = { forget = it }, modifier = Modifier.mergedIntoRow())
                        Text(L.checkpoint.projectCheckpoints.alsoForgetMyAnswerForThis, fontSize = 13.5.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteAllFor = null
                    if (historyFor?.path == p.path) historyFor = null
                    scope.launch {
                        ProjectCheckpoints.delete(p.path, all = true, forget = forget).fold(
                            { AppToastHelper.showToast(L.checkpoint.projectCheckpoints.allCheckpointsOfNameDeleted(p.name), ChatToastType.SUCCESS) }, ::toastError
                        )
                    }
                }) { Text(L.checkpoint.projectCheckpoints.deleteAll, color = AppColors.danger, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { deleteAllFor = null }) { Text(L.common.cancel) } }
        )
    }
}

private fun toastError(e: Throwable) {
    AppToastHelper.showToast(e.message ?: L.checkpoint.projectCheckpoints.somethingWentWrong, ChatToastType.ERROR)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectCard(
    p: CheckpointProjectInfo, mode: String,
    onToggle: (Boolean) -> Unit, onHistory: () -> Unit, onClean: () -> Unit, onDeleteAll: () -> Unit
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val (status, color) = when {
        p.tracked -> L.checkpoint.projectCheckpoints.savingCheckpoints to AppColors.success
        !p.exists -> L.checkpoint.projectCheckpoints.folderNotFound to AppColors.danger
        mode == CheckpointSettings.MODE_OFF -> L.checkpoint.projectCheckpoints.checkpointsAreOff to muted
        !p.isGit -> L.checkpoint.projectCheckpoints.notAGitRepository to AppColors.warning
        else -> L.checkpoint.projectCheckpoints.offForThisProject to muted
    }
    val switchOn = when (mode) {
        CheckpointSettings.MODE_ALL -> p.decision != "off"
        else -> p.decision == "on"
    }
    SettingsCardRow {
        Column {
            SettingsSwitch(p.name, switchOn, onToggle, enabled = mode != CheckpointSettings.MODE_OFF && p.exists && p.isGit,
                hint = p.path)
            Spacer(Modifier.height(8.dp))
            FlowRow(Modifier.padding(horizontal = 16.dp)) {
                Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(color))
                Spacer(Modifier.width(6.dp))
                Text(status, fontSize = 12.sp, color = color, fontWeight = FontWeight.Medium)
                if (p.hasData) {
                    Text(
                        "  ·  ${L.settings.systemPages.snapshotCount(p.count)} · ${formatBytes(p.sizeBytes)}" +
                            if (p.lastTime > 0) " · ${formatCheckpointTime(p.lastTime)}" else "",
                        fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!p.isGit && p.exists && mode != CheckpointSettings.MODE_OFF) {
                Spacer(Modifier.height(4.dp))
                Text(L.checkpoint.projectCheckpoints.runGitInitInThisFolder, Modifier.padding(horizontal = 16.dp), fontSize = 11.5.sp, color = muted)
            }
            if (p.hasData) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onHistory) {
                        Icon(Icons.Outlined.History, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(L.checkpoint.projectCheckpoints.history)
                    }
                    TextButton(onClick = onClean) {
                        Icon(Icons.Outlined.CleaningServices, null, Modifier.size(16.dp)); Spacer(Modifier.width(5.dp)); Text(L.checkpoint.projectCheckpoints.cleanOld)
                    }
                    TextButton(onClick = onDeleteAll) {
                        Icon(Icons.Outlined.DeleteOutline, null, Modifier.size(16.dp), tint = AppColors.danger); Spacer(Modifier.width(5.dp))
                        Text(L.checkpoint.projectCheckpoints.deleteAll, color = AppColors.danger)
                    }
                }
            } else Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun CleanOldDialog(p: CheckpointProjectInfo, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    var days by remember { mutableIntStateOf(7) }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(L.checkpoint.projectCheckpoints.cleanOldCheckpoints, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column {
                Text(L.checkpoint.projectCheckpoints.deleteTheCheckpointsOfNameOlder(p.name), fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                listOf(1, 3, 7, 30).map { it to if (it == 1) L.settings.systemPages.oneDay else L.settings.systemPages.days(it) }.forEach { (d, label) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { days = d }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = days == d, onClick = { days = d })
                        Text(label, fontSize = 14.sp)
                    }
                }
                Text(L.checkpoint.projectCheckpoints.newerCheckpointsStayAndKeepWorking, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { onPick(days) }) { Text(L.common.delete, color = AppColors.danger, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.cancel) } }
    )
}

/** One project's checkpoints, newest first: tap one to see what it would change and restore it (files only). */
@Composable
private fun CheckpointHistory(project: CheckpointProjectInfo, onBack: () -> Unit, onClean: () -> Unit, onDeleteAll: () -> Unit) {
    val scope = rememberCoroutineScope()
    val changes by ProjectCheckpoints.changes.collectAsState()
    var items by remember { mutableStateOf<List<CheckpointSummary>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<CheckpointSummary?>(null) }
    LaunchedEffect(project.path, changes) {
        ProjectCheckpoints.history(project.path).fold({ items = it; error = null }, { error = it.message })
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, L.common.back) }
            Column(Modifier.weight(1f)) {
                Text(project.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${L.settings.systemPages.snapshotCount(items?.size ?: project.count)} · ${formatBytes(project.sizeBytes)}", fontSize = 12.sp, color = muted)
            }
            IconButton(onClick = onClean) { Icon(Icons.Outlined.CleaningServices, L.checkpoint.projectCheckpoints.cleanOld) }
            IconButton(onClick = onDeleteAll) { Icon(Icons.Outlined.DeleteOutline, L.checkpoint.projectCheckpoints.deleteAll, tint = AppColors.danger) }
        }
        error?.let { Box(Modifier.padding(16.dp)) { Notice(Icons.Outlined.WarningAmber, AppColors.danger, it) } }
        val list = items
        if (list == null && error == null) {
            Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
        } else if (list != null && list.isEmpty()) {
            Text(L.checkpoint.projectCheckpoints.noCheckpointsLeft, fontSize = 13.sp, color = muted, modifier = Modifier.padding(20.dp))
        } else if (list != null) {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(list, key = { it.id }) { cp -> HistoryRow(cp) { open = cp } }
            }
        }
    }
    open?.let { cp ->
        CheckpointRestoreSheet(
            projectPath = project.path,
            checkpoint = cp,
            onDismiss = { open = null },
            onDelete = {
                open = null
                scope.launch { ProjectCheckpoints.delete(project.path, ids = listOf(cp.id)).onFailure(::toastError) }
            }
        )
    }
}

@Composable
private fun HistoryRow(cp: CheckpointSummary, onClick: () -> Unit) {
    val agent = agentOf(cp.agent)
    val color = if (cp.isPreRestore) AppColors.info else agent?.accent() ?: MaterialTheme.colorScheme.primary
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = settingsCardColor(), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (cp.isPreRestore) Icons.AutoMirrored.Outlined.Undo else Icons.Outlined.History, null, tint = color, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    cp.title?.takeIf { it.isNotBlank() } ?: if (cp.isPreRestore) L.checkpoint.projectCheckpoints.beforeARestore else L.checkpoint.projectCheckpoints.message,
                    fontSize = 13.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                val flags = listOfNotNull(
                    if (cp.isPreRestore) L.checkpoint.projectCheckpoints.undoPoint else agent?.label(),
                    formatCheckpointTime(cp.time),
                    if (cp.midTurn) L.checkpoint.projectCheckpoints.sentWhileWorking else null,
                    if (cp.late) L.settings.systemPages.late else null,
                    if (cp.repos > 1) L.settings.systemPages.repos(cp.repos) else null
                )
                Text(flags.joinToString(" · "), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Asked once per project when checkpoints are on for chosen projects: keep checkpoints for [state]'s project?
 * Dismissing without an answer asks again later.
 */
@Composable
fun TrackProjectDialog(state: CheckpointProjectState, onAnswer: (String?) -> Unit) {
    val name = state.path.trimEnd('/').substringAfterLast('/').ifBlank { state.path }
    AlertDialog(
        onDismissRequest = { onAnswer(null) },
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(L.checkpoint.projectCheckpoints.keepCheckpointsForName(name), fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    L.checkpoint.projectCheckpoints.beforeEachMessageAntigemSavesA,
                    fontSize = 14.sp, lineHeight = 20.sp
                )
                if (!state.isGit) {
                    Notice(Icons.Outlined.WarningAmber, AppColors.warning,
                        L.checkpoint.projectCheckpoints.thisFolderIsNotAGit)
                }
                Text(L.checkpoint.projectCheckpoints.youCanChangeThisAnyTime, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { onAnswer("on") }) { Text(L.checkpoint.projectCheckpoints.keepCheckpoints, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
        },
        dismissButton = { TextButton(onClick = { onAnswer("off") }) { Text(L.checkpoint.projectCheckpoints.notForThisProject) } }
    )
}
