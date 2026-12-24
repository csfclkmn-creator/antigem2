package ai.antigem.ui.settings.chroot

import ai.antigem.ui.settings.components.SettingsActions
import ai.antigem.data.local.chroot.ChrootBind
import ai.antigem.data.local.chroot.ChrootConfig
import ai.antigem.data.local.chroot.ChrootDnsMode
import ai.antigem.data.local.chroot.ChrootFound
import ai.antigem.data.local.chroot.ChrootInstall
import ai.antigem.data.local.chroot.ChrootInstallRequest
import ai.antigem.data.local.chroot.ChrootInstallStep
import ai.antigem.data.local.chroot.ChrootInstaller
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.local.chroot.ChrootNsMode
import ai.antigem.data.local.chroot.ChrootPackageBundle
import ai.antigem.data.local.chroot.ChrootScripts
import ai.antigem.data.local.chroot.ChrootSource
import ai.antigem.data.local.chroot.UbuntuRelease
import androidx.compose.material3.MaterialTheme
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import ai.antigem.ui.components.rememberFilePickerLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.AlertDialog
import ai.antigem.ui.settings.connections.ConnectionCard

/** The full-page Ubuntu chroot setup, shown over whatever opened it (first-launch installer, Settings). */
@Composable
fun ChrootSetupDialog(onDismiss: () -> Unit, restore: Boolean = false, activate: Boolean = !restore, onDone: (ChrootInstall) -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.systemBarsPadding().imePadding()) {
                // the normal build has no Linux bridge for the chroot: every way in (first-launch installer, Settings)
                // lands on the page that installs the chroot build instead
                if (ai.antigem.BuildConfig.HAS_CHROOT) ChrootSetupScreen(onClose = onDismiss, restore = restore, activate = activate, onDone = onDone)
                else ChrootBuildScreen(onClose = onDismiss)
            }
        }
    }
}

internal class UbuntuSetupMemory : androidx.lifecycle.ViewModel() {
    val forms = mutableMapOf<String, UbuntuSetupFields>()
}
internal class UbuntuSetupFields {
    val url = mutableStateOf("")
    val password = mutableStateOf("")
}

internal val PackageSaver = androidx.compose.runtime.saveable.listSaver<Set<ChrootPackageBundle>, String>(
    save = { values -> values.map { it.name } },
    restore = { names -> ChrootPackageBundle.entries.filter { it.name in names }.toSet() }
)

private enum class SourceChoice { PREBUILT, OFFICIAL_2404, OFFICIAL_2604, OFFICIAL_2204, URL, FILE }
private enum class LocationChoice { DEFAULT, APP, CUSTOM }

@Composable
fun ChrootSetupScreen(
    onClose: () -> Unit,
    /** Restoring a backup: a file from the phone, installed as a new copy next to the others (not switched to). */
    restore: Boolean = false,
    activate: Boolean = !restore,
    onDone: (ChrootInstall) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by ChrootInstaller.state.collectAsState()
    val logs by ChrootInstaller.logs.collectAsState()
    val probe by ChrootManager.probe.collectAsState()
    val found by ChrootManager.found.collectAsState()
    val installs by ChrootManager.installs.collectAsState()

    var review by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var prebuiltAvailable by remember { mutableStateOf<Boolean?>(null) }

    var source by rememberSaveable { mutableStateOf(if (restore) SourceChoice.FILE else SourceChoice.OFFICIAL_2404) }
    val memory = androidx.lifecycle.viewmodel.compose.viewModel<UbuntuSetupMemory>()
    val formId = rememberSaveable { java.util.UUID.randomUUID().toString() }
    val form = remember(formId) { memory.forms.getOrPut(formId) { UbuntuSetupFields() } }
    var url by form.url
    var sha by rememberSaveable { mutableStateOf("") }
    var fileUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var fileName by rememberSaveable { mutableStateOf("") }

    var location by rememberSaveable { mutableStateOf(LocationChoice.DEFAULT) }
    var name by rememberSaveable { mutableStateOf(if (restore) "ubuntu-restored" else "ubuntu-24.04") }
    var nameEdited by rememberSaveable { mutableStateOf(restore) }
    var customPath by rememberSaveable { mutableStateOf("${ChrootManager.BASE_DIR}/ubuntu") }

    var user by rememberSaveable { mutableStateOf("ubuntu") }
    var password by form.password
    var showPassword by remember { mutableStateOf(false) }
    var sudoNoPassword by rememberSaveable { mutableStateOf(true) }

    var mountSdcard by rememberSaveable { mutableStateOf(true) }
    var sdcardRo by rememberSaveable { mutableStateOf(false) }
    var mountStorage by rememberSaveable { mutableStateOf(true) }
    var dnsAuto by rememberSaveable { mutableStateOf(true) }
    var dnsCustom by rememberSaveable { mutableStateOf("1.1.1.1, 8.8.8.8") }
    var nsMode by rememberSaveable { mutableStateOf(ChrootNsMode.PRIVATE) }
    var sharedFolders by rememberSaveable(stateSaver = FolderSaver) { mutableStateOf(emptyList<ChrootBind>()) }

    var bundles by rememberSaveable(stateSaver = PackageSaver) { mutableStateOf(setOf(ChrootPackageBundle.PYTHON, ChrootPackageBundle.NODE)) }
    var extraPackages by rememberSaveable { mutableStateOf("") }

    var adoptingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var adoptBusy by remember { mutableStateOf(false) }
    var adoptError by remember { mutableStateOf<String?>(null) }

    val filePicker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            fileUri = uri
            fileName = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment.orEmpty()
            source = SourceChoice.FILE
        }
    }

    fun runCheck() {
        if (checking) return
        checking = true
        scope.launch {
            val p = ChrootManager.probe(context)
            if (p.rootOk) {
                ChrootManager.scan(context)
                if (!p.canPrivateNs) nsMode = ChrootNsMode.GLOBAL
            }
            checking = false
        }
    }

    // restoring: the backup file is the first thing to pick
    var pickerRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (restore && !state.running && state.result == null && state.error == null && fileUri == null && !pickerRequested) {
            pickerRequested = true
            filePicker.launch(arrayOf("*/*"))
        }
    }
    LaunchedEffect(Unit) {
        if (!state.running && state.result == null && state.error == null) ChrootInstaller.reset()
        prebuiltAvailable = ChrootInstaller.prebuiltAvailable()
    }

    // the release decides the default name
    LaunchedEffect(source) {
        if (!nameEdited) {
            name = when (source) {
                SourceChoice.OFFICIAL_2604 -> "ubuntu-26.04"
                SourceChoice.OFFICIAL_2204 -> "ubuntu-22.04"
                SourceChoice.PREBUILT, SourceChoice.OFFICIAL_2404 -> "ubuntu-24.04"
                else -> "linux"
            }
        }
    }

    val path = when (location) {
        LocationChoice.DEFAULT -> "${ChrootManager.BASE_DIR}/$name"
        LocationChoice.APP -> ChrootManager.appStorageDir(context, name)
        LocationChoice.CUSTOM -> customPath.trim().trimEnd('/')
    }
    val inAppStorage = ChrootManager.isInAppStorage(context, path)

    // the screen stays on while installing
    ai.antigem.ui.components.KeepScreenOn(state.running)

    val installing = state.running || state.result != null || state.error != null
    // The form fields live above the current panel, including while a system picker covers it.
    val stages = if (restore) listOf(L.common.thisPhone, L.settings.connections.setupLocation)
        else listOf(L.common.thisPhone, L.settings.connections.setupLocation, L.settings.connections.userAccess,
            L.settings.connections.storage, L.settings.connections.network, L.settings.chrootSetup.packages)
    var panel by rememberSaveable { mutableStateOf(0) }
    fun back() {
        when {
            adoptBusy -> Unit
            installing -> { memory.forms.remove(formId); onClose() }
            adoptingPath != null -> adoptingPath = null
            panel > 0 -> panel--
            else -> { memory.forms.remove(formId); onClose() }
        }
    }
    BackHandler { back() }

    Column(Modifier.fillMaxSize()) {
        // header
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, L.common.back, tint = MaterialTheme.colorScheme.onSurface) }
            Column(Modifier.weight(1f)) {
                Text(if (restore) L.settings.chrootSetup.restoreAnUbuntuBackup else L.common.ubuntuChrootRoot, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(if (installing) L.settings.chrootSetup.aRealUbuntuOnThisPhone else L.settings.shell.step(panel + 1, stages[panel]), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = AppColors.border.copy(alpha = 0.5f))

        Column(
            Modifier.weight(1f).verticalScroll(androidx.compose.runtime.key(panel, installing) { rememberScrollState() }).padding(16.dp),
            verticalArrangement = chrootColumnSpacing
        ) {
            if (installing) {
                InstallProgress(activate, state.step, state.progress, state.detail, state.done, state.error, state.result != null, logs)
            } else {
                if (panel == 0) {
                // ---------------- the phone
                ChrootSection(L.common.thisPhone, L.settings.chrootSetup.rootTheMountToolsAndFree, Icons.Outlined.Search) {
                    when {
                        checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Text(L.settings.chrootSetup.checkingAcceptTheRootManagersPrompt, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                        probe == null -> Text(L.settings.chrootSetup.notCheckedYet, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        probe?.rootOk != true -> {
                            Text(probe?.error ?: L.settings.chrootSetup.noRootAccess, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                        }
                        else -> {
                            val p = probe!!
                            ChrootKeyValue(L.common.root, p.rootManager ?: L.settings.connections.granted, AppColors.success)
                            ChrootKeyValue(L.settings.connections.cpu, L.settings.connections.kernel(p.machine ?: "?", p.kernel ?: "?"))
                            ChrootKeyValue("SELinux", p.selinux ?: "?")
                            ChrootKeyValue(L.settings.chrootSetup.mountTools, if (p.canPrivateNs) "unshare + nsenter (${p.busybox ?: "toybox"})" else L.settings.chrootSetup.noUnshareNsenterGlobalNamespaceOnly,
                                if (p.canPrivateNs) AppColors.success else AppColors.warning)
                            val free = runCatching { android.os.StatFs("/data").availableBytes }.getOrDefault(-1L)
                            if (free >= 0) ChrootKeyValue(L.settings.chrootSetup.freeOnData, formatBytes(free), if (free < (2L shl 30)) AppColors.warning else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (!checking) {
                        TextButton(onClick = { runCheck() }) { Text(if (probe == null) L.settings.connections.check else L.common.checkAgain, color = MaterialTheme.colorScheme.primary) }
                    }
                }

                // ---------------- installs already on the phone
                val foundList = found.orEmpty()
                if (!restore && probe?.rootOk == true && foundList.isNotEmpty()) {
                    ChrootSection(L.settings.chrootSetup.foundOnThisPhone, L.settings.chrootSetup.useAnInstallThatIsAlready, Icons.Outlined.Storage) {
                        foundList.forEach { f ->
                            val known = installs.firstOrNull { it.path == f.path }
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(f.os.ifBlank { L.settings.chrootSetup.linux }, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                    if (f.running) ChrootTag(L.common.running, AppColors.success)
                                    else if (f.mounted) ChrootTag(L.settings.chrootSetup.mountedNothingRunning, AppColors.warning)
                                    if (!f.hasManifest) { Spacer(Modifier.width(4.dp)); ChrootTag(L.settings.chrootSetup.notAntigemsYet, AppColors.warning) }
                                }
                                Text("${f.path} · ${f.arch}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    if (f.hasManifest) {
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    val inst = known ?: f.toInstall()
                                                    ChrootManager.addOrUpdate(context, inst)
                                                    if (activate) ChrootManager.activate(context, inst)
                                                    memory.forms.remove(formId)
                                                    onDone(inst)
                                                }
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)
                                        ) { Text(if (activate) L.settings.chrootSetup.useThis else L.settings.connections.adopt, fontSize = 12.5.sp) }
                                    } else {
                                        Button(
                                            onClick = { adoptingPath = f.path; adoptError = null },
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)
                                        ) { Text(L.settings.chrootSetup.adopt, fontSize = 12.5.sp) }
                                    }
                                }
                                if (adoptingPath == f.path) {
                                    AdoptPanel(f, adoptBusy, adoptError) { u ->
                                        adoptBusy = true
                                        adoptError = null
                                        scope.launch {
                                            val r = ChrootManager.adopt(context, f, u)
                                            adoptBusy = false
                                            r.onSuccess { inst ->
                                                if (activate) ChrootManager.activate(context, inst)
                                                adoptingPath = null
                                                memory.forms.remove(formId)
                                                onDone(inst)
                                            }.onFailure { adoptError = it.message }
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                        }
                    }
                }

                }
                if (panel == 1) {
                // ---------------- source
                ChrootSection(L.settings.chrootSetup.source, L.settings.chrootSetup.whereTheUbuntuRootfsComesFrom, Icons.Outlined.Cloud) {
                    if (!restore) {
                    ChrootRadioRow(
                        L.settings.chrootSetup.antigemUbuntuPrebuilt,
                        L.settings.chrootSetup.ubuntu2404WithSudoGit,
                        selected = source == SourceChoice.PREBUILT,
                        enabled = prebuiltAvailable == true,
                        tag = when (prebuiltAvailable) { true -> L.settings.connections.recommended; false -> L.settings.chrootSetup.notPublishedYet; null -> L.common.checking },
                        tagColor = if (prebuiltAvailable == true) AppColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                    ) { source = SourceChoice.PREBUILT }
                    ChrootRadioRow(UbuntuRelease.NOBLE.label, L.settings.chrootSetup.officialUbuntuBaseFromCdimageUbuntu,
                        source == SourceChoice.OFFICIAL_2404, tag = "LTS") { source = SourceChoice.OFFICIAL_2404 }
                    ChrootRadioRow(UbuntuRelease.RESOLUTE.label, L.settings.chrootSetup.officialUbuntuBaseTheNewestLts, source == SourceChoice.OFFICIAL_2604) { source = SourceChoice.OFFICIAL_2604 }
                    ChrootRadioRow(UbuntuRelease.JAMMY.label, L.settings.chrootSetup.officialUbuntuBaseTheOlderLts, source == SourceChoice.OFFICIAL_2204) { source = SourceChoice.OFFICIAL_2204 }
                    ChrootRadioRow(L.settings.chrootSetup.anotherUrl, L.settings.chrootSetup.anyRootfsTarGzTarXz, source == SourceChoice.URL) { source = SourceChoice.URL }
                    if (source == SourceChoice.URL) {
                        OutlinedTextField(url, { url = it }, label = { Text(L.settings.chrootSetup.rootfsUrl) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(sha, { sha = it }, label = { Text(L.settings.chrootSetup.sha256Optional) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                    }
                    ChrootRadioRow(L.settings.chrootSetup.aFileOnThisPhone, L.settings.chrootSetup.anAntigemBackupKeepsItsUser, source == SourceChoice.FILE) {
                        if (fileUri == null) filePicker.launch(arrayOf("*/*")) else source = SourceChoice.FILE
                    }
                    } else ChrootNote(L.settings.connections.restore)
                    if (source == SourceChoice.FILE) {
                        OutlinedButton(onClick = { filePicker.launch(arrayOf("*/*")) }, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (fileUri == null) L.settings.chrootSetup.chooseAFile else fileName.ifBlank { L.settings.chrootSetup.chosen }, fontSize = 12.5.sp)
                        }
                    }
                }

                // ---------------- location
                ChrootSection(L.common.location, L.settings.chrootSetup.theRootfsNeedsLinuxPermissionsSo, Icons.Outlined.Storage) {
                    ChrootRadioRow("${ChrootManager.BASE_DIR}/<name>", L.settings.chrootSetup.staysWhenAntigemIsUninstalledOr,
                        location == LocationChoice.DEFAULT, tag = L.settings.connections.recommended) { location = LocationChoice.DEFAULT }
                    ChrootRadioRow(L.settings.chrootSetup.antigemsAppStorage, L.settings.chrootSetup.removedTogetherWithTheAppUninstall,
                        location == LocationChoice.APP) { location = LocationChoice.APP; nsMode = ChrootNsMode.PRIVATE }
                    ChrootRadioRow(L.settings.chrootSetup.anotherFolderOnData, null, location == LocationChoice.CUSTOM) { location = LocationChoice.CUSTOM }
                    if (location == LocationChoice.CUSTOM) {
                        OutlinedTextField(customPath, { customPath = it }, label = { Text(L.settings.chrootSetup.folder) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                    } else {
                        OutlinedTextField(name, { name = it.trim(); nameEdited = true }, label = { Text(L.common.name) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                    }
                    ChrootNote(L.settings.chrootSetup.installsIntoPath(path))
                    val pathError = ChrootManager.validateRootPath(path)
                        ?: if (location != LocationChoice.CUSTOM && !ChrootManager.isInstallName(name)) L.settings.chrootSetup.theNameMayUseLettersDigits else null
                    if (pathError != null) ChrootNote(pathError, MaterialTheme.colorScheme.error)
                    if (installs.any { it.path == path }) ChrootNote(L.settings.chrootSetup.antigemAlreadyHasAnInstallThere, MaterialTheme.colorScheme.error)
                }

                }
                if (panel == 2) {
                // ---------------- user
                ChrootSection(L.common.user, L.settings.chrootSetup.theNormalUserTheBridgeThe, Icons.Outlined.Person) {
                    if (source == SourceChoice.FILE) ChrootNote(L.settings.chrootSetup.restoringAnAntigemBackupKeepsThe, AppColors.info)
                    OutlinedTextField(user, { user = it.trim().lowercase() }, label = { Text(L.settings.chrootSetup.userName) }, singleLine = true,
                        isError = !ChrootManager.isUserName(user), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        password, { password = it.replace("\n", "") }, label = { Text(L.settings.chrootSetup.passwordOptional) }, singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPassword) L.common.hide else L.common.show)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp)
                    )
                    ChrootSwitchRow(L.settings.chrootSettingsScreens.sudoNoPassword, L.settings.chrootSetup.agentsCanInstallPackagesWithoutAsking,
                        sudoNoPassword) { sudoNoPassword = it }
                    if (!sudoNoPassword && password.isBlank()) ChrootNote(L.settings.chrootSetup.withoutAPasswordSudoCouldNever, MaterialTheme.colorScheme.error)
                }

                }
                if (panel == 3) {
                // ---------------- options
                ChrootSection(L.settings.connections.storage, L.settings.chrootSetup.allOfTheseCanBeChanged, Icons.Outlined.Settings) {
                    ChrootSwitchRow(L.settings.chrootSetup.phoneStorageAtSdcard, L.settings.chrootSetup.yourFilesDownloadDcimInsideThe, mountSdcard) { mountSdcard = it }
                    if (mountSdcard) ChrootSwitchRow(L.settings.chrootSetup.readOnly, L.settings.chrootSetup.programsInTheChrootCanRead, sdcardRo) { sdcardRo = it }
                    if (mountSdcard) ChrootSwitchRow(L.settings.chrootSetup.usbDrivesAndSdCardsStorage,
                        if (sdcardRo) L.settings.chrootSetup.offWithAReadOnlySdcard
                        else L.settings.chrootSetup.everyVolumeAtStorageAlsoDrives,
                        mountStorage && !sdcardRo, enabled = !sdcardRo) { mountStorage = it }
                    ChrootNote(L.settings.chrootSetup.usbDevicesFastbootAdbSerialAdapters)
                    ChrootFoldersEditor(user = user, binds = sharedFolders) { sharedFolders = it }
                }
                }
                if (panel == 4) {
                ChrootSection(L.settings.connections.network, icon = Icons.Outlined.Settings) {
                    ChrootSwitchRow(L.settings.chrootSetup.automaticDns, L.settings.chrootSetup.usesThePhonesDnsServersAt, dnsAuto) { dnsAuto = it }
                    if (!dnsAuto) {
                        OutlinedTextField(dnsCustom, { dnsCustom = it }, label = { Text(L.settings.chrootSetup.dnsServersCommaSeparated) }, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(L.settings.chrootSetup.mountNamespace, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    ChrootRadioRow(ChrootNsMode.PRIVATE.label,
                        L.settings.chrootSetup.theChrootsMountsDevProcSdcard,
                        nsMode == ChrootNsMode.PRIVATE, enabled = probe?.canPrivateNs != false) { nsMode = ChrootNsMode.PRIVATE }
                    ChrootRadioRow(ChrootNsMode.GLOBAL.label,
                        L.settings.chrootSetup.mountsVisibleToTheWholePhone,
                        nsMode == ChrootNsMode.GLOBAL, enabled = !inAppStorage) { nsMode = ChrootNsMode.GLOBAL }

                }

                }
                if (panel == 5) {
                // ---------------- packages
                ChrootSection(L.settings.chrootSetup.packages, L.settings.chrootSetup.installedWithAptRightAfterThe, Icons.Outlined.Inventory2) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp).toggleRowSemantics(true, null, role = Role.Checkbox, enabled = false)) {
                        Checkbox(true, null, enabled = false, modifier = Modifier.mergedIntoRow())
                        Column(Modifier.weight(1f)) {
                            Text(L.settings.connections.always(ChrootPackageBundle.ESSENTIALS.title), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(ChrootPackageBundle.ESSENTIALS.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    ChrootPackageBundle.entries.filter { it != ChrootPackageBundle.ESSENTIALS }.forEach { b ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).toggleRowSemantics(b in bundles, { on -> bundles = if (on) bundles + b else bundles - b }, role = Role.Checkbox)) {
                            Checkbox(b in bundles, null,
                                colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary), modifier = Modifier.mergedIntoRow())
                            Column(Modifier.weight(1f)) {
                                Text(b.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                Text(b.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    OutlinedTextField(extraPackages, { extraPackages = it }, label = { Text(L.settings.chrootSetup.morePackagesSpaceSeparated) },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
                    val bad = extraPackages.split(Regex("[\\s,]+")).filter { it.isNotBlank() && !ChrootScripts.isPackageName(it) }
                    if (bad.isNotEmpty()) ChrootNote(L.settings.chrootSetup.notPackageNamesValue(bad.joinToString(" ")), MaterialTheme.colorScheme.error)
                }
                }
            }
        }

        // ---------------- actions
        HorizontalDivider(color = AppColors.border.copy(alpha = 0.5f))
        Column(Modifier.fillMaxWidth().padding(16.dp)) { ConnectionCard {
            when {
                state.result != null -> Button(
                    onClick = { val r = state.result!!; ChrootInstaller.reset(); memory.forms.remove(formId); onDone(r) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) { Text(L.common.done, fontWeight = FontWeight.SemiBold) }
                state.running -> {
                    val canCancel = state.step == null || state.step!!.ordinal <= ChrootInstallStep.VERIFY.ordinal
                    SettingsActions {
                        OutlinedButton(onClick = { memory.forms.remove(formId); onClose() }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                            Text(L.settings.chrootSetup.continueInBackground)
                        }
                        if (canCancel) OutlinedButton(onClick = { ChrootInstaller.cancel() }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                            Text(L.common.cancel, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                state.error != null -> SettingsActions {
                    Button(onClick = { ChrootInstaller.retry(context) }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.common.retry) }
                    OutlinedButton(onClick = { ChrootInstaller.reset() }, modifier = Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)) {
                        Text(L.settings.chrootSetup.changeOptions)
                    }
                }
                else -> {
                    val extra = extraPackages.split(Regex("[\\s,]+")).filter { it.isNotBlank() }
                    val src: ChrootSource? = when (source) {
                        SourceChoice.PREBUILT -> ChrootSource.Prebuilt
                        SourceChoice.OFFICIAL_2404 -> ChrootSource.Official(UbuntuRelease.NOBLE)
                        SourceChoice.OFFICIAL_2604 -> ChrootSource.Official(UbuntuRelease.RESOLUTE)
                        SourceChoice.OFFICIAL_2204 -> ChrootSource.Official(UbuntuRelease.JAMMY)
                        SourceChoice.URL -> url.trim().takeIf { it.startsWith("https://") || it.startsWith("http://") }?.let { ChrootSource.Url(it, sha.trim().ifBlank { null }) }
                        SourceChoice.FILE -> fileUri?.let { ChrootSource.LocalFile(it, fileName) }
                    }
                    val dnsList = dnsCustom.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
                    val problem = when {
                        probe?.rootOk != true -> L.settings.chrootSetup.rootAccessIsNeededCheckAbove
                        panel == 0 -> null
                        src == null -> if (source == SourceChoice.FILE) L.settings.chrootSetup.chooseAFile2 else L.settings.connections.address
                        src is ChrootSource.Url && !src.url.startsWith("https://", ignoreCase = true) &&
                            src.sha256?.trim()?.matches(Regex("^[0-9a-fA-F]{64}$")) != true -> L.settings.chrootSetup.aPlainHttpLinkNeedsIts
                        src is ChrootSource.Url && !src.sha256.isNullOrBlank() && src.sha256?.matches(Regex("^[0-9a-fA-F]{64}$")) != true -> L.settings.connections.checksum
                        inAppStorage && probe?.canPrivateNs == false -> L.settings.connections.checkNamespace
                        ChrootManager.validateRootPath(path) != null -> ChrootManager.validateRootPath(path)
                        location != LocationChoice.CUSTOM && !ChrootManager.isInstallName(name) -> L.settings.chrootSetup.checkTheName
                        installs.any { it.path == path } -> L.settings.chrootSetup.thatFolderIsAlreadyAnInstall
                        panel == 1 || restore -> null
                        !ChrootManager.isUserName(user) -> L.settings.chrootSetup.checkTheUserName
                        !sudoNoPassword && password.isBlank() -> L.settings.chrootSetup.setAPasswordOrKeepSudo
                        panel < 4 -> null
                        !dnsAuto && (dnsList.isEmpty() || dnsList.any { !ChrootManager.isDnsServer(it) }) -> L.settings.chrootSetup.checkTheDnsServers
                        panel == 4 -> null
                        extra.any { !ChrootScripts.isPackageName(it) } -> L.settings.chrootSetup.checkThePackageNames
                        else -> null
                    }
                    if (problem != null) Text(problem, fontSize = 12.sp, color = AppColors.warning)
                    if (panel == 0 && !activate && !restore) Text(L.settings.connections.installOnly)
                    if (review && problem == null && src != null) AlertDialog(
                        onDismissRequest = { review = false },
                        title = { Text(L.settings.connections.reviewUbuntu) },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(when (src) {
                                    is ChrootSource.Url -> src.url.substringBefore('?').substringBefore('#').substringAfterLast('/')
                                    is ChrootSource.LocalFile -> src.displayName
                                    is ChrootSource.Official -> src.release.label
                                    ChrootSource.Prebuilt -> L.settings.chrootSetup.antigemUbuntuPrebuilt
                                })
                                Text(L.settings.chrootSetup.installsIntoPath(path))
                                if (restore) Text(L.settings.connections.restore) else {
                                    Text(L.settings.chrootSettingsScreens.userUser(user))
                                    Text(if (sudoNoPassword) L.settings.chrootSettingsScreens.sudoNoPassword else L.settings.chrootSettingsScreens.sudoAskPassword)
                                    Text(nsMode.label)
                                    Text(L.settings.connections.reviewMounts)
                                    if (mountSdcard) Text(if (sdcardRo) L.settings.chrootSettingsScreens.readOnlySdcard else L.settings.chrootSettingsScreens.phoneStorageAtSdcard)
                                    if (mountStorage && mountSdcard && !sdcardRo) Text(L.settings.chrootSettingsScreens.usbDrivesAndSdCardsStorage)
                                    sharedFolders.forEach { Text(it.source + " → " + it.target + if (it.readOnly) " · " + L.settings.connections.readOnly else "") }
                                    Text((bundles + ChrootPackageBundle.ESSENTIALS).joinToString { it.title })
                                    if (extra.isNotEmpty()) Text(extra.joinToString())
                                }
                                if (!activate) Text(L.settings.connections.installOnly)
                            }
                        },
                        dismissButton = { TextButton(onClick = { review = false }) { Text(L.settings.chrootSetup.changeOptions) } },
                        confirmButton = { Button(onClick = {
                            review = false
                            // shared folders added for another user name follow the one chosen now
                            val binds = sharedFolders.map { b ->
                                val m = Regex("^/home/[^/]+(/.*)$").find(b.target)
                                if (m != null && !b.target.startsWith("/home/$user/")) b.copy(target = "/home/$user${m.groupValues[1]}") else b
                            }
                            ChrootInstaller.start(
                                context,
                                ChrootInstallRequest(
                                    source = src, path = path,
                                    name = if (location == LocationChoice.CUSTOM) path.substringAfterLast('/') else name,
                                    user = user, password = password, sudoNoPassword = sudoNoPassword,
                                    config = ChrootConfig(
                                        nsMode = nsMode, mountSdcard = mountSdcard, sdcardReadOnly = sdcardRo, mountStorage = mountStorage,
                                        dnsMode = if (dnsAuto) ChrootDnsMode.AUTO else ChrootDnsMode.CUSTOM,
                                        customDns = if (dnsAuto) emptyList() else dnsList, binds = binds
                                    ),
                                    bundles = bundles, extraPackages = extra,
                                    // a restored copy sits next to the others; switch to it in Where agents run
                                    activate = activate && !restore
                                )
                            )
                        }) { Text(if (activate) L.settings.connections.startUbuntu else if (restore) L.settings.connections.newCopy else L.common.install) } }
                    )
                    val last = panel == stages.lastIndex
                    Button(onClick = { if (last) review = true else panel++ },
                        enabled = problem == null && !checking && !adoptBusy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) { Text(if (last) L.settings.connections.reviewUbuntu else if (panel == 0 && !restore) L.settings.connections.fresh else stages[panel + 1], fontWeight = FontWeight.SemiBold, fontSize = 15.sp) }
                }
            }
        } }
    }
}

@Composable
private fun AdoptPanel(found: ChrootFound, busy: Boolean, error: String?, onAdopt: (String) -> Unit) {
    var user by rememberSaveable { mutableStateOf(found.legacyUser ?: "ubuntu") }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column {
            Text(L.settings.connections.adoptionWarning(found.path))
            Text(L.settings.chrootSetup.antigemWritesItsManifestAndSettings,
                fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(user, { user = it.trim().lowercase() }, label = { Text(L.common.user) }, singleLine = true,
                isError = !ChrootManager.isUserName(user), modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(10.dp))
            if (error != null) ChrootNote(error, MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { onAdopt(user) }, enabled = !busy && ChrootManager.isUserName(user),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(8.dp))
                }
                Text(if (busy) L.settings.chrootSetup.adopting else L.settings.chrootSetup.adopt, fontSize = 12.5.sp)
            }
        }
    }
}

@Composable
private fun InstallProgress(
    activate: Boolean,
    step: ChrootInstallStep?,
    progress: Float?,
    detail: String,
    done: Set<ChrootInstallStep>,
    error: String?,
    finished: Boolean,
    logs: List<String>
) {
    ChrootSection(
        when { finished -> L.settings.chrootSetup.ubuntuChrootIsReady; error != null -> L.settings.chrootSetup.installationStopped; else -> L.common.installing },
        if (finished && activate) L.settings.chrootSetup.theBridgeAndTheTerminalUse else if (finished) L.settings.connections.finish else null,
        if (finished) Icons.Filled.CheckCircle else if (error != null) Icons.Filled.Error else Icons.Outlined.Inventory2,
        tint = if (finished) AppColors.success else if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    ) {
        ChrootInstallStep.entries.forEach { s ->
            val isCurrent = s == step && !finished && error == null
            val isDone = s in done
            val failed = error != null && s == step
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp)) {
                Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                    when {
                        isDone -> Icon(Icons.Filled.CheckCircle, null, tint = AppColors.success, modifier = Modifier.size(18.dp))
                        failed -> Icon(Icons.Filled.Error, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        isCurrent -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        else -> Text("·", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(s.label, fontSize = 13.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isDone || isCurrent) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (isCurrent) {
                if (progress != null) LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(start = 30.dp, top = 2.dp, bottom = 2.dp))
                if (detail.isNotBlank()) Text(detail, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                    modifier = Modifier.padding(start = 30.dp))
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.error)
        }
    }
    ChrootSection(L.settings.chrootSetup.log, null) { ChrootLog(logs, !finished && error == null) }
}
