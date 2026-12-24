package ai.antigem.ui.settings.chroot

import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalTerminalManager
import ai.antigem.data.local.chroot.ChrootExitBehavior
import ai.antigem.data.local.chroot.ChrootInstall
import ai.antigem.data.local.chroot.ChrootInstaller
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.local.chroot.ChrootScripts
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.rememberFilePickerLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExitToApp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.connections.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.LocalSettingsPresented
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.SideEffect
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

// ===================================================================== Where agents run: the phone's two runtimes

/** Where agents run → This phone · Ubuntu chroot: the installs (which one is used), Manage, Install or find. */
@Composable
fun ChrootRuntimeCard(
    selected: String?,
    select: (String) -> Unit,
    onManage: (String) -> Unit,
    onInstalled: (ChrootInstall) -> Unit
) {
    val installs by ChrootManager.installs.collectAsState()
    val activePath by ChrootManager.activePath.collectAsState()
    val found by ChrootManager.found.collectAsState()
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var restore by rememberSaveable { mutableStateOf(false) }
    if (showSetup && LocalSettingsPresented.current) {
        ChrootSetupDialog(onDismiss = { showSetup = false }, restore = restore, activate = false) { inst ->
            showSetup = false
            onInstalled(inst)
        }
    }
    SearchableSetting(SettingsSection.SERVERS, L.common.ubuntuChroot, keywords = "root linux apt runtime") {
        ChrootSection(L.common.ubuntuChroot, when {
                // the normal build has no Linux bridge: the setup page offers the chroot build
                !ai.antigem.BuildConfig.HAS_CHROOT -> L.settings.chrootSettingsScreens.needsARootedPhoneAndThe
                installs.isEmpty() -> L.settings.chrootSettingsScreens.notInstalledYetNeedsARooted
                else -> L.settings.chrootSettingsScreens.aRealUbuntuAptGlibcSudo
            },
            Icons.Outlined.Storage, AppColors.success) {
            installs.forEach { inst ->
                val status = found?.firstOrNull { it.path == inst.path }
                val label = when {
                    status == null -> L.settings.connections.notChecked
                    status.running -> L.common.running
                    status.mounted -> L.settings.chrootSettingsScreens.mountedNothingRunning
                    else -> L.common.stopped
                }
                ChrootRadioRow(inst.name, listOf(inst.path, inst.os, inst.user, label).joinToString(" · "),
                    selected == inst.path, tag = if (inst.path == activePath && !AuthPreferences.currentRemoteMode && ChrootManager.isActiveNow())
                        L.settings.chrootSettingsScreens.inUse else null) { select(inst.path) }
                TextButton(onClick = { onManage(inst.path) }) { Text(L.cloud.agyCloudUi.manage) }
            }
            TextButton(onClick = { restore = true; showSetup = true },
                modifier = Modifier.searchableSetting(SettingsSection.SERVERS, L.settings.chrootSettingsScreens.restoreABackup)) {
                Text(L.settings.chrootSettingsScreens.restoreABackup)
            }
            if (installs.size > 1) ChrootNote(L.settings.connections.ubuntuPick)
            Spacer(Modifier.height(6.dp))
            Button(onClick = { restore = false; showSetup = true }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)) {
                Text(L.settings.connections.installChoice, Modifier.searchableSetting(SettingsSection.SERVERS, L.settings.connections.installChoice))
            }
        }
    }
}

/** Where agents run → This phone · Termux: installed or not, install, and the full app wipe. */
@Composable
fun TermuxRuntimeCard(onInstall: () -> Unit) {
    val context = LocalContext.current
    val state by LocalEnvironmentManager.installerState.collectAsState()
    val installed = remember(state) { LocalEnvironmentManager.isTermuxInstalled(context) }
    var alternate by rememberSaveable { mutableStateOf(false) }
    if (alternate && LocalSettingsPresented.current) ChrootSetupDialog(onDismiss = { alternate = false }, activate = false) { alternate = false }
    ChrootSection(L.settings.connections.appEnvironment, if (installed) L.settings.chrootSettingsScreens.antigemsBuiltInLinuxEnvironmentIn
        else L.settings.chrootSettingsScreens.notInstalledAntigemsBuiltInLinux,
        Icons.Outlined.Terminal, AppColors.accentIndigo) {
        Text(if (installed) L.settings.connections.ready else L.settings.troubleshoot.notInstalled)
        Text(LocalEnvironmentManager.getInstallPath(context), fontFamily = FontFamily.Monospace)
        if (!ai.antigem.BuildConfig.HAS_CHROOT) {
            ai.antigem.ui.settings.search.searchDependency(true, "settings.chrootSettingsScreens.getTheChrootBuild", L.settings.chrootSettingsScreens.getTheChrootBuild) {
                it == "common.ubuntuChroot" || it == "settings.connections.installChoice" || it == "settings.chrootSettingsScreens.restoreABackup"
            }
            Text(L.settings.connections.unsupportedUbuntu)
            TextButton(onClick = { alternate = true }, modifier = Modifier.searchableSetting(SettingsSection.SERVERS,
                L.settings.chrootSettingsScreens.getTheChrootBuild)) { Text(L.settings.chrootSettingsScreens.getTheChrootBuild) }
        }
        if (!installed) Button(onClick = onInstall,
            modifier = Modifier.searchableSetting(SettingsSection.SERVERS, L.settings.chrootSettingsScreens.installAntigemsEnvironment, keywords = "termux linux setup")) {
            Text(L.settings.chrootSettingsScreens.installAntigemsEnvironment)
        }
    }
}

// ===================================================================== Where agents run → Ubuntu chroot (its own page)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChrootManageScreen(
    section: SettingsSection,
    open: (SettingsSection, String) -> Unit,
    link: (SettingsSection) -> Unit,
    path: String?,
    onOpenTerminal: () -> Unit,
    onDeleted: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val installs by ChrootManager.installs.collectAsState()
    val activePath by ChrootManager.activePath.collectAsState()
    // A named visit must never offer management actions for a different instance.
    val target by rememberSaveable(path) {
        mutableStateOf<String?>(path ?: activePath ?: installs.firstOrNull()?.path)
    }
    val install = installs.firstOrNull { it.path == target }
    val visible = LocalSettingsPresented.current
    var forget by remember { mutableStateOf(false) }
    var stop by remember { mutableStateOf(false) }
    var kill by remember { mutableStateOf<Int?>(null) }
    val status by ChrootManager.status.collectAsState()
    val task by ChrootManager.task.collectAsState()
    val probe by ChrootManager.probe.collectAsState()
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var showProcesses by remember { mutableStateOf(false) }
    var confirmUnmount by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteText by remember { mutableStateOf("") }
    var deleteMounts by remember { mutableStateOf<Result<List<Pair<Int, String>>>?>(null) }
    var exitBehavior by remember { mutableStateOf(ChrootManager.exitBehavior(context)) }

    if (install == null) {
        ai.antigem.ui.settings.search.missingSearchItem(true)
        ConnectionColumn {
            ConnectionCard { Text(
                if (installs.isEmpty()) L.settings.chrootSettingsScreens.noUbuntuChrootIsInstalled
                else L.settings.dialog.pageUnavailable,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            ) }
            DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = link)
        }
        return
    }
    val sshTerminal: Boolean? by remember(context) { AuthPreferences(context).useSshTerminal }.collectAsState(initial = null)
    val selectedRuntime = AuthPreferences(context).isChrootModeSync() && install.path == activePath
    val isActiveRuntime = selectedRuntime && !AuthPreferences.currentRemoteMode
    // this page's numbers (the shared ones may be of another install)
    var previous by remember(install.path) { mutableStateOf(status?.takeIf { it.path == install.path }) }
    val s = status?.takeIf { it.path == install.path } ?: previous
    if (s != null && previous != s) SideEffect { previous = s }
    ai.antigem.ui.settings.search.searchDependency(s == null || s.error != null, "settings.connections.check", L.settings.connections.check) {
        when (section) {
            UBUNTU_NETWORK -> true
            UBUNTU_STORAGE -> it != "settings.chrootSettingsScreens.storage" && it != "settings.chrootSettingsScreens.cleanAptCache"
            UBUNTU_SESSION -> it != "settings.chrootSettingsScreens.whenAntigemExits"
            else -> false
        }
    }
    var usage by remember(install.path) { mutableStateOf<ai.antigem.data.local.chroot.ChrootUsage?>(null) }
    var usageBusy by remember(install.path) { mutableStateOf(false) }

    // backups: a file the user picks (one per format), a folder for the clean image, restore through the setup page
    var showRestore by rememberSaveable { mutableStateOf(false) }
    var backupFormat by rememberSaveable { mutableStateOf(ChrootManager.BackupFormat.GZIP) }
    fun startBackup(uri: android.net.Uri, format: ChrootManager.BackupFormat) {
        ChrootManager.runTask(context, L.settings.chrootSettingsScreens.backingUpName(install.name)) { log ->
            ChrootManager.backup(context, install, uri, format, clean = false, totalKbHint = usage?.totalKb, onLine = log)
        }
    }
    val gzLauncher = rememberFilePickerLauncher(
        ActivityResultContracts.CreateDocument(ChrootManager.BackupFormat.GZIP.mime)
    ) { uri -> if (uri != null) startBackup(uri, ChrootManager.BackupFormat.GZIP) }
    val xzLauncher = rememberFilePickerLauncher(
        ActivityResultContracts.CreateDocument(ChrootManager.BackupFormat.XZ.mime)
    ) { uri -> if (uri != null) startBackup(uri, ChrootManager.BackupFormat.XZ) }
    val imageLauncher = rememberFilePickerLauncher(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree ->
        if (tree != null) ChrootManager.runTask(context, L.settings.chrootSettingsScreens.exportingACleanImage) { log ->
            ChrootManager.exportCleanImage(context, install, tree, usage?.totalKb, log)
        }
    }
    if (showRestore && visible) {
        ChrootSetupDialog(onDismiss = { showRestore = false }, restore = true) { inst ->
            showRestore = false
            message = L.settings.chrootSettingsScreens.restoredAsNameChooseItIn(inst.name) to false
        }
    }

    fun measure() {
        if (usageBusy) return
        usageBusy = true
        scope.launch {
            usage = ChrootManager.refreshUsage(context, install)
            if (usage == null) message = L.settings.connections.storageError to true
            usageBusy = false
        }
    }

    fun action(label: String, block: suspend () -> ChrootManager.SuResult?) {
        if (busy != null) return
        busy = label
        message = null
        scope.launch {
            val r = try { block() } catch (e: Exception) { ChrootManager.SuResult(-1, emptyList(), e.message ?: "$e") }
            busy = null
            if (r != null) message = (if (r.ok) L.settings.connections.done(label) else L.settings.connections.failed(label, r.message())) to !r.ok
            ChrootManager.refreshStatus(context, install)
        }
    }

    /** After a start: the bridge comes up in the background, so the page follows it for a while. */
    suspend fun followBridge(): ChrootManager.SuResult {
        repeat(16) {
            kotlinx.coroutines.delay(1500)
            val st = ChrootManager.refreshStatus(context, install)
            if (st?.bridgePid != null) return ChrootManager.SuResult(0, emptyList(), "")
        }
        return ChrootManager.SuResult(1, emptyList(), L.settings.chrootSettingsScreens.theBridgeDidNotComeUp)
    }

    val targetLabel = L.settings.connections.userTarget(install.name, install.path)
    if (visible) {
    if (forget && !selectedRuntime) ai.antigem.ui.settings.components.SettingsRemoval(
        L.settings.chrootSettingsScreens.forgetKeepFiles, L.settings.connections.forget(install.name, install.path),
        cancel = { forget = false }, remove = {
            forget = false
            ChrootManager.forget(context, install.path)
            onDeleted()
        })
    if (stop) AlertDialog(onDismissRequest = { stop = false },
        title = { Text(L.settings.connections.stopUbuntu(targetLabel)) },
        confirmButton = { TextButton(onClick = {
            stop = false
            action(L.common.stop) { ChrootManager.stop(context, install).also { if (it.ok && isActiveRuntime) LocalServerManager.onChrootStopped() } }
        }) { Text(L.common.stop) } },
        dismissButton = { TextButton(onClick = { stop = false }) { Text(L.common.cancel) } })
    kill?.let { pid ->
        AlertDialog(onDismissRequest = { kill = null }, title = { Text(L.settings.connections.kill(pid, targetLabel)) },
            confirmButton = { TextButton(onClick = {
                kill = null
                action(L.settings.chrootSettingsScreens.killPid(pid)) { ChrootManager.killProcess(context, pid, install) }
            }) { Text(L.settings.chrootSettingsScreens.kill) } },
            dismissButton = { TextButton(onClick = { kill = null }) { Text(L.common.cancel) } })
    }
    // ---------------- dialogs
    confirmUnmount?.let { mp ->
        AlertDialog(
            onDismissRequest = { confirmUnmount = null },
            title = { Text(targetLabel + "\n" + L.settings.chrootSettingsScreens.unmount) },
            text = { Text(L.settings.chrootSettingsScreens.mpProgramsInTheChrootThat(mp)) },
            confirmButton = { Button(onClick = { confirmUnmount = null; action(L.settings.chrootSettingsScreens.unmount2) { ChrootManager.unmount(context, mp, install) } },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.settings.chrootSettingsScreens.unmount2) } },
            dismissButton = { TextButton(onClick = { confirmUnmount = null }) { Text(L.common.cancel) } }
        )
    }
    if (confirmDelete) {
        LaunchedEffect(Unit) {
            deleteMounts = null
            deleteMounts = ChrootManager.mountsEverywhere(context, install)
        }
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(L.settings.connections.delete(install.name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(L.settings.chrootSettingsScreens.everythingInPathIsDeletedThe(install.path, (usage?.let { " (${formatKb(it.totalKb)})" } ?: "")), fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(L.settings.chrootSettingsScreens.mountedInsideItRightNowEvery, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    when (val m = deleteMounts) {
                        null -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(L.common.checking, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> m.fold(
                            onSuccess = { list ->
                                if (list.isEmpty()) Text(L.settings.chrootSettingsScreens.nothing, fontSize = 12.sp, color = AppColors.success)
                                list.forEach { (pid, mp) ->
                                    Text("• ${mp.removePrefix(install.path).ifEmpty { "/" }}" + if (pid == 1) L.settings.chrootSettingsScreens.androidsNamespace else L.settings.chrootSettingsScreens.namespaceOfProcessPid(pid),
                                        fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = AppColors.warning)
                                }
                                if (list.isNotEmpty()) ChrootNote(L.settings.chrootSettingsScreens.theyAreUnmountedFirstWhatThey)
                            },
                            onFailure = { Text(L.settings.chrootSettingsScreens.couldNotCheckMessage(it.message), fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                        )
                    }
                    if (selectedRuntime) ChrootNote(L.settings.chrootSettingsScreens.itIsInUseTheBridge, AppColors.warning)
                    Spacer(Modifier.height(10.dp))
                    Text(L.settings.chrootSettingsScreens.typeNameToConfirm(install.name), fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(deleteText, { deleteText = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        val wasActive = selectedRuntime
                        ChrootManager.runTask(context, L.settings.chrootSettingsScreens.deletingName(install.name)) { log ->
                            if (wasActive) LocalServerManager.stopServerCompletely()
                            ChrootManager.delete(context, install, log).also { r ->
                                // the phone is back on AntiGem's environment: reopen so everything starts there
                                if (r.ok && wasActive) ChrootManager.reopenApp(context)
                                else if (r.ok) scope.launch { onDeleted() }
                            }
                        }
                    },
                    enabled = deleteText.trim() == install.name && deleteMounts?.isSuccess == true,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text(L.common.delete) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(L.common.cancel) } }
        )
    }
    task?.let { t ->
        AlertDialog(
            onDismissRequest = { if (!t.running) ChrootManager.clearTask() },
            title = { Text(t.title) },
            text = {
                Column {
                    if (t.running) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(L.settings.chrootSettingsScreens.running, fontSize = 12.5.sp)
                    } else Text(if (t.exitCode == 0) L.settings.chrootSettingsScreens.finished else L.settings.chrootSettingsScreens.failedExitExitcode(t.exitCode),
                        color = if (t.exitCode == 0) AppColors.success else MaterialTheme.colorScheme.error, fontSize = 12.5.sp, modifier = Modifier.padding(bottom = 8.dp))
                    ChrootLog(t.lines, t.running)
                }
            },
            confirmButton = { TextButton(onClick = { ChrootManager.clearTask() }, enabled = !t.running) { Text(L.common.close) } }
        )
    }

    }
    ConnectionColumn {
        // ---------------- overview: state, size, the main actions, delete
        val procs = s?.processCount ?: 0
        val mounted = s != null && s.error == null && (s.holderPid != null || s.mounts.isNotEmpty())
        val (stateText, stateColor) = when {
            s == null -> L.settings.connections.notChecked to MaterialTheme.colorScheme.onSurfaceVariant
            s.error != null -> s.error to MaterialTheme.colorScheme.error
            procs > 0 -> L.settings.chrootSettingsScreens.runningProcesses(procs, (s.sinceEpochSec?.let { L.settings.chrootSettingsScreens.forAge(formatAge(it)) } ?: "")) to AppColors.success
            mounted -> L.settings.chrootSettingsScreens.mountedNothingRunning2 to AppColors.warning
            else -> L.common.stopped to MaterialTheme.colorScheme.onSurfaceVariant
        }
        ChrootSection(install.name, L.settings.targets.runtime(install.os, install.arch, install.user, if (install.uid >= 0) L.settings.targets.uid(install.uid) else ""),
            Icons.Outlined.Memory, stateColor) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stateText, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = stateColor, modifier = Modifier.weight(1f, fill = false))
                if (isActiveRuntime) { Spacer(Modifier.width(8.dp)); ChrootTag(L.settings.chrootSettingsScreens.inUse, AppColors.success) }
                if (install.legacy) { Spacer(Modifier.width(8.dp)); ChrootTag(L.settings.chrootSettingsScreens.firstVersion, AppColors.warning) }
            }
            val free = runCatching { android.os.StatFs("/data").availableBytes }.getOrDefault(-1L)
            Text(
                (usage?.let { L.settings.chrootSettingsScreens.usesFormatkb(formatKb(it.totalKb)) } ?: if (usageBusy) L.settings.chrootSettingsScreens.measuringItsSize else L.settings.chrootSettingsScreens.sizeUnknown) +
                    (if (free >= 0) L.settings.chrootSettingsScreens.formatbytesFreeOnData(formatBytes(free)) else ""),
                fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 2.dp)
            )
            if (isActiveRuntime && s != null && s.error == null) {
                Text(if (s.bridgePid != null) L.settings.chrootSettingsScreens.bridgeRunningPidBridgepid(s.bridgePid) else L.settings.chrootSettingsScreens.bridgeNotRunning, fontSize = 12.sp,
                    color = if (s.bridgePid != null) AppColors.success else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(install.path, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (install.legacy) ChrootNote(L.settings.chrootSettingsScreens.installedByTheFirstChrootVersion, AppColors.warning)
            message?.let { (text, isError) ->
                Text(text, fontSize = 12.sp, color = if (isError) MaterialTheme.colorScheme.error else AppColors.success, modifier = Modifier.padding(top = 4.dp))
            }
            Spacer(Modifier.height(10.dp))
            if (s == null) ChrootNote(L.settings.connections.checkFirst)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (section == UBUNTU_SESSION && s != null && s.error == null) {
                if (procs > 0 || mounted) TextButton(onClick = { stop = true }, enabled = busy == null,
                    modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_SESSION, L.common.stop)) { Text(L.common.stop) }
                if (procs == 0 || (isActiveRuntime && s?.bridgePid == null)) {
                    Button(onClick = {
                        action(L.common.start) {
                            if (isActiveRuntime) {
                                // the server starts the chroot and its bridge
                                LocalServerManager.startServer(context, forceRestart = true)
                                followBridge()
                            } else {
                                val r = ChrootManager.start(context, install)
                                ChrootManager.SuResult(if (r.ok) 0 else 1, emptyList(), r.message)
                            }
                        }
                    }, enabled = busy == null, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(L.common.start, Modifier.searchableSetting(SettingsSection.UBUNTU_SESSION, L.common.start))
                    }
                }
                if (isActiveRuntime && s?.bridgePid != null) {
                    Text(L.settings.connections.restartBridge)
                    OutlinedButton(onClick = {
                        action(L.settings.chrootSettingsScreens.restartBridge) { LocalServerManager.restartServerAndWait(context); followBridge() }
                    }, enabled = busy == null, shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_SESSION, L.settings.chrootSettingsScreens.restartBridge, keywords = "server reload")) { Text(L.settings.chrootSettingsScreens.restartBridge) }
                }
                if (isActiveRuntime && sshTerminal == true) Text(L.settings.connections.sshTerminal)
                if (isActiveRuntime && sshTerminal == false) {
                    OutlinedButton(onClick = { LocalTerminalManager.createNewSession(context, sessionTitle = install.user); onOpenTerminal() },
                        shape = RoundedCornerShape(10.dp)) { Text(L.common.terminal, Modifier.searchableSetting(SettingsSection.UBUNTU_SESSION, L.common.terminal)) }
                    OutlinedButton(onClick = {
                        LocalTerminalManager.createNewSession(context, initialCommand = "sudo -i", sessionTitle = "root"); onOpenTerminal()
                    }, shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_SESSION, L.settings.chrootSettingsScreens.rootShell, keywords = "sudo terminal admin")) { Text(L.settings.chrootSettingsScreens.rootShell) }
                }
                }
                TextButton(onClick = { action(L.common.refresh) {
                    ChrootManager.probe(context)
                    ChrootManager.scan(context)
                    if (section == UBUNTU_STORAGE || section == UBUNTU_CHROOT) measure()
                    null
                } }, enabled = busy == null) {
                    Text(L.settings.connections.check, when (section) {
                        UBUNTU_CHROOT -> Modifier.searchableSetting(SettingsSection.UBUNTU_CHROOT, L.settings.connections.check)
                        UBUNTU_STORAGE -> Modifier.searchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.connections.check)
                        UBUNTU_SESSION -> Modifier.searchableSetting(SettingsSection.UBUNTU_SESSION, L.settings.connections.check)
                        UBUNTU_NETWORK -> Modifier.searchableSetting(SettingsSection.UBUNTU_NETWORK, L.settings.connections.check)
                        UBUNTU_MAINTENANCE -> Modifier.searchableSetting(SettingsSection.UBUNTU_MAINTENANCE, L.settings.connections.check)
                        UBUNTU_PACKAGES -> Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.connections.check)
                        UBUNTU_BACKUP -> Modifier.searchableSetting(SettingsSection.UBUNTU_BACKUP, L.settings.connections.check)
                        else -> Modifier
                    })
                }
            }
            if (busy != null) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("$busy…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (section == UBUNTU_CHROOT) {
            DirectoryLinks(UBUNTU_SESSION to Icons.Outlined.Terminal, UBUNTU_STORAGE to Icons.Outlined.Storage,
                UBUNTU_NETWORK to Icons.Outlined.Dns, UBUNTU_PACKAGES to Icons.Outlined.Inventory2,
                UBUNTU_BACKUP to Icons.Outlined.Backup, UBUNTU_MAINTENANCE to Icons.Outlined.Build,
                open = { open(it, install.path) })
            if (isActiveRuntime) DirectoryLinks(X11_DESKTOP to Icons.Outlined.Computer, open = link)
        }
        if (section == UBUNTU_MAINTENANCE) ConnectionCard {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { deleteText = ""; confirmDelete = true }, enabled = busy == null,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)), shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_MAINTENANCE, L.settings.chrootSettingsScreens.deleteThisUbuntu, keywords = "remove uninstall chroot")) {
                    Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(L.settings.chrootSettingsScreens.deleteThisUbuntu, color = MaterialTheme.colorScheme.error)
                }
                if (!selectedRuntime) TextButton(onClick = { forget = true }) {
                    Text(L.settings.chrootSettingsScreens.forgetKeepFiles, modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_MAINTENANCE, L.settings.chrootSettingsScreens.forgetKeepFiles), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp)
                }
            }
        }

        if (section == UBUNTU_STORAGE) {
            // ---------------- mounts
            SearchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.mounts, keywords = "unmount bind filesystem") {
                ChrootSection(L.settings.chrootSettingsScreens.mounts, L.settings.chrootSettingsScreens.whatIsMountedInsideItRight((s?.let { if (it.holderPid != null) L.settings.chrootSettingsScreens.inItsPrivateNamespace else if (it.mounts.isNotEmpty()) L.settings.chrootSettingsScreens.inAndroidsNamespace else "" } ?: "")),
                    Icons.Outlined.ViewList, AppColors.accentIndigo) {
                    val mounts = s?.mounts.orEmpty()
                    if (s == null || s.error != null) ChrootNote(L.settings.connections.checkFirst) else if (mounts.isEmpty()) Text(L.settings.chrootSettingsScreens.nothingIsMounted, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    mounts.forEach { m ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.mountPoint.removePrefix(install.path).ifEmpty { L.settings.connections.mountRoot }, fontSize = 12.5.sp,
                                    fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text("${m.fsType} · ${m.source}${if (m.readOnly) " · " + L.settings.connections.readOnly else ""}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (m.mountPoint != install.path) TextButton(onClick = { confirmUnmount = m.mountPoint }, enabled = busy == null) {
                                Text(L.settings.chrootSettingsScreens.unmount2, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

        }
        // ---------------- settings (chroot.conf), shared folders included
        val conf = s?.config
        if ((section == UBUNTU_NETWORK || section == UBUNTU_STORAGE) && conf != null && s?.error == null) ChrootConfigSection(section, install, conf, busy == null) { newConf ->
            action(L.settings.chrootSettingsScreens.saveSettings) { ChrootManager.saveConfig(context, install, newConf) }
        }

        if (section == UBUNTU_STORAGE) {
            // ---------------- storage details
            SearchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.storage, keywords = "disk space size usage") {
                ChrootSection(L.settings.chrootSettingsScreens.storage, usage?.let { L.settings.chrootSettingsScreens.formatkbInAll(formatKb(it.totalKb)) } ?: L.settings.chrootSettingsScreens.whereItsSpaceGoes, Icons.Outlined.Storage, AppColors.info) {
                    val u = usage
                    if (u != null && u.totalKb > 0) {
                        val parts = listOf("home" to L.settings.chrootSettingsScreens.homeFolders, "usr" to L.settings.chrootSettingsScreens.programsUsr, "var/lib/apt/lists" to L.settings.connections.aptLists,
                            "var/cache/apt" to L.settings.connections.aptCache, "opt" to "/opt", "tmp" to "/tmp", "root" to L.settings.chrootSettingsScreens.rootsHome)
                            .mapNotNull { (k, label) -> u.partsKb[k]?.takeIf { it > 0 }?.let { label to it } }
                        val other = (u.totalKb - parts.sumOf { it.second }).coerceAtLeast(0)
                        (parts + (L.settings.chrootSettingsScreens.everythingElse to other)).sortedByDescending { it.second }.forEach { (label, kb) ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Row {
                                    Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                    Text(formatKb(kb), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                }
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { (kb.toFloat() / u.totalKb).coerceIn(0f, 1f) }, color = AppColors.info,
                                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                                )
                            }
                        }
                    } else if (usageBusy) Text(L.settings.chrootSettingsScreens.measuring, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SettingsActions(Modifier.padding(top = 6.dp)) {
                        OutlinedButton(onClick = { measure() }, enabled = !usageBusy, shape = RoundedCornerShape(10.dp)) {
                            Text(if (usageBusy) L.settings.chrootSettingsScreens.measuring else L.settings.chrootSettingsScreens.measureAgain)
                        }
                        OutlinedButton(onClick = {
                            ChrootManager.runTask(context, L.settings.chrootSettingsScreens.cleaningTheAptCache) { log -> ChrootManager.execAsRoot(context, install.path, ChrootScripts.CLEAN_SCRIPT, log) }
                        }, shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.cleanAptCache, keywords = "free space clear packages")) { Text(L.settings.chrootSettingsScreens.cleanAptCache) }
                    }
                }
            }

        }
        if (section == UBUNTU_BACKUP) {
            // ---------------- backup & restore
            SearchableSetting(
                SettingsSection.UBUNTU_BACKUP, L.settings.chrootSettingsScreens.backupRestore, hint = L.settings.chrootSettingsScreens.oneFileWithEverythingOfThis,
                keywords = "save archive tar gzip xz"
            ) {
                ChrootSection(L.settings.chrootSettingsScreens.backupRestore, L.settings.chrootSettingsScreens.oneFileWithEverythingOfThis, Icons.Outlined.Backup, AppColors.info) {
                    ChrootManager.BackupFormat.entries.forEach { f ->
                        ChrootRadioRow(if (f == ChrootManager.BackupFormat.GZIP) L.settings.connections.gzip else L.settings.connections.xz, null, backupFormat == f) { backupFormat = f }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Button(onClick = {
                            val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                            val fileName = "${install.name}-$date.${backupFormat.ext}"
                            if (backupFormat == ChrootManager.BackupFormat.GZIP) gzLauncher.launch(fileName) else xzLauncher.launch(fileName)
                        }, enabled = task?.running != true, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)) {
                            Text(L.settings.chrootSettingsScreens.backUp, Modifier.searchableSetting(SettingsSection.UBUNTU_BACKUP, L.settings.chrootSettingsScreens.backUp))
                        }
                        OutlinedButton(onClick = { showRestore = true }, shape = RoundedCornerShape(10.dp)) { Text(L.settings.chrootSettingsScreens.restoreABackup, modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_BACKUP, L.settings.chrootSettingsScreens.restoreABackup)) }
                    }
                    ChrootNote(L.settings.connections.restore)
                    if (mounted && s?.holderPid == null) ChrootNote(L.settings.chrootSettingsScreens.itsMountsAreInAndroidsNamespace, AppColors.warning)
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f), modifier = Modifier.padding(vertical = 10.dp))
                    Text(
                    L.settings.chrootSettingsScreens.cleanImageToShare, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_BACKUP, L.settings.chrootSettingsScreens.cleanImageToShare, keywords = "export rootfs prebuilt")
                )
                    ChrootNote(L.settings.chrootSettingsScreens.leavesOutTheHomeFoldersLogins(ai.antigem.data.local.chroot.ChrootInstaller.prebuiltAsset(), ai.antigem.data.local.chroot.ChrootInstaller.PREBUILT_TAG))
                    OutlinedButton(onClick = { imageLauncher.launch(null) }, enabled = task?.running != true, shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.padding(top = 6.dp)) { Text(L.settings.chrootSettingsScreens.exportACleanImage, modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_BACKUP, L.settings.chrootSettingsScreens.exportACleanImage)) }
                }
            }

        }
        if (section == UBUNTU_PACKAGES) {
            // ---------------- packages
            ChrootPackagesSection(install)

            // ---------------- user
            ChrootUserSection(install)

        }
        if (section == UBUNTU_SESSION) {
        if (!isActiveRuntime) {
            ConnectionCard { Text(L.settings.connections.applyUbuntu) }
            DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = link)
        } else if (sshTerminal == true) DirectoryLinks(TERMINAL to Icons.Outlined.Terminal, open = link)
            // ---------------- exit
            SearchableSetting(
                SettingsSection.UBUNTU_SESSION, L.settings.chrootSettingsScreens.whenAntigemExits, hint = L.settings.chrootSettingsScreens.exitFromTheMenuOrThe,
                keywords = "close quit stop chroot"
            ) {
                ChrootSection(L.settings.chrootSettingsScreens.whenAntigemExits, L.settings.chrootSettingsScreens.exitFromTheMenuOrThe,
                    Icons.Outlined.ExitToApp, AppColors.warning) {
                    ChrootExitBehavior.entries.forEach { b ->
                        ChrootRadioRow(b.label, b.description, exitBehavior == b) {
                            exitBehavior = b
                            ChrootManager.setExitBehavior(context, b)
                        }
                    }
                }
            }

        }
        if (section == UBUNTU_MAINTENANCE) {
            // ---------------- processes
            SearchableSetting(SettingsSection.UBUNTU_MAINTENANCE, L.settings.chrootSettingsScreens.processes, keywords = "kill pid running") {
                ChrootSection(L.settings.chrootSettingsScreens.processes, if (s == null || s.error != null) L.settings.connections.notChecked else L.settings.chrootSettingsScreens.procsRunningInIt(procs), Icons.Outlined.Memory, AppColors.accentTeal) {
                    TextButton(onClick = { showProcesses = !showProcesses }) { Text(if (showProcesses) L.common.hide else L.common.show, color = MaterialTheme.colorScheme.primary) }
                    if (showProcesses) s?.processes.orEmpty().forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${p.pid}", fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(56.dp))
                            Text(p.command, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, modifier = Modifier.weight(1f))
                            TextButton(onClick = { kill = p.pid }, enabled = busy == null) {
                                Text(L.settings.chrootSettingsScreens.kill, color = MaterialTheme.colorScheme.error, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }

            // ---------------- repair, about
            SearchableSetting(
                SettingsSection.UBUNTU_MAINTENANCE, L.settings.chrootSettingsScreens.repair, hint = L.settings.chrootSettingsScreens.setsUpTheNetworkGroupsThe,
                keywords = "fix network groups bridge"
            ) {
                ChrootSection(L.settings.chrootSettingsScreens.repair, L.settings.chrootSettingsScreens.setsUpTheNetworkGroupsThe, Icons.Outlined.Build, AppColors.accentAlt) {
                    OutlinedButton(onClick = {
                        ChrootManager.runTask(context, L.settings.chrootSettingsScreens.repairingName(install.name)) { log ->
                            val st = ChrootManager.start(context, install, withBridge = true, onLine = log)
                            if (!st.ok) return@runTask ChrootManager.SuResult(1, emptyList(), st.message)
                            log(if (st.bridgeUpdated) L.settings.connections.bridgeUpdated else L.settings.connections.bridgeCurrent)
                            ChrootManager.execAsRoot(context, install.path,
                                ChrootScripts.userScript(install.user, android.os.Process.myUid(), "", sudoNoPassword = true, keepSudoers = true), log)
                        }
                    }, shape = RoundedCornerShape(10.dp)) { Text(L.settings.chrootSettingsScreens.repair) }
                }
            }
            SearchableSetting(SettingsSection.UBUNTU_MAINTENANCE, L.settings.chrootSettingsScreens.aboutThisPhone, keywords = "root selinux kernel info") {
                ChrootSection(L.settings.chrootSettingsScreens.aboutThisPhone, null, Icons.Outlined.Info, MaterialTheme.colorScheme.onSurfaceVariant) {
                    val p = probe
                    ChrootKeyValue(L.common.root, p?.rootManager ?: "…")
                    ChrootKeyValue(L.settings.chrootSettingsScreens.mountTools, p?.let { if (it.canPrivateNs) "unshare + nsenter (${it.busybox ?: "toybox"})" else L.settings.chrootSettingsScreens.noUnshareNsenter } ?: "…")
                    ChrootKeyValue("SELinux", p?.selinux ?: "…")
                    ChrootKeyValue(L.settings.chrootSettingsScreens.kernel, p?.kernel ?: "…")
                    ChrootKeyValue(L.settings.chrootSettingsScreens.source, install.source)
                    ChrootKeyValue(L.settings.chrootSettingsScreens.controlScript, ChrootManager.ctlFile(context).absolutePath, mono = true)
                }
            }
        }

    }
}

private fun formatAge(sinceEpochSec: Long): String {
    val secs = (System.currentTimeMillis() / 1000 - sinceEpochSec).coerceAtLeast(0)
    return when {
        secs < 60 -> L.settings.chrootSettingsScreens.ageSeconds(secs)
        secs < 3600 -> L.settings.chrootSettingsScreens.ageMinutes(secs / 60)
        secs < 86400 -> L.settings.chrootSettingsScreens.valueHValue2Min(secs / 3600, (secs % 3600) / 60)
        else -> L.settings.chrootSettingsScreens.valueDValue2H(secs / 86400, (secs % 86400) / 3600)
    }
}

/** Shown instead of a Termux-only page while the Ubuntu chroot is the phone's runtime. */
@Composable
fun TermuxOnlyNotice(title: String, note: String? = null, onOpenEnvironment: () -> Unit) {
    ConnectionColumn {
        ChrootSection(L.settings.chrootSettingsScreens.titleWorksWithAntigemsBuiltIn(title), L.settings.chrootSettingsScreens.thisPhoneRunsTheUbuntuChroot(title), Icons.Outlined.Info, AppColors.warning) {
            if (note != null) ChrootNote(note, AppColors.info)
        }
        DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = { onOpenEnvironment() })
    }
}
