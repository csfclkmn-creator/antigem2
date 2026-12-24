package ai.antigem.ui.onboarding

import ai.antigem.ui.components.chatGlass
import ai.antigem.data.local.BootstrapSource
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalInstallerState
import ai.antigem.data.local.TermuxBootstrap
import ai.antigem.data.local.TermuxPackages
import ai.antigem.ui.settings.InstallationLog
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.AppToastHelper
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import ai.antigem.ui.components.rememberFilePickerLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What the Linux page shows now. */
private enum class LinuxPhase { UNSUPPORTED, PICK, PACKAGES, INSTALLING, DONE, ERROR }

/** The way to install picked on the Linux page. */
private enum class SourceKind { OFFICIAL, ZIP }

private const val SKIP_LINUX_PHRASE = "iwillinstallmyselflater"

/** Only a device that can install Linux asks for a deliberate opt-out. */
@Composable
private fun linuxSkipAction(unsupported: Boolean, onSkip: () -> Unit): () -> Unit {
    if (unsupported) return onSkip
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) {
        var typed by rememberSaveable { mutableStateOf("") }
        val copy = L.onboarding.linuxSetup
        AlertDialog(
            onDismissRequest = { open = false },
            icon = { Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(copy.skipTitle) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(copy.skipWarning)
                    Text(copy.skipInstructions)
                    Text(SKIP_LINUX_PHRASE, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = typed,
                        onValueChange = { typed = it },
                        label = { Text(copy.skipInput) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = typed == SKIP_LINUX_PHRASE,
                    onClick = {
                        if (open && typed == SKIP_LINUX_PHRASE) {
                            open = false
                            onSkip()
                        }
                    }
                ) { Text(copy.skipConfirm) }
            },
            dismissButton = { Button(onClick = { open = false }) { Text(copy.keepSetup) } }
        )
    }
    return { open = true }
}

private fun LocalInstallerState.isInstalling() =
    this is LocalInstallerState.Downloading || this is LocalInstallerState.Extracting ||
        this is LocalInstallerState.Configuring || this is LocalInstallerState.Verifying ||
        (this is LocalInstallerState.Packages && running)

/**
 * Install the official Termux base, choose packages, restore an archive or open Ubuntu setup.
 * Back waits during extraction and automatic commands. Ctrl+C in the terminal returns control to the user.
 *
 * [standalone]: shown on its own after the setup (someone who installed nothing yet), so the last button opens the
 * app instead of naming the next step.
 */
@Composable
internal fun LinuxSetupStep(
    authPreferences: AuthPreferences,
    standalone: Boolean,
    onDone: (FirstSetup.Linux) -> Unit,
    onServerOrPc: () -> Unit,
    onSkip: () -> Unit,
    onInstallingChange: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val installerState by LocalEnvironmentManager.installerState.collectAsState()
    val installerLogs by LocalEnvironmentManager.installerLogs.collectAsState()
    val unsupported = remember { LocalEnvironmentManager.isUnsupported32BitDevice() }

    // ready before this page opened (the setup was left after installing) or the Ubuntu chroot was just set up
    var readyAs by rememberSaveable {
        mutableStateOf(
            if (!unsupported && LocalEnvironmentManager.isInstalled(context)) {
                if (authPreferences.isChrootModeSync()) FirstSetup.Linux.CHROOT else FirstSetup.Linux.INSTALLED
            } else null
        )
    }
    LaunchedEffect(Unit) { LocalEnvironmentManager.resumeSetup(context) }
    var terminalOpen by rememberSaveable { mutableStateOf(false) }
    val installing = installerState.isInstalling()
    val packagesPending = installerState is LocalInstallerState.Packages
    val locked = installing || packagesPending
    LaunchedEffect(locked) { onInstallingChange(locked) }

    // the screen stays on while installing
    ai.antigem.ui.components.KeepScreenOn(installing)
    // Back hides the terminal dialog first. The running installation stays on screen.
    BackHandler(enabled = locked) {
        AppToastHelper.showToast(if (installing) L.onboarding.linuxSetup.installingWait else L.onboarding.linuxSetup.finishTools)
    }

    var source by rememberSaveable { mutableStateOf(SourceKind.OFFICIAL) }
    var zipUri by rememberSaveable { mutableStateOf<String?>(null) }
    var showChrootSetup by remember { mutableStateOf(false) }

    val zipPicker = rememberFilePickerLauncher(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            zipUri = uri.toString()
            source = SourceKind.ZIP
        }
    }

    fun installSelected() {
        val request = when (source) {
            SourceKind.OFFICIAL -> BootstrapSource.Official
            SourceKind.ZIP -> zipUri?.let { BootstrapSource.LocalZipUri(Uri.parse(it)) }
                ?: return zipPicker.launch("*/*")
        }
        LocalEnvironmentManager.launchInstall(context, authPreferences, request)
    }

    if (showChrootSetup) {
        ai.antigem.ui.settings.chroot.ChrootSetupDialog(
            onDismiss = { showChrootSetup = false },
            onDone = {
                showChrootSetup = false
                readyAs = FirstSetup.Linux.CHROOT
            }
        )
    }

    val state = installerState
    if (terminalOpen) PackageTerminal(state, authPreferences) { terminalOpen = false }
    val phase = when {
        unsupported -> LinuxPhase.UNSUPPORTED
        state is LocalInstallerState.Packages -> LinuxPhase.PACKAGES
        readyAs != null || state is LocalInstallerState.Success -> LinuxPhase.DONE
        installing -> LinuxPhase.INSTALLING
        state is LocalInstallerState.Error -> LinuxPhase.ERROR
        else -> LinuxPhase.PICK
    }
    val canSkip = phase == LinuxPhase.PICK || phase == LinuxPhase.ERROR
    val requestSkip: () -> Unit = if (canSkip) linuxSkipAction(unsupported, onSkip) else ({})
    BackHandler(enabled = standalone && canSkip && !unsupported, onBack = requestSkip)
    // a short "done" buzz the moment the install finishes
    OnBecameTrue(phase == LinuxPhase.DONE) { confirmHaptic(view) }

    AnimatedContent(
        targetState = phase,
        transitionSpec = {
            (fadeIn(tween(320, delayMillis = 80)) + scaleIn(initialScale = 0.97f, animationSpec = tween(360, easing = EnterEasing))) togetherWith
                (fadeOut(tween(160)) + scaleOut(targetScale = 1.02f, animationSpec = tween(200)))
        },
        label = "linuxPhase"
    ) { shown ->
        when (shown) {
            LinuxPhase.UNSUPPORTED -> UnsupportedPage(onServerOrPc = onServerOrPc, onSkip = onSkip)

            LinuxPhase.PICK -> SetupPage(
                icon = Icons.Outlined.Terminal,
                title = L.settings.fullScreenLocalToolsInstaller.setUpYourLinuxEnvironment,
                subtitle = L.settings.fullScreenLocalToolsInstaller.antigemRunsItsTerminalIdeAnd,
                bottom = {
                    SetupPrimaryButton(
                        text = when (source) {
                            SourceKind.OFFICIAL -> L.onboarding.linuxSetup.installSize(LocalEnvironmentManager.BOOTSTRAP_SIZE_LABEL)
                            SourceKind.ZIP -> if (zipUri != null) L.settings.fullScreenLocalToolsInstaller.installFromZip
                            else L.settings.fullScreenLocalToolsInstaller.chooseAZipFile
                        },
                        icon = Icons.Default.Download,
                        onClick = { installSelected() }
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SetupTextButton(L.onboarding.linuxSetup.useServerOrPc, onServerOrPc, Modifier.weight(1f))
                        SetupTextButton(L.settings.fullScreenLocalToolsInstaller.skipForNow, requestSkip, Modifier.weight(1f))
                    }
                }
            ) {
                SourcePicker(
                    selected = source,
                    zipName = zipUri?.substringAfterLast('/'),
                    onSelect = { source = it },
                    onPickZip = { zipPicker.launch("*/*") },
                    onOpenChroot = { showChrootSetup = true }
                )
                Spacer(Modifier.height(16.dp))
                DeviceInfoLine()
            }

            LinuxPhase.PACKAGES -> if (state is LocalInstallerState.Packages) {
                PackageSetupPage(state, authPreferences, { terminalOpen = true })
            }

            LinuxPhase.INSTALLING -> SetupPage(
                icon = Icons.Outlined.Terminal,
                title = L.settings.fullScreenLocalToolsInstaller.installing,
                subtitle = L.onboarding.linuxSetup.installingSubtitle,
                bottom = null
            ) {
                InstallSteps(state, done = false)
                if (installerLogs.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    InstallationLog(installerLogs, 0L, installing)
                }
            }

            LinuxPhase.DONE -> {
                val chroot = readyAs == FirstSetup.Linux.CHROOT && authPreferences.isChrootModeSync()
                SetupPage(
                    icon = null,
                    hero = { AnimatedCheckMark(size = 96.dp, color = AppColors.success) },
                    title = L.onboarding.linuxSetup.installedTitle,
                    subtitle = if (chroot) L.onboarding.linuxSetup.chrootReady else L.onboarding.linuxSetup.installedSubtitle,
                    bottom = {
                        SetupPrimaryButton(
                            text = if (standalone) L.settings.fullScreenLocalToolsInstaller.continueToAntigem else L.onboarding.linuxSetup.nextAgents,
                            icon = Icons.AutoMirrored.Filled.ArrowForward,
                            onClick = { onDone(if (chroot) FirstSetup.Linux.CHROOT else FirstSetup.Linux.INSTALLED) }
                        )
                    }
                ) {
                    if (!chroot) InstallSteps(state, done = true)
                    if (!chroot && TermuxPackages.terminal.value != null) {
                        Spacer(Modifier.height(12.dp))
                        SetupTextButton(L.settings.rea.showTerminal, { terminalOpen = true }, icon = Icons.Outlined.Terminal)
                    }
                    (state as? LocalInstallerState.Success)?.totalDiskUsageFormatted?.takeIf { it.isNotBlank() }?.let { used ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            L.onboarding.linuxSetup.usesSpace(used),
                            fontSize = 12.5.sp,
                            color = AppColors.textSecondary,
                            modifier = Modifier.staggerIn(3)
                        )
                    }
                }
            }

            LinuxPhase.ERROR -> {
                SetupPage(
                    icon = Icons.Outlined.ErrorOutline,
                    tint = AppColors.danger,
                    title = L.settings.fullScreenLocalToolsInstaller.setupDidntFinish,
                    subtitle = L.settings.fullScreenLocalToolsInstaller.youCanTryAgainOrInstall,
                    bottom = {
                        SetupPrimaryButton(L.common.tryAgain, { installSelected() }, icon = Icons.Default.Refresh)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SetupTextButton(L.settings.fullScreenLocalToolsInstaller.changeSource, { LocalEnvironmentManager.resetState() }, Modifier.weight(1f))
                            SetupTextButton(L.settings.fullScreenLocalToolsInstaller.skipForNow, requestSkip, Modifier.weight(1f))
                        }
                    }
                ) {
                    SetupCard(tint = AppColors.danger) {
                        Text(
                            (state as? LocalInstallerState.Error)?.errorMessage.orEmpty(),
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = AppColors.onBackground,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                    if (installerLogs.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        InstallationLog(installerLogs, 0L, installing)
                    }
                }
            }
        }
    }
}

/** 32-bit phone: nothing can be installed; the app still works with a server or a PC. */
@Composable
private fun UnsupportedPage(onServerOrPc: () -> Unit, onSkip: () -> Unit) {
    val abis = remember { android.os.Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty() }
    SetupPage(
        icon = Icons.Outlined.Memory,
        tint = AppColors.warning,
        title = L.onboarding.linuxSetup.unsupportedTitle,
        subtitle = L.onboarding.linuxSetup.unsupportedText,
        bottom = {
            SetupPrimaryButton(L.onboarding.linuxSetup.useServerOrPc, onServerOrPc, icon = Icons.Outlined.Dns)
            SetupTextButton(L.settings.fullScreenLocalToolsInstaller.skipForNow, onSkip)
        }
    ) {
        SetupCard(Modifier.staggerIn(2)) {
            Text(L.settings.fullScreenLocalToolsInstaller.youCanStillUseAntigem, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.onBackground)
            Spacer(Modifier.height(10.dp))
            listOf(
                Icons.Outlined.Dns to L.onboarding.linuxSetup.unsupportedServer,
                Icons.Outlined.Computer to L.onboarding.linuxSetup.unsupportedPc
            ).forEach { (icon, text) ->
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(text, fontSize = 13.5.sp, lineHeight = 19.sp, color = AppColors.textSecondary)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(abis, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AppColors.textSecondary.copy(alpha = 0.7f), textAlign = TextAlign.Center)
    }
}

/**
 * Server mode or Connect to PC, picked here and set up right after the setup (Settings opens on that page). On a
 * 32-bit phone it also says plainly that there is no other way, and offers to uninstall.
 */
@Composable
internal fun ServerOrPcStep(
    unsupported: Boolean,
    onChoose: (FirstSetup.Linux) -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    var choice by rememberSaveable { mutableStateOf<FirstSetup.Linux?>(null) }
    val requestSkip = linuxSkipAction(unsupported, onSkip)
    SetupPage(
        icon = Icons.Outlined.Dns,
        title = L.onboarding.linuxSetup.serverTitle,
        subtitle = L.onboarding.linuxSetup.serverSubtitle,
        bottom = {
            SetupPrimaryButton(
                text = when (choice) {
                    FirstSetup.Linux.SERVER -> L.agents.setupUi.continueWithValue(L.onboarding.linuxSetup.serverModeTitle)
                    FirstSetup.Linux.PC -> L.agents.setupUi.continueWithValue(L.settings.dialog.connectToPc)
                    else -> L.onboarding.linuxSetup.pickOne
                },
                enabled = choice != null,
                onClick = { choice?.let(onChoose) }
            )
            SetupTextButton(L.settings.fullScreenLocalToolsInstaller.skipForNow, requestSkip)
        }
    ) {
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ChoiceCard(
                icon = Icons.Outlined.Dns,
                title = L.onboarding.linuxSetup.serverModeTitle,
                tag = null,
                description = L.onboarding.linuxSetup.serverModeText,
                selected = choice == FirstSetup.Linux.SERVER,
                onClick = { choice = FirstSetup.Linux.SERVER },
                modifier = Modifier.staggerIn(2)
            )
            ChoiceCard(
                icon = Icons.Outlined.Computer,
                title = L.settings.dialog.connectToPc,
                tag = null,
                description = L.onboarding.linuxSetup.pcText,
                selected = choice == FirstSetup.Linux.PC,
                onClick = { choice = FirstSetup.Linux.PC },
                modifier = Modifier.staggerIn(3)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            L.onboarding.linuxSetup.serverNext,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            textAlign = TextAlign.Center,
            color = AppColors.textSecondary,
            modifier = Modifier.staggerIn(4)
        )
        if (unsupported) {
            Spacer(Modifier.height(18.dp))
            SetupCard(Modifier.staggerIn(5), tint = AppColors.warning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = AppColors.warning, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(L.onboarding.linuxSetup.noServerTitle, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.onBackground)
                }
                Spacer(Modifier.height(8.dp))
                Text(L.onboarding.linuxSetup.noServerText, fontSize = 13.sp, lineHeight = 19.sp, color = AppColors.onBackground.copy(alpha = 0.85f))
                Spacer(Modifier.height(12.dp))
                SetupTextButton(
                    text = L.onboarding.linuxSetup.uninstall,
                    icon = Icons.Outlined.DeleteForever,
                    destructive = true,
                    onClick = {
                        val pkg = Uri.parse("package:${context.packageName}")
                        runCatching { context.startActivity(Intent(Intent.ACTION_DELETE, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            .onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                    }
                )
            }
        }
    }
}

/**
 * The Linux step on its own, after the setup: for someone who has not installed the Linux environment yet (and did
 * not skip it on purpose). [onFinished] with how it ended; Back (when not installing) only hides it for now.
 */
@Composable
fun LinuxInstallScreen(authPreferences: AuthPreferences, onFinished: (FirstSetup.Linux) -> Unit, onLater: () -> Unit) {
    val unsupported = remember { LocalEnvironmentManager.isUnsupported32BitDevice() }
    var serverPage by rememberSaveable { mutableStateOf(false) }
    var installing by remember { mutableStateOf(false) }
    BackHandler(enabled = !installing) { if (serverPage) serverPage = false else onLater() }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), Color.Transparent, Color.Transparent)))
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            AnimatedContent(
                targetState = serverPage,
                transitionSpec = {
                    val dir = if (targetState) 1 else -1
                    (slideInHorizontally(tween(360, easing = EnterEasing)) { dir * it / 3 } + fadeIn(tween(300, delayMillis = 60))) togetherWith
                        (slideOutHorizontally(tween(240, easing = ExitEasing)) { -dir * it / 3 } + fadeOut(tween(180)))
                },
                label = "linuxStandalone"
            ) { server ->
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(12.dp))
                    if (server) {
                        ServerOrPcStep(unsupported = unsupported, onChoose = onFinished, onSkip = { onFinished(FirstSetup.Linux.SKIPPED) })
                    } else {
                        LinuxSetupStep(
                            authPreferences = authPreferences,
                            standalone = true,
                            onDone = onFinished,
                            onServerOrPc = { serverPage = true },
                            onSkip = { onFinished(FirstSetup.Linux.SKIPPED) },
                            onInstallingChange = { installing = it }
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ pieces

@Composable
private fun SourcePicker(
    selected: SourceKind,
    zipName: String?,
    onSelect: (SourceKind) -> Unit,
    onPickZip: () -> Unit,
    onOpenChroot: () -> Unit
) {
    // the other ways stay folded unless one of them is picked
    var others by rememberSaveable { mutableStateOf(selected != SourceKind.OFFICIAL) }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ChoiceCard(
            icon = Icons.Outlined.CloudDownload,
            title = L.onboarding.packages.official,
            tag = L.onboarding.linuxSetup.recommendedTag(LocalEnvironmentManager.BOOTSTRAP_SIZE_LABEL),
            description = L.onboarding.packages.source,
            selected = selected == SourceKind.OFFICIAL,
            onClick = { onSelect(SourceKind.OFFICIAL) },
            modifier = Modifier.staggerIn(2)
        ) {
            val uriHandler = LocalUriHandler.current
            AnimatedVisibility(visible = selected == SourceKind.OFFICIAL) {
                SetupTextButton(
                    L.onboarding.packages.releases,
                    { runCatching { uriHandler.openUri(TermuxBootstrap.RELEASES) } },
                    Modifier.padding(top = 12.dp).fillMaxWidth(), Icons.Outlined.OpenInNew
                )
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .setupGlass(24)
                .heightIn(min = 48.dp)
                .semantics { stateDescription = if (others) L.components.a11y.expanded else L.components.a11y.collapsed }
                .clickable(role = Role.Button) { others = !others }
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .staggerIn(3),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                L.onboarding.linuxSetup.otherWays,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            Icon(if (others) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        AnimatedVisibility(visible = others, enter = expandVertically(tween(280, easing = EnterEasing)) + fadeIn(), exit = shrinkVertically(tween(200)) + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChoiceCard(
                    icon = Icons.Outlined.Storage,
                    title = L.common.ubuntuChrootRoot,
                    tag = L.onboarding.linuxSetup.rootedTag,
                    description = L.settings.fullScreenLocalToolsInstaller.aRealUbuntuInsteadOfAntigems,
                    selected = false,
                    onClick = onOpenChroot,
                    choice = false
                )
                ChoiceCard(
                    icon = Icons.Outlined.FolderOpen,
                    title = L.settings.fullScreenLocalToolsInstaller.fromAZipFile,
                    tag = null,
                    description = L.settings.fullScreenLocalToolsInstaller.aBootstrapBackupOrCustomRootfs,
                    selected = selected == SourceKind.ZIP,
                    onClick = { onSelect(SourceKind.ZIP) }
                ) {
                    AnimatedVisibility(visible = selected == SourceKind.ZIP) {
                        Column(Modifier.padding(top = 12.dp)) {
                            SetupTextButton(
                                text = if (zipName != null) L.settings.fullScreenLocalToolsInstaller.chooseAnotherFile
                                    else L.settings.fullScreenLocalToolsInstaller.chooseFile,
                                onClick = onPickZip
                            )
                            if (zipName != null) {
                                Text(
                                    zipName,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = AppColors.success,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A card to pick (a radio button for TalkBack), or with [choice] false one that opens something (a button). */
@Composable
private fun ChoiceCard(
    icon: ImageVector,
    title: String,
    tag: String?,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    choice: Boolean = true,
    extra: @Composable ColumnScope.() -> Unit = {}
) {
    val accent = MaterialTheme.colorScheme.primary
    val borderColor by animateColorAsState(if (selected) accent else AppColors.border.copy(alpha = 0.6f), label = "choiceBorder")
    val isSelected = selected
    Surface(
        onClick = onClick,
        shape = SetupShape,
        color = if (selected) accent.copy(alpha = .08f) else Color.Transparent,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier.fillMaxWidth().chatGlass(SetupShape).semantics {
            if (choice) {
                this.selected = isSelected
                role = Role.RadioButton
            } else role = Role.Button
        }
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                RowIcon(icon, if (selected) accent else AppColors.textSecondary, size = 40)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = AppColors.onBackground)
                    if (tag != null) Text(tag, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = if (selected) accent else AppColors.textSecondary)
                    Spacer(Modifier.height(4.dp))
                    Text(description, fontSize = 13.sp, lineHeight = 18.sp, color = AppColors.textSecondary)
                }
                if (choice) {
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .then(if (selected) Modifier.background(accent) else Modifier.border(1.5.dp, AppColors.border, CircleShape)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                    }
                }
            }
            extra()
        }
    }
}

/** Download → Unpack → Configure → Verify: the active step shows its progress; [done] ticks all four. */
@Composable
private fun InstallSteps(state: LocalInstallerState, done: Boolean) {
    val active = when {
        done -> 4
        state is LocalInstallerState.Downloading -> 0
        state is LocalInstallerState.Extracting -> 1
        state is LocalInstallerState.Configuring -> 2
        state is LocalInstallerState.Verifying -> 3
        else -> 0
    }
    val titles = listOf(
        L.common.download,
        L.settings.fullScreenLocalToolsInstaller.unpackFiles,
        L.settings.fullScreenLocalToolsInstaller.configureShell,
        L.settings.fullScreenLocalToolsInstaller.verify
    )
    SetupCard(Modifier.staggerIn(2), tint = if (done) AppColors.success else null) {
        titles.forEachIndexed { i, title ->
            StepRow(index = i, title = title, done = i < active, current = i == active, last = i == titles.lastIndex) {
                when (state) {
                    is LocalInstallerState.Downloading -> {
                        if (state.totalBytes > 0) StepProgress(state.progressFraction)
                        else LinearProgressIndicator(Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                            Text(
                                if (state.totalBytes > 0) "${LocalEnvironmentManager.formatFileSize(state.bytesDownloaded)} / ${LocalEnvironmentManager.formatFileSize(state.totalBytes)}"
                                else state.currentPackageName,
                                fontSize = 12.sp,
                                color = AppColors.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(state.speedText, fontSize = 12.sp, color = AppColors.textSecondary)
                        }
                    }
                    is LocalInstallerState.Extracting -> {
                        StepProgress(state.progressFraction)
                        StepDetail(state.currentFileName, mono = true)
                    }
                    is LocalInstallerState.Configuring -> {
                        StepProgress(state.progressFraction)
                        StepDetail(state.stepDescription)
                    }
                    is LocalInstallerState.Verifying -> StepDetail(L.settings.fullScreenLocalToolsInstaller.runningTestname(state.testName), mono = true)
                    else -> {}
                }
            }
        }
    }
}

@Composable
internal fun StepRow(index: Int, title: String, done: Boolean, current: Boolean, last: Boolean, detail: @Composable ColumnScope.() -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val dot by animateColorAsState(
        when {
            done -> AppColors.success
            current -> accent
            else -> AppColors.fill
        },
        tween(300),
        label = "stepDot"
    )
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // the check / spinner / number: the step's title says its state instead
            Box(Modifier.size(26.dp).clearAndSetSemantics { }.clip(CircleShape).background(dot), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = if (done) 2 else if (current) 1 else 0,
                    transitionSpec = { scaleIn(initialScale = 0.4f, animationSpec = tween(260, easing = EnterEasing)) + fadeIn() togetherWith fadeOut(tween(100)) },
                    label = "stepMark"
                ) { mark ->
                    when (mark) {
                        2 -> Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                        1 -> CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                        else -> Text("${index + 1}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppColors.textSecondary)
                    }
                }
            }
            if (!last) {
                Box(
                    Modifier.width(2.dp).weight(1f).padding(vertical = 3.dp)
                        .background(if (done) AppColors.success.copy(alpha = 0.6f) else AppColors.border.copy(alpha = 0.6f))
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(top = 3.dp, bottom = if (last) 0.dp else 18.dp)) {
            Text(
                title,
                fontSize = 14.5.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                color = if (done || current) AppColors.onBackground else AppColors.textSecondary,
                modifier = Modifier.semantics {
                    stateDescription = when {
                        done -> L.common.done
                        current -> L.settings.fullScreenLocalToolsInstaller.stepInProgress
                        else -> L.settings.fullScreenLocalToolsInstaller.stepNotStarted
                    }
                }
            )
            if (current) {
                Spacer(Modifier.height(8.dp))
                detail()
            }
        }
    }
}

@Composable
private fun StepProgress(fraction: Float) {
    val animated by animateFloatAsState(fraction, animationSpec = tween(300, easing = LinearEasing), label = "stepProgress")
    Row(verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator(
            progress = { animated },
            modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = AppColors.fill,
            drawStopIndicator = {}
        )
        Spacer(Modifier.width(10.dp))
        // the bar says it
        Text("${(fraction * 100).toInt()}%", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun StepDetail(text: String, mono: Boolean = false) {
    Text(
        text,
        fontSize = 12.sp,
        fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default,
        color = AppColors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@Composable
private fun DeviceInfoLine() {
    val hw = remember { LocalEnvironmentManager.getDeviceHardwareInfo() }
    val va = when (hw.vaBits) {
        48 -> L.settings.fullScreenLocalToolsInstaller.n48BitAddressSpace to AppColors.success
        39 -> L.settings.fullScreenLocalToolsInstaller.n39BitAddressSpace to AppColors.warning
        else -> null
    }
    val atomics = when (hw.hasAtomics) {
        true -> L.settings.fullScreenLocalToolsInstaller.lseAtomics to AppColors.success
        false -> L.settings.fullScreenLocalToolsInstaller.noLseAtomics to AppColors.danger
        else -> null
    }
    Row(Modifier.fillMaxWidth().staggerIn(4), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Memory, contentDescription = null, tint = AppColors.textSecondary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(6.dp))
        Text(hw.arch, fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = AppColors.textSecondary)
        listOfNotNull(va, atomics).forEach { (label, color) ->
            Text("  ·  ", fontSize = 12.sp, color = AppColors.textSecondary, modifier = Modifier.clearAndSetSemantics { })
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(5.dp))
            Text(label, fontSize = 12.sp, color = AppColors.textSecondary)
        }
    }
}
