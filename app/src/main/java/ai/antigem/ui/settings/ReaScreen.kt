@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.*
import ai.antigem.ui.components.bouncyVerticalScroll
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.Close
import ai.antigem.data.clipboard.SafeClipboard
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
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
import ai.antigem.data.rea.ReaManager
import ai.antigem.data.rea.ReaManager.Component
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.components.mergedIntoRow
import kotlinx.coroutines.delay
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

/**
 * Settings → REA: sets up REA (reverse engineering for agents) in a proot-distro Ubuntu container, part by part,
 * and its tool groups. REA works with any agent: it is connected in each agent's own MCP settings with the REA
 * preset ([ReaServerDialog]). Manual command examples remain available for other agents.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaScreen(
    cardBg: Color,
    cardBorder: BorderStroke,
    agentLinks: @Composable () -> Unit,
    onOpenGroups: () -> Unit,
    onOpenTerminalSetup: () -> Unit,
    onOpenAdbConnect: () -> Unit,
    onOpenPlugins: () -> Unit
) {
    val context = LocalContext.current
    if (setupForeground()) LaunchedEffect(Unit) {
        ReaManager.init(context)
        AdbConnectManager.init(context)
        ReaManager.refreshPage().join()
        // The terminal and other screens change things while the user is away; keep the page live
        while (true) {
            delay(2000)
            if (!ReaManager.state.value.busy) ReaManager.refreshPage().join()
        }
    }
    val state by ReaManager.state.collectAsState()
    val adb by AdbConnectManager.state.collectAsState()
    val busy = state.busy

    // Installs take minutes: keep the screen on while one runs (the manager also holds a wake lock)
    ai.antigem.ui.components.KeepScreenOn(LocalSettingsPresented.current && busy)

    val scroll = rememberScrollState()
    var confirm by remember(state.source, state.runtimePath, state.containerName, busy) { mutableStateOf<String?>(null) }
    val terminal by ReaManager.terminal.collectAsState()
    val terminalShown by ReaManager.terminalShown.collectAsState()
    val session = terminal?.takeIf { state.terminalRun == state.runId &&
        ai.antigem.data.rea.ReaSetupTerminal.matchesRuntime(it) }
    if (LocalSettingsReady.current && busy) LaunchedEffect(state.runId) { scroll.scrollTo(0) }
    Column(
        Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = SettingsGap),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)
    ) {
        ai.antigem.ui.settings.search.searchDependency(!state.isError || busy || state.logTask != "files",
            "settings.rea.setupFiles", L.settings.rea.setupFiles) { it == "settings.setup.retryFiles" }
        ai.antigem.ui.settings.search.searchDependency(!state.isError || busy || state.logTask != "doctor",
            "settings.rea.checkItWorks", L.settings.rea.checkItWorks) { it == "settings.setup.retryCheck" }
        SetupOutput(
            SettingsSection.REA.title, state.runId, busy, state.progress, state.log, state.message, state.isError,
            ReaManager::clearMessage, state.stopping, ReaManager::stop,
            state.batch.map { it.label }, state.batchIndex,
            hidden = state.outputHidden, setHidden = { ReaManager.setOutputHidden(state.runId, it) },
            recovery = {
                when (state.logTask) {
                    "files" -> TextButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.setup.retryFiles),
                        onClick = ReaManager::downloadSetupFiles) { Text(L.settings.setup.retryFiles) }
                    "doctor" -> TextButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.setup.retryCheck),
                        enabled = state.filesReady, onClick = ReaManager::runDoctor) { Text(L.settings.setup.retryCheck) }
                    else -> { if (state.batch.isNotEmpty()) Hint(L.settings.setup.diagnostic) }
                }
            },
            showTerminal = if (session == null) null else ({ ReaManager.showTerminal(true) })
        )
        ReaIntroCard(state)

        if (!state.ready) {
            SettingsStatus(SettingsState.Busy, L.common.checking)
            return@Column
        }
        if (!state.bootstrapInstalled) {
            ai.antigem.ui.settings.search.missingSearchItem(true)
            InfoCard(L.settings.rea.installTheTerminalFirst, cardBg, cardBorder) {
                Hint(L.settings.rea.reaInstallsIntoAntigemsTerminalInstall)
            }
            SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.Terminal, MaterialTheme.colorScheme.primary,
                SettingsSection.TERMINAL.title, onClick = onOpenTerminalSetup)))
            return@Column
        }

        ai.antigem.ui.settings.search.searchDependency(!state.chroot, "common.install", L.common.install) {
            it == "settings.setup.checkEnvironment"
        }
        if (state.chroot) {
            SearchableSetting(SettingsSection.REA, L.settings.setup.checkEnvironment, keywords = "ubuntu root status") {
                SettingsCardRow {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Hint(if (state.statusKnown) L.settings.setup.checkHint else L.settings.setup.unknown)
                        if (!state.filesReady && !state.statusKnown) Hint(L.settings.setup.downloadRequired)
                        TextButton(enabled = !busy, onClick = ReaManager::checkEnvironment) {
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
        // Step 1: setup files, downloaded on demand (nothing of REA ships in the app)
        SearchableSetting(SettingsSection.REA, L.settings.rea.setupFiles, hint = L.settings.rea.reasSetupScriptsReaSetupSh, keywords = "download scripts update source") {
            SetupStep(
                1, L.settings.rea.setupFiles,
                when {
                    state.filesUpdate != null -> L.common.update
                    state.filesVersion != null -> L.settings.shell.version(state.filesVersion)
                    else -> null
                },
                initiallyOpen = !state.filesReady && !state.busy,
                reveal = (state.isError && state.logTask == "files") || requestedRow in listOf("common.checkForUpdate", "settings.rea.getSetupFiles",
                    "settings.rea.downloadAgain", "settings.shell.repoLabel")
            ) {
                Hint(L.settings.rea.reasSetupScriptsReaSetupSh)
                if (state.previousSource) Hint(L.settings.setup.sourceChanged)
                SetupFiles(state.source, ReaManager.DEFAULT_SOURCE, !busy && !state.checkingSource,
                    L.settings.rea.aForkOfTheAntigemPlugins,
                    Modifier.searchableSetting(SettingsSection.REA, L.settings.shell.repoLabel)) {
                    ReaManager.setSource(it)
                    ReaManager.checkForUpdate()
                }
                ai.antigem.ui.settings.search.searchDependency(state.filesReady, "settings.rea.setupFiles",
                    L.settings.rea.setupFiles) { it == "settings.rea.getSetupFiles" }
                ai.antigem.ui.settings.search.searchDependency(!state.filesReady || state.filesUpdate != null, "settings.rea.setupFiles",
                    L.settings.rea.setupFiles) { it == "settings.rea.downloadAgain" }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        state.filesVersion == null -> Button(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.rea.getSetupFiles), enabled = !busy, onClick = ReaManager::downloadSetupFiles) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.rea.getSetupFiles)
                        }
                        state.filesUpdate != null -> Button(enabled = !busy, onClick = ReaManager::downloadSetupFiles) {
                            Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.rea.updateToVFilesupdate(state.filesUpdate))
                        }
                        else -> OutlinedButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.rea.downloadAgain), enabled = !busy, onClick = ReaManager::downloadSetupFiles) { Text(L.settings.rea.downloadAgain) }
                    }
                    if (state.checkingSource) Hint(L.settings.setup.checkingSource)
                    if (!state.checkingSource) {
                        TextButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.common.checkForUpdate), enabled = !busy, onClick = ReaManager::checkForUpdate) { Text(L.common.checkForUpdate) }
                    }
                }
            }
        }

        // Step 2: the parts, installed one by one or several at once
        SearchableSetting(SettingsSection.REA, L.common.install, keywords = "jadx apktool ubuntu components") {
            InstallStep(state)
        }

        // Step 3: health check
        SearchableSetting(SettingsSection.REA, L.settings.rea.checkItWorks, hint = L.settings.rea.runsReaDoctorInUbuntuIt, keywords = "doctor health test") {
            SetupStep(3, L.settings.rea.checkItWorks, null, reveal = state.task == "doctor" || requestedRow == "settings.rea.runHealthCheck") {
                Hint(L.settings.rea.runsReaDoctorInUbuntuIt)
                OutlinedButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.rea.runHealthCheck), enabled = !busy && state.usable && state.filesReady, onClick = ReaManager::runDoctor) {
                    Icon(Icons.Outlined.HealthAndSafety, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(L.settings.rea.runHealthCheck)
                }
                if (!state.filesReady) Hint(L.settings.setup.installFiles)
                DoctorResult(state.doctorAt, state.doctorPassed, state.doctorLog)
                Text(L.settings.rea.tryInChat, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                listOf(
                    L.settings.rea.useReaToFindTheApk,
                    L.settings.rea.withReaIsComExampleApp,
                    L.settings.rea.decompileTheMainactivityOfComExample
                ).forEach { CopyLine(it) }
            }
        }

        // Step 4: connecting it to an agent happens in that agent's MCP settings, the same way for every agent
        SearchableSetting(SettingsSection.REA, L.settings.rea.connectReaToYourAgent, keywords = "mcp server claude codex") {
            SetupStep(4, L.settings.rea.connectReaToYourAgent, null) {
                ConnectGuide(state)
            }
        }

        if (ai.antigem.data.preferences.AuthPreferences.currentRemoteMode) {
            SettingsCardRow { SettingsGroupLabel(L.settings.rea.serverModeIsOnAgentsStart) }
        }
        agentLinks()

        // Step 5: which tools agents see
        SearchableSetting(SettingsSection.REA, L.settings.rea.toolGroups, hint = L.settings.rea.reaHasOver200ToolsTool, keywords = "tools filter") {
            SetupStep(
                5, L.settings.rea.toolGroups,
                if (state.groups.isNotEmpty()) L.settings.shell.groups(state.groups.size) else null,
                reveal = state.task == "tools" || requestedRow == "settings.rea.refreshToolList"
            ) {
                Hint(L.settings.rea.reaHasOver200ToolsTool)
                if (state.groups.isNotEmpty()) {
                    val grouped = state.allToolNames.size - state.ungrouped.size
                    Mono(
                        L.settings.rea.groupscountGroupsGroupedOf(state.groups.size, grouped, state.allToolNames.size, (if (state.ungrouped.isNotEmpty()) L.settings.rea.ungroupedcountToolsInNoGroup(state.ungrouped.size) else ""), (state.toolsServer?.let { L.settings.rea.toolListFromValue(it) } ?: L.settings.rea.toolListInstallReaToRead))
                    )
                } else {
                    Hint(L.settings.rea.theDefaultGroupsComeWithThe)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.rea.refreshToolList), enabled = !busy && state.usable && state.filesReady, onClick = ReaManager::refreshTools) { Text(L.settings.rea.refreshToolList) }
                }
            }
        }

        SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.Category, MaterialTheme.colorScheme.primary,
            L.settings.rea.editToolGroups, onClick = onOpenGroups)))

        SettingsGroupLabel(L.settings.setup.manageOptional)
        SearchableSetting(SettingsSection.REA, L.settings.rea.reaSkillForAgentsOptional, hint = L.settings.rea.aSkillsOnlyPluginFromThe, keywords = "plugin skill install") {
            SkillPluginCard(state, busy, cardBg, cardBorder)
        }
        SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.Extension, MaterialTheme.colorScheme.primary,
            L.common.plugins, onClick = onOpenPlugins)))

        // Optional: adb to this phone, for REA's device tools
        SearchableSetting(SettingsSection.REA, L.settings.rea.phoneAccessOptional, hint = L.settings.rea.reasPhoneToolsInstalledAppsPulling, keywords = "adb device") {
            InfoCard(L.settings.rea.phoneAccessOptional, cardBg, cardBorder, pill = if (adb.connectedDevice != null) L.settings.rea.connected to QuotaGreen else L.common.optional to MaterialTheme.colorScheme.primary) {
                Hint(L.settings.rea.reasPhoneToolsInstalledAppsPulling)
                val device = adb.connectedDevice
                if (device != null) Mono(L.settings.shell.device(device.serial))
            }
        }
        SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.PhonelinkSetup, MaterialTheme.colorScheme.primary,
            SettingsSection.ADB_CONNECT.title, onClick = onOpenAdbConnect)))

        SearchableSetting(SettingsSection.REA, L.settings.rea.websitesOptional, hint = L.settings.rea.letAgentsAnalyzeWebsitesOpenIn, keywords = "browser web devtools") {
            WebsitesCard(state, cardBg, cardBorder)
        }

        SearchableSetting(SettingsSection.REA, L.settings.rea.setUpInTheTerminal, hint = L.settings.rea.preferTheTerminalOrSettingUp, keywords = "manual commands shell") {
            ManualSetupCard(state, cardBg, cardBorder)
        }

        RemoveCard(state, busy, cardBg, cardBorder) { confirm = it }
    }

    if (LocalSettingsPresented.current) confirm?.let { what ->
        val (title, text, action) = when (what) {
            "uninstall" -> Triple(
                L.settings.rea.removeRea,
                L.settings.rea.removesReaTheJadxAndApktool((if (state.chroot) L.settings.rea.javaNodeJsAndYourTool else L.settings.rea.theUbuntuContainerJavaNodeJs)),
                { ReaManager.uninstallRea() }
            )
            else -> Triple(
                L.settings.rea.deleteTheUbuntuContainer,
                L.settings.rea.deletesTheWholeContainerProotDistro(ReaManager.CONTAINER),
                { ReaManager.removeContainer() }
            )
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = { action(); confirm = null }) { Text(if (what == "uninstall") L.common.remove else L.common.delete, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(L.common.cancel) } }
        )
    }

    if (LocalSettingsReady.current && session != null && terminalShown) {
        ReaTerminalDialog(session, state, onDismiss = { ReaManager.showTerminal(false) })
    }
}

@Composable
private fun ReaIntroCard(state: ReaManager.State) {
    val context = LocalContext.current
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.BugReport, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(L.settings.rea.reverseEngineeringWithRea, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                when {
                    !state.ready -> Unit
                    !state.statusKnown -> Pill(L.settings.adbConnect.notChecked, MaterialTheme.colorScheme.primary)
                    state.usable && state.requiredDone -> Pill(L.common.ready, QuotaGreen)
                    state.installed.isNotEmpty() -> Pill(L.common.partlySetUp, Amber)
                    else -> Pill(L.settings.rea.notSetUp, MaterialTheme.colorScheme.primary)
                }
            }
            Hint(L.settings.setup.reaPurpose)
            if (state.ready) {
                Text(if (state.chroot) L.settings.setup.chroot else L.settings.setup.container,
                    fontWeight = FontWeight.Medium, fontSize = 14.sp)
                Hint(L.settings.rea.fromSource(state.source))
                if (state.source != ReaManager.DEFAULT_SOURCE) Hint(L.settings.setup.verifySource)
            }
            Hint(if (state.usable && state.requiredDone) L.settings.setup.reaReady else L.settings.rea.installOnlyThePartsYouNeed)
            TextButton(onClick = { openReaUrl(context, ReaManager.REA_HOMEPAGE) }, contentPadding = PaddingValues(0.dp)) {
                Text(L.settings.rea.aboutReaGithubComMorlutoRea, fontSize = 12.5.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InstallStep(state: ReaManager.State) {
    val busy = state.busy
    val installedCount = state.installed.size
    val total = Component.entries.size
    // What the user ticked; starts with what APK analysis needs plus the native tools
    val selected = rememberSetupChoices<Component>()
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.ready, state.installed) {
        if (!initialized && state.ready) {
            selected.clear()
            selected.addAll(Component.entries.filter { (it.required || it == Component.NATIVE) && it !in state.installed })
            initialized = true
        } else {
            selected.removeAll { it in state.installed }
        }
    }
    val plan = ReaManager.plan(selected.toList())

    var review by remember(plan, state.source, state.filesVersion, state.runtimePath, state.containerName, busy) { mutableStateOf(false) }
    if (review && LocalSettingsPresented.current) {
        InstallReview(state.source, if (state.chroot) L.settings.setup.chroot else L.settings.setup.container,
            plan.map { part ->
                val line = L.settings.shell.versionStatus(part.label, part.size)
                val reason = selected.firstOrNull { part in it.needs } ?: Component.REA.takeIf { part == Component.LAUNCHER && it in selected }
                if (part in selected || reason == null) line else line + "\n" + L.settings.setup.autoAdded(reason.label)
            }, !state.filesReady,
            total = ai.antigem.data.local.StorageSpace.format(plan.sumOf { ai.antigem.data.local.StorageSpace.parseSize(it.size) }),
            onCancel = { review = false },
            onInstall = {
                review = false
                val current = ReaManager.state.value
                if (!current.busy && current.source == state.source && current.runtimePath == state.runtimePath &&
                    current.filesVersion == state.filesVersion && plan == ReaManager.plan(selected.toList())) ReaManager.installAll(plan)
            })
    }

    SetupStep(
        2, L.common.install,
        when {
            state.requiredDone -> L.settings.shell.installedCount(installedCount, total)
            installedCount > 0 -> L.settings.shell.installedCount(installedCount, total)
            else -> null
        },
        initiallyOpen = !state.requiredDone,
        reveal = (state.isError && state.batch.isNotEmpty()) || ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row in
            listOf("settings.setup.parts", "common.selectAll", "common.clear", "settings.setup.review")
    ) {
        Hint(L.settings.rea.pickThePartsYouNeedAnd)
        val facts = listOfNotNull(
            state.containerName?.let { if (state.chroot) L.settings.rea.ubuntuChrootValue(it) else L.settings.rea.containerValue(it) },
            state.nodeVersion?.let { L.settings.shell.nodeVersion(it) },
            state.reaVersion?.let { L.settings.shell.reaVersion(it) }
        )
        if (facts.isNotEmpty()) Mono(facts.joinToString("\n"))

        var parts by rememberSaveable { mutableStateOf(false) }
        TextButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.setup.parts),
            onClick = { parts = !parts }) {
            Text(L.settings.setup.parts, Modifier.weight(1f))
            Text(if (parts) L.common.hide else L.common.show)
        }
        if (parts) {
            Text(L.settings.rea.neededForApkAnalysis, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Component.entries.filter { it.required }.forEach { c -> ComponentRow(c, state, c in selected, busy) { on -> if (on) selected.add(c) else selected.remove(c) } }
            Text(L.common.optional, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            Component.entries.filter { !it.required }.forEach { c -> ComponentRow(c, state, c in selected, busy) { on -> if (on) selected.add(c) else selected.remove(c) } }

        }
        if (!busy) {
            if (plan.isNotEmpty()) {
                val extra = plan.filter { it !in selected }
                Hint(
                    if (extra.isNotEmpty()) L.settings.rea.installsCountPartsPartsExtraAdded(plan.size, plan.joinToString(", ") { it.label }, extra.joinToString(", ") { it.label })
                    else L.settings.rea.installsCountPartsParts(plan.size, plan.joinToString(", ") { it.label })
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Button(modifier = Modifier.searchableSetting(SettingsSection.REA, L.settings.setup.review),
                    enabled = plan.isNotEmpty() && (state.statusKnown || !state.filesReady), onClick = { review = true }) {
                    Icon(Icons.Outlined.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text(L.settings.setup.review)
                }
                TextButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.common.selectAll), onClick = {
                    selected.clear(); selected.addAll(Component.entries.filter { it !in state.installed })
                }) { Text(L.common.selectAll) }
                TextButton(modifier = Modifier.searchableSetting(SettingsSection.REA, L.common.clear), onClick = { selected.clear() }) { Text(L.common.clear) }
            }
            if (plan.isEmpty()) Hint(L.settings.rea.nothingToInstall)
            if (!state.filesReady) Hint(L.settings.rea.theSetupFilesAreDownloadedFirst)
            if (!state.statusKnown && state.filesReady) Hint(L.settings.setup.checkBeforeInstall)
        }
    }
}

@Composable
private fun ComponentRow(c: Component, state: ReaManager.State, checked: Boolean, busy: Boolean, onCheck: (Boolean) -> Unit) {
    val installed = c in state.installed
    val runtime = state.chroot && c == Component.CONTAINER
    val plan = ReaManager.plan(listOf(c), reinstall = true)
    val action = when {
        !installed -> L.common.install
        c == Component.REA -> L.common.update
        else -> L.common.reinstall
    }
    SetupPart(c.label, c.description, if (runtime) L.settings.rea.thisPhonesRuntime else c.size,
        installed, state.installing == c, !busy && (state.statusKnown || !state.filesReady), checked, onCheck,
        action, plan.map { it.label }, state.source, state.chroot, state.filesReady,
        install = if (runtime) null else ({
            val current = ReaManager.state.value
            if (!current.busy && current.source == state.source && current.runtimePath == state.runtimePath &&
                current.filesVersion == state.filesVersion && plan == ReaManager.plan(listOf(c), reinstall = true)) {
                ReaManager.install(c)
            }
        }))

}

/** Where REA is connected (each agent's own MCP settings), what the two ways of offering its tools cost, and the plain command. */
@Composable
private fun ConnectGuide(state: ReaManager.State) {
    val onDemand = state.serverTokens(ReaManager.Mode.ON_DEMAND, listOf("all"), emptyList(), false)
    val directDefault = state.serverTokens(ReaManager.Mode.DIRECT, state.defaultSelection.ifEmpty { listOf("all") }, emptyList(), false)
    val directAll = state.serverTokens(ReaManager.Mode.DIRECT, listOf("all"), emptyList(), false)
    Hint(L.settings.rea.reaIsNotTiedToAn)
    Mono(L.settings.rea.antigravityMcpServersReaClaudeCode)
    if (!state.usable) Hint(L.settings.rea.installReaAndTheMcpLauncher)
    Text(L.settings.rea.thePresetAsksHowTheAgent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Text(
        onDemand?.let { L.settings.rea.onDemandRecommendedTheAgentGets(formatTokens(it)) } ?: L.settings.rea.sizeUnknownUntilReaIsInstalled,
        fontSize = 12.sp
    )
    Text(
        L.settings.rea.directlyEveryAllowedToolIsA((directDefault?.let { L.settings.rea.formattokensTokensForTheDefaultGroups(formatTokens(it)) } ?: L.settings.rea.sizeUnknownUntilReaIsInstalled), (directAll?.let { L.settings.rea.formattokensForAllOfRea(formatTokens(it)) } ?: "")),
        fontSize = 12.sp
    )
    Hint(L.settings.rea.itAlsoAsksWhichToolGroups)
    Text(L.settings.rea.anotherAgentOrByHand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    Hint(L.settings.rea.addAStdioLocalCommandMcp)
    CopyLine(ReaManager.LAUNCHER, mono = true)
    CopyLine("REA_MODE=lazy\nREA_GROUPS=all", mono = true)
}

@Composable
private fun SkillPluginCard(
    state: ReaManager.State,
    busy: Boolean,
    cardBg: Color,
    cardBorder: BorderStroke
) {
    InfoCard(
        L.settings.rea.reaSkillForAgentsOptional, cardBg, cardBorder,
        pill = if (state.pluginInstalled) L.settings.shell.version(state.pluginVersion ?: L.claude.settings.unknown) to QuotaGreen else L.common.optional to MaterialTheme.colorScheme.primary
    ) {
        Hint(L.settings.rea.aSkillsOnlyPluginFromThe)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !busy, onClick = ReaManager::installSkillPlugin) {
                Icon(Icons.Outlined.Extension, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text(if (state.pluginInstalled) L.settings.rea.updateSkill else L.settings.rea.installSkill)
            }
        }
        if (state.pluginInstalled) {
            Hint(L.settings.rea.toGiveAnAgentTheSkill)
        }
    }
}

/**
 * Website analysis: REA's website tools on the browser's tabs. One switch adds the "web" tool group (and tells agents to
 * analyze with REA first); the other runs the loopback DevTools bridge REA connects to, with a warning that any app on
 * the phone can reach it while it is on.
 */
@Composable
private fun WebsitesCard(state: ReaManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val context = LocalContext.current
    val bridge by ai.antigem.data.rea.ReaWebBridge.state.collectAsState()
    InfoCard(
        L.settings.rea.websitesOptional, cardBg, cardBorder,
        pill = if (bridge.reaOn) L.common.listening to Amber else null
    ) {
        Hint(L.settings.rea.letAgentsAnalyzeWebsitesOpenIn)
        SearchableSetting(SettingsSection.REA, L.settings.rea.websiteAnalysis, hint = L.settings.rea.addsTheWebsitesToolGroupAnd, keywords = "web tools browser") {
            SwitchRow(
                L.settings.rea.websiteAnalysis,
                L.settings.rea.addsTheWebsitesToolGroupAnd,
                state.webEnabled, enabled = state.ready
            ) { ReaManager.setWebEnabled(it) }
        }
        ai.antigem.ui.settings.search.searchDependency(!state.webEnabled, "settings.rea.websiteAnalysis",
            L.settings.rea.websiteAnalysis) { it == "settings.setup.browserConnection" }
        if (!state.webEnabled) return@InfoCard
        if (!state.usable) Hint(L.settings.rea.installReaAndTheMcpLauncher)
        Hint(L.settings.rea.reaServersYouAlreadyAddedOnly)

        SearchableSetting(SettingsSection.REA, L.settings.setup.browserConnection, keywords = "browser port devtools") {
            SettingsSwitch(L.settings.setup.browserConnection, bridge.reaOn, { ReaManager.setBrowserConnection(context, it) },
                hint = L.settings.rea.opensEndpointSoReaCanReach)
        }
        Hint(L.settings.rea.browserConnectionPortPort(bridge.port))
        Surface(shape = RoundedCornerShape(10.dp), color = Amber.copy(alpha = 0.12f)) {
            Text(
                L.settings.rea.whileThisIsOnAnyApp,
                fontSize = 12.sp, color = Amber, modifier = Modifier.padding(10.dp)
            )
        }
        bridge.error?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
        if (bridge.reaOn) {
            bridge.reaEndpoint?.let { CopyLine(it, mono = true) }
            Mono(
                L.settings.rea.reaConnectionsOpen(bridge.connections, bridge.requests, (bridge.lastActivity?.let { L.settings.rea.lastValue(it) } ?: ""))
            )
        }
        Text(L.settings.rea.tryInChat, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        listOf(
            L.settings.setup.websiteExample,
            L.settings.rea.withReaCheckTheOpenBrowser,
            L.settings.rea.useReaToFindWhichFrameworks
        ).forEach { CopyLine(it) }
    }
}

@Composable
private fun SwitchRow(title: String, text: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }
            .semantics { role = Role.Switch; toggleableState = ToggleableState(checked) }
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            Text(text, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange, modifier = Modifier.mergedIntoRow())
    }
}

@Composable
private fun ManualSetupCard(state: ReaManager.State, cardBg: Color, cardBorder: BorderStroke) {
    val requested = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
    var open by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(requested == "settings.rea.setUpInTheTerminal")
    }
    val repo = runCatching { ai.antigem.ui.browser.PluginRepositories.parse(state.source) }.getOrNull()
    val raw = "https://raw.githubusercontent.com/${repo?.slug ?: "antigem/antigem_plugins"}/${repo?.ref?.ifBlank { "main" } ?: "main"}/rea/skills/rea/scripts"
    // In the Ubuntu chroot the scripts run inside it, as root (AntiGem copies the files to /opt/antigem/share/antigem-rea)
    val chrootSetup = "sudo env ANTIGEM_RUNTIME=chroot bash /opt/antigem/share/antigem-rea/rea-setup.sh"
    val steps = if (state.chroot) listOf(
        L.settings.rea.n1TheSetupFilesAreIn to "$chrootSetup help",
        L.settings.rea.n2InstallWhatApkAnalysisNeeds to "$chrootSetup android",
        L.settings.rea.n3OptionalExtrasAdbAndFastboot to "$chrootSetup adb hermes debug firmware",
        L.settings.rea.n4CheckIt to L.settings.rea.reaMcpDoctor,
        L.settings.rea.n5ConnectItToAnAgent to
            "${ReaManager.CHROOT_LAUNCHER}   REA_MODE=lazy  REA_GROUPS=all",
        L.settings.rea.n6RunReasToolsByHand to "rea-shell"
    ) else listOf(
        L.settings.rea.n1DownloadTheSetupFiles to
            "mkdir -p \$PREFIX/share/antigem-rea && cd \$PREFIX/share/antigem-rea && for f in files.json rea-setup.sh rea-mcp rea-shell rea-filter.mjs groups.default.json; do curl -fsSLO $raw/\$f; done",
        L.settings.rea.n2SeeEveryStep to "bash \$PREFIX/share/antigem-rea/rea-setup.sh help",
        L.settings.rea.n3InstallWhatApkAnalysisNeeds to
            "bash \$PREFIX/share/antigem-rea/rea-setup.sh android",
        L.settings.rea.n4OptionalExtras to "bash \$PREFIX/share/antigem-rea/rea-setup.sh adb hermes debug firmware",
        L.settings.rea.n5CheckIt to L.settings.rea.reaMcpDoctor,
        L.settings.rea.n6ConnectItToAnAgent to
            "${ReaManager.LAUNCHER}   REA_MODE=lazy  REA_GROUPS=all",
        L.settings.rea.n7RunReasToolsByHand to "rea-shell"
    )
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.settings.rea.setUpInTheTerminal, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) L.common.hide else L.common.show, fontSize = 12.5.sp) }
            }
            if (!open) {
                Hint(L.settings.rea.preferTheTerminalOrSettingUp)
                return@Column
            }
            steps.forEach { (label, command) ->
                Hint(label)
                CopyLine(command, mono = true)
            }
            Hint(L.settings.rea.eachStepCanBeRunAgain)
        }
    }
}

@Composable
private fun RemoveCard(state: ReaManager.State, busy: Boolean, cardBg: Color, cardBorder: BorderStroke, onConfirm: (String) -> Unit) {
    val requested = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row == "settings.rea.removeRea2"
    if (state.installed.isEmpty()) {
        ai.antigem.ui.settings.search.missingSearchItem(requested && state.ready)
        return
    }
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(requested) }
    SettingsCardRow {
        Column(Modifier.searchableSetting(SettingsSection.REA, L.settings.rea.removeRea2, keywords = "uninstall delete container")
            .fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(L.common.remove, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { open = !open }) { Text(if (open) L.common.hide else L.common.show, fontSize = 12.5.sp) }
            }
            if (!open) return@Column
            if (!state.filesReady) Hint(L.settings.setup.packageRequired)
            Hint(if (state.chroot) L.settings.rea.removeReaKeepsJavaAndNode
                else L.settings.rea.removeReaKeepsTheUbuntuContainer)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = !busy && state.filesReady && (Component.REA in state.installed || Component.LAUNCHER in state.installed), onClick = { onConfirm("uninstall") }) { Text(L.settings.rea.removeRea2) }
                // the chroot is the phone's runtime, not REA's container: never deleted from here
                if (!state.chroot) OutlinedButton(
                    enabled = !busy && state.filesReady && Component.CONTAINER in state.installed,
                    onClick = { onConfirm("remove-container") },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(L.settings.rea.deleteContainer) }
            }
        }
    }
}

@Composable
private fun InfoCard(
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
private fun CopyLine(text: String, mono: Boolean = false) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            if (mono) Mono(text) else Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        }
        IconButton(onClick = { SafeClipboard.copy(context, L.common.copy, text) }) { Icon(Icons.Outlined.ContentCopy, L.common.copy, Modifier.size(18.dp)) }
    }
}

internal fun formatTokens(tokens: Int): String = if (tokens >= 1000) L.settings.shell.thousands((tokens + 500) / 1000) else "$tokens"

private fun openReaUrl(context: android.content.Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
