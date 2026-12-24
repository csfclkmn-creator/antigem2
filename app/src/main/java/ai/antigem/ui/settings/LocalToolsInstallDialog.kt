package ai.antigem.ui.settings

import ai.antigem.data.local.BootstrapSource
import ai.antigem.data.local.LocalEnvironmentManager as Environment
import ai.antigem.data.local.LocalInstallerState
import ai.antigem.data.local.TermuxPackages
import ai.antigem.ui.onboarding.PackageSetupPage
import ai.antigem.ui.onboarding.PackageTerminal
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.settings.chroot.ChrootRadioRow
import ai.antigem.ui.settings.chroot.ChrootSetupDialog
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch

/** Manager-owned installation. The view only keeps a choice, picker and disclosures. */
@Composable
fun LocalToolsInstallDialog(
    authPreferences: AuthPreferences,
    onOpenTerminal: () -> Unit = {},
    fromSettings: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val state by Environment.installerState.collectAsState()
    val logs by Environment.installerLogs.collectAsState()
    val previous = Environment.retrySource.takeUnless { state is LocalInstallerState.Idle }
    var source by rememberSaveable { mutableIntStateOf(when (previous) {
        is BootstrapSource.LocalZipUri -> 2
        else -> 0
    }) }
    var archive by rememberSaveable { mutableStateOf((previous as? BootstrapSource.LocalZipUri)?.uri) }
    var ubuntu by rememberSaveable { mutableStateOf(false) }
    var clean by remember { mutableStateOf(false) }
    var details by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { Environment.resumeSetup(context) }
    var terminalOpen by rememberSaveable { mutableStateOf(false) }
    val packages = state as? LocalInstallerState.Packages
    val running = packages?.running == true || state is LocalInstallerState.Downloading || state is LocalInstallerState.Extracting ||
        state is LocalInstallerState.Configuring || state is LocalInstallerState.Verifying
    val locked = state is LocalInstallerState.Downloading || state is LocalInstallerState.Extracting
    val unsupported = remember { Environment.isUnsupported32BitDevice() }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.GetContent()) { result ->
        if (result != null) {
            archive = result
            source = 2
            if (state is LocalInstallerState.Error) Environment.resetState()
        }
    }
    fun start(selection: BootstrapSource? = null) {
        val request = selection ?: when (source) {
            0 -> BootstrapSource.Official
            else -> archive?.let { BootstrapSource.LocalZipUri(it) } ?: return picker.launch("*/*")
        }
        if (running) return
        Environment.launchInstall(context.applicationContext, authPreferences, request)
    }
    ai.antigem.ui.components.KeepScreenOn(running)
    if (packages != null) {
        Dialog(onDismissRequest = {
            if (packages.error != null) Environment.changePackages(packages, packages.selected)
            else onDismiss()
        }, properties = DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false
        )) {
            Surface(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    PackageSetupPage(packages, authPreferences, { terminalOpen = true }, onRunInBackground = onDismiss)
                }
            }
        }
        if (terminalOpen) PackageTerminal(state, authPreferences) { terminalOpen = false }
        return
    }
    if (ubuntu) {
        ChrootSetupDialog(onDismiss = { ubuntu = false }, activate = !fromSettings) {
            ubuntu = false
            if (!fromSettings) ai.antigem.data.local.chroot.ChrootManager.scope.launch {
                ai.antigem.data.local.LocalServerManager.stopServerCompletely()
                ai.antigem.data.local.LocalTerminalManager.closeAll()
                ai.antigem.data.local.LocalServerManager.startServer(context, forceRestart = true)
            }
            onDismiss()
        }
        return
    }
    if (clean) {
        ai.antigem.ui.settings.components.SettingsRemoval(L.settings.localToolsInstall.clearAll, L.settings.connections.clean,
            cancel = { clean = false }, remove = {
                clean = false
                Environment.launchReset(context.applicationContext) {
                    ai.antigem.data.local.chroot.ChrootManager.scope.launch { authPreferences.setLocalToolsInstalled(false) }
                }
                onDismiss()
            })
        return
    }
    Dialog(onDismissRequest = { if (!locked) onDismiss() }) {
        Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(when (state) {
                    LocalInstallerState.Idle -> L.settings.connections.choose
                    is LocalInstallerState.Error -> L.settings.localToolsInstall.installationError
                    is LocalInstallerState.Success -> L.settings.localToolsInstall.localToolsReady
                    else -> L.settings.localToolsInstall.settingUpLocalTools
                }, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontWeight = FontWeight.Medium)
                when (val current = state) {
                    LocalInstallerState.Idle -> {
                        if (unsupported) Text(L.settings.connections.invalidArch, color = MaterialTheme.colorScheme.error)
                        Column(Modifier.selectableGroup()) {
                            ChrootRadioRow(L.onboarding.packages.official,
                                L.onboarding.packages.download(Environment.BOOTSTRAP_SIZE_LABEL), source == 0, !unsupported) { source = 0 }
                            ChrootRadioRow(L.settings.localToolsInstall.localZipArchive,
                                L.settings.localToolsInstall.pickAnExistingBootstrapZipFile, source == 2) { source = 2 }
                        }
                        if (source == 2) TextButton(onClick = { picker.launch("*/*") }) {
                            Text(if (archive == null) L.settings.localToolsInstall.browseSelectZipFile else L.settings.localToolsInstall.changeSelectedZip)
                        }
                        TextButton(onClick = { ubuntu = true }) {
                            Icon(Icons.Outlined.Storage, null, Modifier.size(24.dp))
                            Text(L.common.ubuntuChrootRoot, Modifier.padding(start = 16.dp))
                        }
                        Text(L.settings.localToolsInstall.aRealUbuntuForRootedPhones)
                    }
                    is LocalInstallerState.Success -> {
                        Text(current.message)
                        Text(L.settings.localToolsInstall.installedAtPrefixpath(current.prefixPath))
                        Text(L.settings.localToolsInstall.diskSpaceTotaldiskusageformatted(current.totalDiskUsageFormatted))
                    }
                    is LocalInstallerState.Error -> Text(current.errorMessage, color = MaterialTheme.colorScheme.error)
                    else -> LocalProgress(current)
                }
                if (source == 2) archive?.let { Text(L.settings.localToolsInstall.selectedValue(it.lastPathSegment.orEmpty())) }
                TextButton(onClick = { details = !details }) { Text(L.settings.connections.details) }
                if (details) LocalDetails(source)
                if (state !is LocalInstallerState.Idle && logs.isNotEmpty()) InstallationLog(logs, 0L, running)
                when (val current = state) {
                    LocalInstallerState.Idle -> {
                        if (authPreferences.isChrootModeSync()) Text(L.settings.connections.localSwitch, color = MaterialTheme.colorScheme.error)
                        Button(onClick = { start() }, enabled = source != 0 || !unsupported) {
                            Text(when (source) {
                                0 -> L.onboarding.linuxSetup.installSize(Environment.BOOTSTRAP_SIZE_LABEL)
                                else -> if (archive == null) L.settings.localToolsInstall.chooseZip else L.settings.localToolsInstall.installLocalZip
                            })
                        }
                        TextButton(onClick = onDismiss) { Text(L.common.cancel) }
                    }
                    is LocalInstallerState.Success -> {
                        if (TermuxPackages.terminal.value != null) TextButton(onClick = { terminalOpen = true }) {
                            Text(L.settings.rea.showTerminal)
                        }
                        Button(onClick = onDismiss) { Text(L.common.done) }
                        TextButton(onClick = { onDismiss(); onOpenTerminal() }) { Text(L.common.terminal) }
                    }
                    is LocalInstallerState.Error -> {
                        if (previous != null && current.canRetry) Button(onClick = { start(previous) }) { Text(L.common.retry) }
                        TextButton(onClick = { picker.launch("*/*") }) { Text(L.settings.localToolsInstall.changeSelectedZip) }
                        TextButton(onClick = Environment::resetState) { Text(L.settings.localToolsInstall.changeSource) }
                        TextButton(onClick = { clean = true }) { Text(L.settings.localToolsInstall.clearAll, color = MaterialTheme.colorScheme.error) }
                        TextButton(onClick = onDismiss) { Text(L.common.close) }
                    }
                    else -> TextButton(onClick = onDismiss) { Text(L.settings.localToolsInstall.runInBackground) }
                }
            }
        }
    }
    if (terminalOpen) PackageTerminal(state, authPreferences) { terminalOpen = false }
}

@Composable
private fun LocalProgress(state: LocalInstallerState) {
    val steps = listOf(L.settings.localToolsInstall.step1DownloadingImporting,
        L.settings.localToolsInstall.step2UnzippingExtracting, L.settings.localToolsInstall.step3ConfiguringShellPermissions,
        L.settings.localToolsInstall.step4VerifyingLocalEnvironment)
    val (stage, progress, detail) = when (state) {
        is LocalInstallerState.Downloading -> Triple(0, state.progressFraction,
            L.settings.connections.progress((state.progressFraction * 100).toInt(), Environment.formatFileSize(state.bytesDownloaded),
                Environment.formatFileSize(state.totalBytes)) + " " + state.speedText)
        is LocalInstallerState.Extracting -> Triple(1, state.progressFraction, state.currentFileName)
        is LocalInstallerState.Configuring -> Triple(2, state.progressFraction, state.stepDescription)
        is LocalInstallerState.Verifying -> Triple(3, null, state.testName)
        else -> return
    }
    Text(steps[stage], Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    Text(detail)
}

@Composable
private fun LocalDetails(source: Int) {
    val hardware = remember { Environment.getDeviceHardwareInfo() }
    Text(L.settings.shell.address(L.settings.localToolsInstall.architecture, hardware.arch))
    Text(L.settings.shell.address(L.settings.localToolsInstall.addressSpace, hardware.vaBits?.let { L.settings.connections.bits(it) } ?: L.settings.connections.unknown))
    Text(L.settings.shell.address(L.settings.localToolsInstall.atomics, when (hardware.hasAtomics) {
        true -> L.settings.localToolsInstall.supported
        false -> L.settings.localToolsInstall.none
        null -> L.settings.connections.unknown
    }))
    Text(Environment.getInstallPath(LocalContext.current))
    Text(if (source == 0) L.onboarding.packages.source else L.settings.localToolsInstall.localZipArchive)
}
