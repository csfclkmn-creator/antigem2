@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ai.antigem.ui.settings

import ai.antigem.data.clipboard.SafeClipboard
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.adb.AdbConnectManager
import ai.antigem.data.androiddev.AndroidDevManager
import ai.antigem.data.androiddev.AndroidDevManager.Component
import ai.antigem.data.androiddev.AndroidDevManager.Framework
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.components.mergedIntoRow
import kotlinx.coroutines.delay
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

/**
 * Settings → Android Development: installs what is needed to build Android apps on the phone (Kotlin / Java /
 * Compose, Flutter, React Native) in the proot-distro Ubuntu container, part by part or per framework, builds a
 * hello world to check it, and installs the skill that teaches agents to use it. Agent-neutral: every agent uses
 * the same `adev` command in the terminal.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AndroidDevScreen(
    cardBg: Color,
    cardBorder: BorderStroke,
    onOpenTerminalSetup: () -> Unit,
    onOpenAdbConnect: () -> Unit,
    onOpenPlugins: () -> Unit
) {
    val context = LocalContext.current
    if (setupForeground()) LaunchedEffect(Unit) {
        AndroidDevManager.init(context)
        AdbConnectManager.init(context)
        AndroidDevManager.refreshPage().join()
        // The terminal (or an agent) changes things while the user is away; keep the page live
        while (true) {
            delay(2000)
            if (!AndroidDevManager.state.value.busy) AndroidDevManager.refreshPage().join()
        }
    }
    val state by AndroidDevManager.state.collectAsState()
    val adb by AdbConnectManager.state.collectAsState()
    val busy = state.busy

    // Installs and first builds take minutes: keep the screen on while one runs (the manager also holds a wake lock)
    ai.antigem.ui.components.KeepScreenOn(LocalSettingsPresented.current && busy)

    val scroll = rememberScrollState()
    var confirm by remember(state.source, state.runtimePath, state.containerName, busy) { mutableStateOf<String?>(null) }
    if (LocalSettingsReady.current && busy) LaunchedEffect(state.runId) { scroll.scrollTo(0) }
    Column(
        Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = SettingsGap),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)
    ) {
        ai.antigem.ui.settings.search.searchDependency(!state.isError || busy || state.logTask != "files",
            "settings.androidDev.setupFiles", L.settings.androidDev.setupFiles) { it == "settings.setup.retryFiles" }
        ai.antigem.ui.settings.search.searchDependency(!state.isError || busy || state.logTask != "doctor",
            "settings.androidDev.checkTheTools", L.settings.androidDev.checkTheTools) { it == "settings.setup.retryCheck" }
        SetupOutput(
            SettingsSection.ANDROID_DEV.title, state.runId, busy, state.progress, state.log, state.message, state.isError,
            AndroidDevManager::clearMessage, state.stopping, AndroidDevManager::stop,
            state.batch.map { it.label }, state.batchIndex,
            hidden = state.outputHidden, setHidden = { AndroidDevManager.setOutputHidden(state.runId, it) },
            recovery = {
                when (state.logTask) {
                    "files" -> TextButton(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.setup.retryFiles),
                        onClick = AndroidDevManager::downloadSetupFiles) { Text(L.settings.setup.retryFiles) }
                    "doctor" -> TextButton(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.setup.retryCheck),
                        enabled = state.filesReady, onClick = AndroidDevManager::runDoctor) { Text(L.settings.setup.retryCheck) }
                    else -> { if (state.batch.isNotEmpty()) Hint(L.settings.setup.diagnostic) }
                }
            }
        )
        IntroCard(state)

        if (!state.ready) {
            SettingsStatus(SettingsState.Busy, L.common.checking)
            return@Column
        }
        if (!state.bootstrapInstalled) {
            ai.antigem.ui.settings.search.missingSearchItem(true)
            DevInfoCard(L.settings.androidDev.installTheTerminalFirst, cardBg, cardBorder) {
                Hint(L.settings.androidDev.theToolsInstallIntoAntigemsTerminal)
            }
            SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.Terminal, MaterialTheme.colorScheme.primary,
                SettingsSection.TERMINAL.title, onClick = onOpenTerminalSetup)))
            return@Column
        }

        ai.antigem.ui.settings.search.searchDependency(!state.chroot, "common.install", L.common.install) {
            it == "settings.setup.checkEnvironment"
        }
        if (state.chroot) {
            SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.setup.checkEnvironment, keywords = "ubuntu root status") {
                SettingsCardRow {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Hint(if (state.statusKnown) L.settings.setup.checkHint else L.settings.setup.unknown)
                        if (!state.filesReady && !state.statusKnown) Hint(L.settings.setup.downloadRequired)
                        TextButton(enabled = !busy, onClick = AndroidDevManager::checkEnvironment) {
                            Text(L.settings.setup.checkEnvironment)
                        }
                    }
                }
            }
        }
        val requestedRow = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
        ai.antigem.ui.settings.search.searchDependency(busy, "common.install", L.common.install) {
            it in listOf("settings.setup.review", "common.selectAll", "common.clear")
        }
        // Step 1: setup files, downloaded on demand (nothing of this ships in the app)
        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.setupFiles, hint = L.settings.androidDev.theSetupScriptAndroidSetupSh, keywords = "download scripts update source") {
            SetupStep(
                1, L.settings.androidDev.setupFiles,
                when {
                    state.filesUpdate != null -> L.common.update
                    state.filesVersion != null -> L.settings.shell.version(state.filesVersion)
                    else -> null
                },
                initiallyOpen = !state.filesReady && !state.busy,
                reveal = (state.isError && state.logTask == "files") || requestedRow in listOf("common.checkForUpdate", "settings.androidDev.getSetupFiles",
                    "settings.androidDev.downloadAgain", "settings.shell.repoLabel")
            ) {
                Hint(L.settings.androidDev.theSetupScriptAndroidSetupSh)
                if (state.previousSource) Hint(L.settings.setup.sourceChanged)
                SetupFiles(state.source, AndroidDevManager.DEFAULT_SOURCE, !busy && !state.checkingSource,
                    L.settings.androidDev.aForkOfTheAntigemPlugins,
                    Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.shell.repoLabel)) {
                    AndroidDevManager.setSource(it)
                    AndroidDevManager.checkForUpdate()
                }
                ai.antigem.ui.settings.search.searchDependency(state.filesReady, "settings.androidDev.setupFiles",
                    L.settings.androidDev.setupFiles) { it == "settings.androidDev.getSetupFiles" }
                ai.antigem.ui.settings.search.searchDependency(!state.filesReady || state.filesUpdate != null, "settings.androidDev.setupFiles",
                    L.settings.androidDev.setupFiles) { it == "settings.androidDev.downloadAgain" }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        state.filesVersion == null -> Button(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.getSetupFiles), enabled = !busy, onClick = AndroidDevManager::downloadSetupFiles) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.androidDev.getSetupFiles)
                        }
                        state.filesUpdate != null -> Button(enabled = !busy, onClick = AndroidDevManager::downloadSetupFiles) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.androidDev.updateToVFilesupdate(state.filesUpdate))
                        }
                        else -> OutlinedButton(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.downloadAgain), enabled = !busy, onClick = AndroidDevManager::downloadSetupFiles) { Text(L.settings.androidDev.downloadAgain) }
                    }
                    if (state.checkingSource) Hint(L.settings.setup.checkingSource)
                    if (!state.checkingSource) {
                        TextButton(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.common.checkForUpdate), enabled = !busy, onClick = AndroidDevManager::checkForUpdate) { Text(L.common.checkForUpdate) }
                    }
                }
            }
        }

        // Step 2: what to build → the parts it needs
        SearchableSetting(SettingsSection.ANDROID_DEV, L.common.install, keywords = "sdk kotlin flutter react native compose") {
            InstallStep(state)
        }

        // Check
        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.checkTheTools, hint = L.settings.androidDev.printsTheVersionOfEveryTool, keywords = "doctor health versions") {
            DevInfoCard(L.settings.androidDev.checkTheTools, cardBg, cardBorder) {
                Hint(L.settings.androidDev.printsTheVersionOfEveryTool)
                OutlinedButton(enabled = !busy && Component.CONTAINER in state.installed && state.filesReady, onClick = AndroidDevManager::runDoctor) {
                    Icon(Icons.Outlined.HealthAndSafety, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.common.check)
                }
                if (!state.filesReady) Hint(L.settings.setup.installFiles)
                DoctorResult(state.doctorAt, state.doctorPassed, state.doctorOutput)
            }
        }

        // Step 3: a hello world per framework proves the setup works
        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.buildATestApp, keywords = "hello world test apk") {
            SetupStep(3, L.settings.androidDev.buildATestApp, if (state.testApks.isNotEmpty()) L.settings.setup.built(state.testApks.size) else null, initiallyOpen = state.anyReady) {
                Hint(L.settings.androidDev.createsAHelloWorldAppIn(AndroidDevManager.PROJECTS_DIR))
                Framework.entries.forEach { f -> TestBuildRow(f, state, busy) }
            }
        }

        // Step 4: agents use it from the terminal, the same way whatever the agent
        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.useIt, keywords = "agents terminal guide") {
            SetupStep(4, L.settings.androidDev.useIt, null) {
                UseGuide(state)
            }
        }

        SettingsGroupLabel(L.settings.setup.manageOptional)
        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.androidDevelopmentSkillForAgents, hint = L.settings.androidDev.aSkillsOnlyPluginFromThe, keywords = "plugin skill install") {
            SkillCard(state, busy, cardBg, cardBorder)
        }
        SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.Extension, MaterialTheme.colorScheme.primary,
            L.common.plugins, onClick = onOpenPlugins)))

        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.installOnThisPhone, hint = L.settings.androidDev.theInstallButtonsAboveOpenAndroids, keywords = "adb apk device") {
            DevInfoCard(L.settings.androidDev.installOnThisPhone, cardBg, cardBorder, pill = if (adb.connectedDevice != null) L.settings.rea.connected to QuotaGreen else L.common.optional to MaterialTheme.colorScheme.primary) {
                Hint(L.settings.androidDev.theInstallButtonsAboveOpenAndroids)
                val device = adb.connectedDevice
                if (device != null) Mono(L.settings.shell.device(device.serial))
            }
        }
        SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.PhonelinkSetup, MaterialTheme.colorScheme.primary,
            SettingsSection.ADB_CONNECT.title, onClick = onOpenAdbConnect)))

        SearchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.setUpInTheTerminal, hint = L.settings.androidDev.preferTheTerminalTheseAreThe, keywords = "manual commands shell") {
            TerminalCard(state, cardBg, cardBorder)
        }

        RemoveCard(state, busy, cardBg, cardBorder) { confirm = it }
    }

    if (LocalSettingsPresented.current) confirm?.let { what ->
        val (title, text, action) = when (what) {
            "uninstall-flutter" -> Triple(L.settings.androidDev.removeFlutter, L.settings.androidDev.deletesFlutterAndItsPackageCache, { AndroidDevManager.uninstallFlutter() })
            "clean-cache" -> Triple(L.settings.androidDev.deleteGradlesCaches, L.settings.androidDev.freesTheSpaceGradlesDownloadsUse, { AndroidDevManager.cleanCache() })
            else -> Triple(
                L.settings.androidDev.removeTheAndroidTools,
                if (state.chroot) L.settings.androidDev.deletesTheAndroidSdkFlutterGradles
                else L.settings.androidDev.deletesTheAndroidSdkFlutterGradles2,
                { AndroidDevManager.uninstall() }
            )
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { action(); confirm = null }) { Text(L.common.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(L.common.cancel) } }
        )
    }
}

@Composable
private fun IntroCard(state: AndroidDevManager.State) {
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Android, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(L.settings.androidDev.buildAndroidAppsOnThisPhone, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                when {
                    !state.ready -> Unit
                    !state.statusKnown -> Pill(L.settings.adbConnect.notChecked, MaterialTheme.colorScheme.primary)
                    state.anyReady -> Pill(L.common.ready, QuotaGreen)
                    state.installed.isNotEmpty() -> Pill(L.common.partlySetUp, Amber)
                    else -> Pill(L.settings.androidDev.notSetUp, MaterialTheme.colorScheme.primary)
                }
            }
            Hint(L.settings.setup.devPurpose)
            if (state.ready) {
                Text(if (state.chroot) L.settings.setup.chroot else L.settings.setup.container,
                    fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Hint(L.settings.androidDev.fromSource(state.source))
                if (state.source != AndroidDevManager.DEFAULT_SOURCE) Hint(L.settings.setup.verifySource)
            }
            if (!state.anyReady) Hint(L.settings.androidDev.installOnlyWhatYouNeedKotlin)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstallStep(state: AndroidDevManager.State) {
    val busy = state.busy
    // What the user wants to build; starts with Kotlin / Java (everything needs it)
    val frameworks = rememberSetupChoices(Framework.KOTLIN)
    val extras = rememberSetupChoices<Component>()
    val wanted = (frameworks.flatMap { AndroidDevManager.componentsFor(it) } + extras).distinct()
    val plan = AndroidDevManager.plan(wanted)
    val readyCount = Framework.entries.count { state.ready(it) }

    var review by remember(plan, state.source, state.filesVersion, state.runtimePath, state.containerName, busy) { mutableStateOf(false) }
    if (review && LocalSettingsPresented.current) {
        InstallReview(state.source, if (state.chroot) L.settings.setup.chroot else L.settings.setup.container,
            plan.map { part ->
                val line = L.settings.shell.versionStatus(part.label, part.size)
                val reason = wanted.firstOrNull { part in it.needs }
                if (part in wanted || reason == null) line else line + "\n" + L.settings.setup.autoAdded(reason.label)
            }, !state.filesReady,
            total = ai.antigem.data.local.StorageSpace.format(plan.sumOf { ai.antigem.data.local.StorageSpace.parseSize(it.size) }),
            onCancel = { review = false },
            onInstall = {
                review = false
                val current = AndroidDevManager.state.value
                if (!current.busy && current.source == state.source && current.runtimePath == state.runtimePath &&
                    current.filesVersion == state.filesVersion && plan == AndroidDevManager.plan(wanted)) AndroidDevManager.installAll(plan)
            })
    }

    SetupStep(
        2, L.common.install,
        if (readyCount > 0) L.settings.androidDev.readycountOfEntriescountReady(readyCount, Framework.entries.size) else null,
        initiallyOpen = !state.anyReady,
        reveal = (state.isError && state.batch.isNotEmpty()) || ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row in
            listOf("settings.androidDev.whatWillYouBuild", "settings.androidDev.allPartsInstallRepairOrUpdate", "settings.setup.review")
    ) {
        Hint(L.settings.androidDev.pickWhatYouWantToBuild)
        val facts = listOfNotNull(
            state.containerName?.let { if (state.chroot) L.settings.androidDev.ubuntuChrootValue(it) else L.settings.androidDev.containerValue(it) },
            state.platforms.takeIf { it.isNotEmpty() }?.let { L.settings.androidDev.sdkPlatformsJointostring(it.joinToString()) },
            state.flutterVersion?.let { L.settings.androidDev.flutterValue(it) },
            state.nodeVersion?.let { L.settings.shell.nodeVersion(it) }
        )
        if (facts.isNotEmpty()) Mono(facts.joinToString("\n"))

        Text(L.settings.androidDev.whatWillYouBuild, Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.whatWillYouBuild), fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Framework.entries.forEach { f ->
            FrameworkRow(f, state, f in frameworks, busy) { on ->
                if (on) frameworks.add(f) else frameworks.remove(f)
            }
        }
        Text(L.settings.androidDev.extras, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
        listOf(Component.ADB, Component.NDK).forEach { c ->
            PartRow(c, state, checked = c in extras, busy = busy) { on -> if (on) extras.add(c) else extras.remove(c) }
        }

        if (!busy) {
            if (plan.isNotEmpty()) Hint(L.settings.androidDev.installsParts(plan.size, plan.joinToString(", ") { it.label }))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.setup.review),
                    enabled = plan.isNotEmpty() && (state.statusKnown || !state.filesReady), onClick = { review = true }) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(L.settings.setup.review)
                }
            }
            if (plan.isEmpty()) Hint(L.settings.androidDev.nothingToInstall)
            if (!state.filesReady) Hint(L.settings.androidDev.theSetupFilesAreDownloadedFirst)
            if (!state.statusKnown && state.filesReady) Hint(L.settings.setup.checkBeforeInstall)
        }

        var showParts by rememberSaveable { mutableStateOf(false) }
        TextButton(modifier = Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.allPartsInstallRepairOrUpdate), onClick = { showParts = !showParts }, contentPadding = PaddingValues(0.dp)) {
            Text(if (showParts) L.settings.androidDev.hideTheParts else L.settings.androidDev.allPartsInstallRepairOrUpdate, fontSize = 12.5.sp)
        }
        if (showParts) {
            Component.entries.forEach { c -> PartRow(c, state, checked = false, busy = busy, onCheck = null) }
        }
    }
}

@Composable
private fun FrameworkRow(f: Framework, state: AndroidDevManager.State, checked: Boolean, busy: Boolean, onCheck: (Boolean) -> Unit) {
    val ready = state.ready(f)
    val missing = AndroidDevManager.componentsFor(f).filter { it !in state.installed }
    Box {
        Row(Modifier.fillMaxWidth().clickable(enabled = !busy && !ready) { onCheck(!checked) }.semantics { if (!ready) { role = Role.Checkbox; toggleableState = ToggleableState(checked) } }.padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
            if (ready) Icon(Icons.Outlined.CheckCircle, L.common.ready, tint = QuotaGreen, modifier = Modifier.padding(12.dp).size(22.dp))
            else Checkbox(checked = checked, enabled = !busy, onCheckedChange = onCheck, modifier = Modifier.mergedIntoRow())
            Column(Modifier.weight(1f).padding(top = 10.dp, end = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(f.label, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
                Text(
                    if (ready) L.common.ready else L.settings.setup.needs(f.size, missing.joinToString(", ") { it.label }),
                    fontSize = 11.5.sp, color = if (ready) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
                Text(f.description, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
            }
        }
    }
}

/** One part: a checkbox when [onCheck] is set (extras), else install / reinstall only. */
@Composable
private fun PartRow(c: Component, state: AndroidDevManager.State, checked: Boolean, busy: Boolean, onCheck: ((Boolean) -> Unit)?) {
    val installed = c in state.installed
    val runtime = state.chroot && c == Component.CONTAINER
    val plan = AndroidDevManager.plan(listOf(c), reinstall = true)
    val action = when {
        !installed -> L.common.install
        c == Component.FLUTTER -> L.common.update
        else -> L.common.reinstall
    }
    SetupPart(c.label, c.description, if (runtime) L.settings.androidDev.thisPhonesRuntime else c.size,
        installed, state.installing == c, !busy && (state.statusKnown || !state.filesReady), checked, onCheck,
        action, plan.map { it.label }, state.source, state.chroot, state.filesReady,
        install = if (runtime) null else ({
            val current = AndroidDevManager.state.value
            if (!current.busy && current.source == state.source && current.runtimePath == state.runtimePath &&
                current.filesVersion == state.filesVersion && plan == AndroidDevManager.plan(listOf(c), reinstall = true)) {
                AndroidDevManager.install(c)
            }
        }))

}

@Composable
private fun TestBuildRow(f: Framework, state: AndroidDevManager.State, busy: Boolean) {
    val running = state.task == "test-${f.key}"
    val apk = state.testApks[f.key]
    val ready = state.ready(f)
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(f.label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    when {
                        running -> L.settings.androidDev.building
                        apk != null -> L.settings.setup.apkBuilt("~/${AndroidDevManager.PROJECTS_DIR}/hello-${f.key}")
                        !ready -> L.settings.androidDev.installItFirst
                        else -> "~/${AndroidDevManager.PROJECTS_DIR}/hello-${f.key}"
                    },
                    fontSize = 11.5.sp, color = if (apk != null && !running) QuotaGreen else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
            if (running) {
                CircularProgressIndicator(Modifier.padding(end = 12.dp).size(18.dp), strokeWidth = 2.dp)
            }
        }
        if (!running) SettingsActions(Modifier.fillMaxWidth(), Arrangement.End) {
            if (apk != null) TextButton(onClick = { AndroidDevManager.installApk(apk) }) { Text(L.common.install, fontSize = 12.5.sp) }
            TextButton(enabled = !busy && ready && state.filesReady, onClick = { AndroidDevManager.testBuild(f) }) { Text(if (apk != null) L.settings.androidDev.rebuild else L.settings.androidDev.build, fontSize = 12.5.sp) }
        }
    }
}

/** How agents (any agent) and the user build: the adev commands in the terminal. */
@Composable
private fun UseGuide(state: AndroidDevManager.State) {
    Hint(L.settings.androidDev.anyAgentThatCanRunTerminal)
    if (Component.LAUNCHER !in state.installed) Hint(L.settings.androidDev.installKotlinJavaAboveFirst)
    DevCopyLine(L.settings.androidDev.adevNewComposeProjectsDirMy(AndroidDevManager.PROJECTS_DIR), mono = true)
    DevCopyLine("cd ~/${AndroidDevManager.PROJECTS_DIR}/my-app && adev ./gradlew assembleDebug", mono = true)
    Hint(L.settings.androidDev.adevRunsACommandWithJava)
    Text(L.settings.androidDev.tryInChat, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    listOf(
        L.settings.androidDev.createAJetpackComposeAppCalled,
        L.settings.androidDev.makeAFlutterCounterAppIn,
        L.settings.androidDev.createAReactNativeAppIn
    ).forEach { DevCopyLine(it) }
}

@Composable
private fun SkillCard(state: AndroidDevManager.State, busy: Boolean, cardBg: Color, cardBorder: BorderStroke) {
    DevInfoCard(
        L.settings.androidDev.androidDevelopmentSkillForAgents, cardBg, cardBorder,
        pill = if (state.pluginInstalled) "v${state.pluginVersion ?: "?"}" to QuotaGreen else L.common.recommended to MaterialTheme.colorScheme.primary
    ) {
        Hint(L.settings.androidDev.aSkillsOnlyPluginFromThe)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = AndroidDevManager::installSkillPlugin) {
                Icon(Icons.Outlined.Extension, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (state.pluginInstalled) L.settings.androidDev.updateSkill else L.settings.androidDev.installSkill)
            }
        }
        if (state.pluginInstalled) {
            Hint(L.settings.androidDev.toGiveAnAgentTheSkill)
        }
    }
}

@Composable
private fun TerminalCard(state: AndroidDevManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val requested = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var open by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(requested == "settings.androidDev.setUpInTheTerminal")
    }
    val repo = runCatching { ai.antigem.ui.browser.PluginRepositories.parse(state.source) }.getOrNull()
    val raw = "https://raw.githubusercontent.com/${repo?.slug ?: "antigem/antigem_plugins"}/${repo?.ref?.ifBlank { "main" } ?: "main"}/android-dev/skills/android-dev/scripts"
    val s = "\$PREFIX/share/antigem-android/android-setup.sh"
    // In the Ubuntu chroot the script runs inside it, as root (AntiGem copies the files to /opt/antigem/share/antigem-android)
    val c = "sudo env ANTIGEM_RUNTIME=chroot bash /opt/antigem/share/antigem-android/android-setup.sh"
    val steps = if (state.chroot) listOf(
        L.settings.androidDev.n1TheSetupFilesAreIn to "$c help",
        L.settings.androidDev.n2KotlinJavaComposeBaseJava to "$c kotlin",
        L.settings.androidDev.n3FlutterWithReleaseBuildsAnd to "$c flutter flutter-release node ndk",
        L.settings.androidDev.n4CheckItAndBuildA to "$c doctor && $c test compose"
    ) else listOf(
        L.settings.androidDev.n1DownloadTheSetupFiles to
            "mkdir -p \$PREFIX/share/antigem-android && cd \$PREFIX/share/antigem-android && for f in files.json android-setup.sh adev adev-new; do curl -fsSLO $raw/\$f; done",
        L.settings.androidDev.n2SeeEveryStep to "bash $s help",
        L.settings.androidDev.n3KotlinJavaComposeContainerBase to "bash $s kotlin",
        L.settings.androidDev.n4FlutterWithReleaseBuildsAnd to "bash $s flutter flutter-release node ndk",
        L.settings.androidDev.n5CheckItAndBuildA to "bash $s doctor && bash $s test compose"
    )
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.settings.androidDev.setUpInTheTerminal, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) L.common.hide else L.common.show, fontSize = 12.5.sp) }
            }
            if (!open) {
                Hint(L.settings.androidDev.preferTheTerminalTheseAreThe)
                return@Column
            }
            steps.forEach { (label, command) ->
                Hint(label)
                DevCopyLine(command, mono = true)
            }
            Hint(L.settings.androidDev.eachStepCanBeRunAgain)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoveCard(state: AndroidDevManager.State, busy: Boolean, cardBg: Color, cardBorder: BorderStroke, onConfirm: (String) -> Unit) {
    val requested = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row == "settings.androidDev.freeSpaceRemove"
    if (state.installed.none { it == Component.SDK || it == Component.FLUTTER || it == Component.LAUNCHER }) {
        ai.antigem.ui.settings.search.missingSearchItem(requested && state.ready)
        return
    }
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(requested) }
    SettingsCardRow {
        Column(Modifier.searchableSetting(SettingsSection.ANDROID_DEV, L.settings.androidDev.freeSpaceRemove, keywords = "uninstall delete storage")
            .fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.settings.androidDev.freeSpaceRemove, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) L.common.hide else L.common.show, fontSize = 12.5.sp) }
            }
            if (!open) return@Column
            if (!state.filesReady) Hint(L.settings.setup.packageRequired)
            Hint(if (state.chroot) L.settings.androidDev.yourProjectsAreNeverDeletedThe
                else L.settings.androidDev.yourProjectsAreNeverDeletedThe2)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(enabled = !busy && state.filesReady, onClick = { onConfirm("clean-cache") }) { Text(L.settings.androidDev.cleanGradleCache) }
                if (Component.FLUTTER in state.installed) OutlinedButton(enabled = !busy && state.filesReady, onClick = { onConfirm("uninstall-flutter") }) { Text(L.settings.androidDev.removeFlutter2) }
                OutlinedButton(
                    enabled = !busy && state.filesReady,
                    onClick = { onConfirm("uninstall") },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(L.settings.androidDev.removeAll) }
            }
        }
    }
}

@Composable
private fun DevInfoCard(
    title: String,
    cardBg: Color,
    cardBorder: BorderStroke,
    pill: Pair<String, Color>? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                pill?.let { Pill(it.first, it.second) }
            }
            content()
        }
    }
}

@Composable
private fun DevCopyLine(text: String, mono: Boolean = false) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (mono) Mono(text) else Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        }
        IconButton(onClick = { SafeClipboard.copy(context, L.common.copy, text) }) { Icon(Icons.Outlined.ContentCopy, L.common.copy, Modifier.size(18.dp)) }
    }
}
