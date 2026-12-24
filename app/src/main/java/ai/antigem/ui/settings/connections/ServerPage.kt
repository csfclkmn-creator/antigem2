package ai.antigem.ui.settings.connections

import ai.antigem.BuildConfig
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.pc.PcConnect
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.navigation.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable
internal fun ConnectionCard(content: @Composable ColumnScope.() -> Unit) {
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun ConnectionColumn(content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().settingsScroll(scroll).padding(horizontal = 16.dp, vertical = SettingsGap),
        verticalArrangement = Arrangement.spacedBy(SettingsGap), content = content)
}

@Composable
internal fun runtimeName(): String {
    val pc = PcConnect.active()
    val context = LocalContext.current
    var host by remember { mutableStateOf("") }
    if (pc == null && AuthPreferences.currentRemoteMode && LocalSettingsReady.current) LaunchedEffect(context) {
        host = AuthPreferences(context).termuxSshHost.first()
    }
    ChrootManager.activePath.collectAsState().value
    return when {
        pc != null -> pc.name
        AuthPreferences.currentRemoteMode -> host.ifBlank { AuthPreferences.hostOf(AuthPreferences.currentBridgeHttpUrl).takeUnless {
            AuthPreferences.isLoopbackHost(it) } ?: L.common.server }
        ChrootManager.isActiveNow() -> L.settings.connections.local(ChrootManager.activeInstallNow()?.name ?: L.common.ubuntuChroot)
        else -> L.settings.connections.local(L.settings.shell.antigem)
    }
}

@Composable
internal fun RuntimeSummary(bridge: Boolean?, hub: Boolean?) {
    ConnectionCard {
        SearchableSetting(SettingsSection.CONNECTIONS, L.settings.connections.running) {
            Text(L.settings.connections.running, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(runtimeName(), fontWeight = FontWeight.Medium, fontSize = 16.sp)
        Text(L.settings.connections.scope)
        if (bridge != null) Text(L.settings.shell.address(L.settings.serversSettings.bridge, if (bridge) L.settings.dialog.online else L.settings.dialog.offline))
        if (hub != null) Text(L.settings.shell.address(L.settings.serversSettings.hub, if (hub) L.settings.dialog.online else L.settings.dialog.offline))
    }
}

@Composable
internal fun ResetPage() {
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    val eligible = !AuthPreferences.currentRemoteMode && PcConnect.active() == null && LocalEnvironmentManager.isTermuxInstalled(context)
    ConnectionColumn {
        ConnectionCard {
            if (eligible) {
                Text(L.settings.chrootSettingsScreens.wipesEverythingOfAntigemItsBuilt(ChrootManager.BASE_DIR))
                Text(L.settings.systemPages.outside)
                TextButton(onClick = { show = true }, modifier = Modifier.searchableSetting(SettingsSection.APP_RESET,
                    L.settings.chrootSettingsScreens.deleteAllAppDataFactoryReset, keywords = "wipe erase clear everything")) {
                    Text(L.settings.chrootSettingsScreens.deleteAllAppDataFactoryReset, color = MaterialTheme.colorScheme.error)
                }
            } else Text(L.settings.dialog.pageUnavailable)
        }
    }
    if (eligible && LocalSettingsPresented.current) FactoryResetDialogs(show) { show = false }
}

@Composable
internal fun ServerPage(vm: ChatViewModel, nav: SettingsNavigation, visit: SettingsVisit, install: () -> Unit) {
    val page = visit.route.section
    if (PcConnect.active() != null) {
        ai.antigem.ui.settings.search.missingSearchItem(true)
        ai.antigem.ui.pc.PcServersNotice { nav.open(CONNECT_PC) }
        return
    }
    val context = LocalContext.current
    val editors = androidx.lifecycle.viewmodel.compose.viewModel<RuntimeEditors>()
    val draft = nav.drafts[visit.editor]
    var failed by remember { mutableStateOf(false) }
    if (draft == null) {
        if (!failed && LocalSettingsReady.current) LaunchedEffect(visit.editor) {
            try {
                val seed = withContext(Dispatchers.IO) {
                    val prefs = AuthPreferences(context.applicationContext)
                    val bridge = vm.agyBridgeHttpUrl.first()
                    ServerDraft(ServerDefaults(prefs), prefs, vm.agyHubUrl.first(), bridge).also { it.initialize(bridge) }
                }
                if (nav.visit.id == visit.id && PcConnect.active() == null) nav.drafts[visit.editor] = seed
            } catch (e: Exception) { failed = true }
        }
        ConnectionColumn { ConnectionCard {
            if (failed) {
                Text(L.settings.dialog.pageUnavailable)
                TextButton(onClick = { failed = false }) { Text(L.common.retry) }
            } else CircularProgressIndicator()
        } }
        return
    }
    with(draft) {
        val subtle = MaterialTheme.colorScheme.onSurfaceVariant
        val requestedRow = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.row
        val target = remember(draft) { requestedRow }
        val needsDirect = target in setOf("settings.serversSettings.portsOnTheServer", "settings.serversSettings.proxyAccessHeaderSecondLayer",
            "settings.serversSettings.headerName", "settings.serversSettings.headerValueSecret", "settings.serversSettings.bridgeListensOn",
            "settings.serversSettings.hubListensOn", "settings.serversSettings.bridgeBindAddress")
        val needsUbuntu = target == "settings.serversSettings.agentPathsInTheUbuntuChroot"
        val needsPhone = target == "settings.serversSettings.agentPathsInAntigem"
        val needsServer = target == "settings.serversSettings.advancedServerPathsAndPorts"
        val blocked = (needsUbuntu && (remote || !phoneChroot)) || (needsPhone && (remote || phoneChroot)) ||
            (needsServer && !remote) || (needsDirect && (!remote || tunnel)) || (page == SERVER_SSH || page == SERVER_FORWARDS) && !remote ||
            page == SERVER_CONTROL && !AuthPreferences.currentRemoteMode
        ConnectionColumn {
            if (saving) {
                ConnectionCard { Text(L.settings.connections.busy); LinearProgressIndicator() }
                return@ConnectionColumn
            }
            if (outdated) {
                ConnectionCard {
                    Text(L.settings.connections.conflict)
                    TextButton(onClick = { nav.guardedAction { nav.drafts.remove(visit.editor) } }) {
                        Text(L.settings.connections.reopenServer)
                    }
                }
                if (!dirty || page == SERVER_CONTROL || page == SERVER_FORWARDS) return@ConnectionColumn
            }
            if (blocked) {
                ai.antigem.ui.settings.search.missingSearchItem(true)
                ConnectionCard { Text(L.settings.connections.missing) }
                DirectoryLinks(SERVERS to Icons.Outlined.Dns, open = nav::serverPage)
                return@ConnectionColumn
            }
            if (page != SERVERS) ConnectionCard {
                val live = page == SERVER_CONTROL || page == SERVER_FORWARDS
                Text(if (live) L.settings.connections.saved else L.settings.connections.draft)
                Text(if (live) runtimeName() else location, fontWeight = FontWeight.Medium)
                if (live) Text(L.settings.connections.savedRemote)
                if (saveIsError) saveFeedback?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            Validation {
                when (page) {
                    SERVERS -> {
                        ai.antigem.ui.settings.search.searchDependency(true, "settings.serversSettings.agentsRunOn", L.settings.serversSettings.agentsRunOn) {
                            when (it) {
                                "settings.connections.installChoice", "common.ubuntuChroot", "settings.chrootSettingsScreens.restoreABackup" -> remote || (BuildConfig.HAS_CHROOT && !phoneChroot)
                                "settings.chrootSettingsScreens.getTheChrootBuild" -> remote || phoneChroot || BuildConfig.HAS_CHROOT
                                "settings.chrootSettingsScreens.installAntigemsEnvironment" -> remote || phoneChroot || LocalEnvironmentManager.isTermuxInstalled(context)
                                else -> false
                            }
                        }
                        Location()
                        Profiles()
                        if (!remote && phoneChroot) {
                            ai.antigem.ui.settings.chroot.ChrootRuntimeCard(
                                selected = ubuntuPath, select = { ubuntuPath = it },
                                onManage = { nav.open(SettingsRoute.Ubuntu(it)) },
                                onInstalled = { ubuntuPath = it.path; saveFeedback = L.settings.connections.finish; saveIsError = false })
                        } else if (!remote) {
                            val installer by LocalEnvironmentManager.installerState.collectAsState()
                            val startingState = remember(draft) { installer }
                            if (LocalSettingsReady.current && installer is ai.antigem.data.local.LocalInstallerState.Success && startingState !== installer && !dirty)
                                LaunchedEffect(installer) { nav.drafts.remove(visit.editor) }
                            ai.antigem.ui.settings.chroot.TermuxRuntimeCard(onInstall = { nav.guardedAction(install) })
                            if (LocalEnvironmentManager.isTermuxInstalled(context) && !AuthPreferences.currentRemoteMode)
                                DirectoryLinks(APP_RESET to Icons.Outlined.DeleteOutline, open = nav::open)
                        }
                        val links = buildList {
                            add(SERVER_ADDRESSES to Icons.Outlined.Dns)
                            if (remote) add(SERVER_SSH to Icons.Outlined.Key)
                            if (AuthPreferences.currentRemoteMode) add(SERVER_CONTROL to Icons.Outlined.PlayArrow)
                            if (remote) add(SERVER_FORWARDS to Icons.Outlined.SwapHoriz)
                            add(SERVER_SECURITY to Icons.Outlined.Security)
                            add(SERVER_PATHS to Icons.Outlined.FolderOpen)
                        }
                        DirectoryLinks(*links.toTypedArray(), open = nav::serverPage)
                    }
                    SERVER_ADDRESSES -> Addresses(vm.isBridgeOnline.collectAsState().value == true, vm.isServerOnline.collectAsState().value == true)
                    SERVER_SECURITY -> Security()
                    SERVER_PATHS -> Paths()
                    SERVER_SSH -> Ssh()
                    SERVER_CONTROL -> {
                        RemoteServerCard(subtle) { RemoteServerManager.refreshLog(context); showServerLog = true }
                        if (showServerLog && LocalSettingsPresented.current) ServerLogDialog(context) { showServerLog = false }
                    }
                    SERVER_FORWARDS -> {
                        val reserved = buildSet {
                            if (tunnel) {
                                AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT)?.let { url -> runCatching { java.net.URI(url).port }.getOrNull()?.let { add(it) } }
                                AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT)?.let { url -> runCatching { java.net.URI(url).port }.getOrNull()?.let { add(it) } }
                            }
                            if (AuthPreferences.currentRemoteTunnel) {
                                listOf(AuthPreferences.currentBridgeHttpUrl, AuthPreferences.currentHubUrl).forEach { url -> runCatching { java.net.URI(url).port }.getOrNull()?.let { add(it) } }
                            }
                            add(ai.antigem.ui.browser.BrowserExtensionManager.instance.hostPort())
                            add(ai.antigem.data.remote.AndroidLocalBridgeServer.instance.boundPort)
                        }
                        PortForwardsCard(subtle, reserved, forwards) { forwards = it }
                    }
                    else -> Unit
                }
            }
            if (!outdated && page != SERVER_CONTROL && page != SERVER_FORWARDS)
                ApplyPlan(nav, page, editors.viewModelScope, vm::persistServerUrls)
        }
    }
}

@Composable
private fun ServerDraft.Location() {
    SettingsCardRow {
        SearchableSetting(SettingsSection.SERVERS, L.settings.serversSettings.agentsRunOn, keywords = "runtime local chroot ssh tunnel mode") {
            Text(L.settings.serversSettings.agentsRunOn, Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
        }
        Text(L.settings.connections.pick, Modifier.padding(horizontal = 16.dp))
        Column(Modifier.selectableGroup()) {
            @Composable fun option(key: String, icon: ImageVector, name: String, hint: String, change: () -> Unit) {
                Row(Modifier.fillMaxWidth().selectable(mode == key, role = Role.RadioButton, onClick = change)
                    .heightIn(min = 52.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(icon, null, Modifier.size(24.dp), tint = ai.antigem.ui.settings.home.homeAccents()[0])
                    Column(Modifier.weight(1f)) {
                        Text(name, fontWeight = FontWeight.Medium, fontSize = 16.sp)
                        Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (savedMode == key) Text(L.settings.chrootSettingsScreens.inUse)
                        if (mode == key && dirty) Text(L.settings.connections.draft, color = MaterialTheme.colorScheme.primary)
                    }
                    RadioButton(mode == key, null)
                }
            }
            option("phone", Icons.Outlined.PhoneAndroid, L.settings.connections.phone, L.settings.serversSettings.thisPhoneInAntigemsBuiltIn) { selectPhone(false) }
            if (BuildConfig.HAS_CHROOT) {
                SettingsRule(56.dp)
                option("ubuntu", Icons.Outlined.Storage, L.common.ubuntuChroot, L.settings.serversSettings.thisPhoneInTheRootedUbuntu) { selectPhone(true) }
            }
            SettingsRule(56.dp)
            option("remote", Icons.Outlined.Dns, L.common.server, L.settings.serversSettings.theBridgeAndTheAgentsRun) { selectMode(true, false) }
            SettingsRule(56.dp)
            option("tunnel", Icons.Outlined.Key, L.settings.serversSettings.sshTunnel, L.settings.serversSettings.onYourServerReachedThroughThe) { selectMode(true, true) }
        }
    }
}
