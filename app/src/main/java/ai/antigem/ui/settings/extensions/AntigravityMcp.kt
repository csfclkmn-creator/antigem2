package ai.antigem.ui.settings

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import ai.antigem.data.remote.McpDeviceId
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.domain.model.McpServerState
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.ui.browser.BrowserExtensionManager
import ai.antigem.ui.settings.agents.AgentCard
import ai.antigem.ui.settings.agents.AgentColumn
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class McpPreset(
    val tag: Modifier,
    val name: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val spec: McpServerSpec?,
    /** Opens a picker before editing or saving a server. */
    val onClick: (() -> Unit)? = null,
    val added: Boolean = false
)

@Composable
internal fun AntigravityMcp(
    mcpServers: List<McpServerState>,
    isLoading: Boolean,
    isRefreshing: Boolean = false,
    refreshingServerName: String? = null,
    errorMessage: String? = null,
    statusMessage: String? = null,
    onClearStatus: () -> Unit = {},
    onRefreshAll: () -> Unit,
    onRefreshServer: (String) -> Unit,
    onToggleServer: (String, Boolean) -> Unit,
    onSaveServer: (McpServerSpec, String?) -> Unit,
    onDeleteServer: (String) -> Unit,
    onOpenRea: () -> Unit = {},
    onOpenReaGroups: () -> Unit = {}
) {
    var showDialog by remember { mutableStateOf(false) }
    var choosePlugin by rememberSaveable { mutableStateOf(false) }
    val wantedServer = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target?.id
    ai.antigem.ui.settings.search.missingSearchItem(!isLoading && wantedServer?.startsWith("mcp:") == true &&
        mcpServers.none { "mcp:${it.name}" == wantedServer })
    var showReaDialog by ai.antigem.ui.settings.rememberReaEditor()
    var serverToEdit by remember { mutableStateOf<McpServerSpec?>(null) }
    var serverToDelete by remember { mutableStateOf<String?>(null) }
    val serverList = remember { BringIntoViewRequester() }
    val deviceId = currentMcpDeviceId()
    if (LocalSettingsReady.current) LaunchedEffect(Unit) {
        if (mcpServers.isEmpty() && !isLoading && !isRefreshing) onRefreshAll()
    }
    AgentColumn {
        AgentCard {
            ToolTarget(AgentKind.AGY)
            Text(L.settings.dialog.globalConfigGeminiConfigMcpConfig, style = MaterialTheme.typography.bodySmall)
            if (isLoading || isRefreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
            McpNotice(errorMessage, statusMessage, onClearStatus)
            val deviceHeaders = mapOf(McpDeviceId.HEADER to deviceId)
            val bridge = ai.antigem.data.remote.AndroidLocalBridgeServer
            val local = "http://127.0.0.1:${bridge.DEFAULT_PORT}"
            fun localSpec(name: String, path: String) =
                McpServerSpec(serverName = name, serverUrl = "$local$path", headers = deviceHeaders)
            // Already added (the plugin developer also under its old name): edit that one instead of adding a duplicate
            fun existing(spec: McpServerSpec) = mcpServers.firstOrNull {
                it.name == spec.serverName || (bridge.isDeveloperMcpName(spec.serverName) && bridge.isDeveloperMcpName(it.name))
            }
            // the Network Interceptor preset only while it is on (Settings → Network Interceptor)
            val netcapOn by ai.antigem.data.netcap.NetcapFeature.active.collectAsState()
            ai.antigem.ui.settings.search.searchDependency(!netcapOn, "settings.dialog.quickPresetsTemplates", L.settings.dialog.quickPresetsTemplates) { it == "netcap.preset.title" }
            val presets = listOfNotNull(
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.customPluginMcp,
                    hint = L.common.pickAnInstalledPlugin), L.common.customPluginMcp, L.common.pickAnInstalledPlugin,
                    Icons.Outlined.Extension, null, onClick = { choosePlugin = true }),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.pluginDeveloper),
                    L.common.pluginDeveloper, L.settings.dialog.buildTestAntigemPlugins, Icons.Outlined.DeveloperMode,
                    localSpec(bridge.DEVELOPER_MCP_NAME, "/extension_developer")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.miniAppDeveloper),
                    L.common.miniAppDeveloper, L.settings.dialog.buildTestSignMiniApps, androidx.compose.material.icons.Icons.Outlined.Apps,
                    localSpec(bridge.MINI_APP_DEVELOPER_MCP_NAME, "/mini_app_developer")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.browser),
                    L.common.browser, L.common.controlTheInAppBrowser, Icons.Outlined.Language, localSpec("browser_mcp", "/browser")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.terminal),
                    L.common.terminal, L.settings.dialog.runCommandsInTheTerminal, Icons.Outlined.Terminal, localSpec("terminal_mcp", "/terminal")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.settings.dialog.android),
                    L.settings.dialog.android, L.settings.dialog.tapTypeReadThisPhone, Icons.Outlined.PhoneAndroid,
                    localSpec(bridge.ANDROID_AUTOMATION_MCP_NAME, "/android")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.netcap.preset.title),
                    L.netcap.preset.title, L.netcap.preset.subtitle, Icons.Outlined.NetworkCheck,
                    localSpec(bridge.NETWORK_MCP_NAME, "/network")).takeIf { netcapOn },
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.notesToDos),
                    L.common.notesToDos, L.settings.dialog.readEditYourNotes, Icons.Outlined.EditNote, localSpec(bridge.NOTES_MCP_NAME, "/notes")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.jarvis),
                    L.common.jarvis, L.settings.dialog.voiceControlOfThisApp, Icons.Outlined.RecordVoiceOver, localSpec(bridge.JARVIS_MCP_NAME, "/jarvis")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.theme),
                    L.common.theme, L.settings.dialog.createSwitchAppThemes, Icons.Outlined.Palette, localSpec(bridge.THEME_MCP_NAME, "/theme")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.language),
                    L.common.language, L.settings.dialog.translateTheAppAddLanguages, Icons.Outlined.Translate, localSpec(bridge.LANGUAGE_MCP_NAME, "/language")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.pets.packs.mcpTitle),
                    L.pets.packs.mcpTitle, L.pets.packs.mcpSub, Icons.Outlined.Pets, localSpec(bridge.PET_MCP_NAME, "/pet")),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.common.stitch),
                    L.common.stitch, L.settings.dialog.googleStitchUiDesignApiKey, Icons.Outlined.Palette,
                    McpServerSpec(serverName = "stitch", serverUrl = "https://stitch.googleapis.com/mcp", headers = mapOf("X-Goog-Api-Key" to ""))),
                // REA runs in the terminal's proot-distro Ubuntu; the tile picks its tool groups
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.settings.extensions.rea),
                    L.settings.extensions.rea, L.settings.dialog.reverseEngineeringApkNative, Icons.Outlined.BugReport, null,
                    onClick = { showReaDialog = true },
                    added = mcpServers.any { it.spec?.serverUrl.isNullOrBlank() && ai.antigem.data.rea.ReaManager.isReaCommand(it.spec?.command) }),
                McpPreset(Modifier.searchableSetting(SettingsSection.MCP, L.codex.mcp.customServer)
                    .searchTarget(SettingsSection.MCP, L.settings.environment.pick)
                    .searchTarget(SettingsSection.MCP, L.settings.environment.bearer)
                    .searchTarget(SettingsSection.MCP, L.settings.environment.headerName),
                    L.codex.mcp.customServer, L.codex.mcp.anyRemoteHttpOrLocalCommand, Icons.Outlined.Add, null)
            ).filterNotNull()
            McpPresets(presets, mcpServers.size, serverList, L.settings.dialog.quickPresetsTemplates,
                Modifier.searchableSetting(SettingsSection.MCP, L.settings.dialog.quickPresetsTemplates,
                    keywords = "browser terminal notes stitch built-in")) { p ->
                val found = p.spec?.let { existing(it) }
                McpPresetCell(p.tag, p.name, p.subtitle, p.icon, added = found != null || p.added,
                    addedLabel = if (found != null) L.settings.dialog.addedTapToEdit else L.common.added,
                    enabled = !isLoading) {
                    when {
                        p.onClick != null -> p.onClick.invoke()
                        else -> { serverToEdit = found?.spec ?: p.spec; showDialog = true }
                    }
                }
            }
        }
        AgentCard {
            Row(Modifier.fillMaxWidth().bringIntoViewRequester(serverList), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L.claude.settings.configuredServersCount(mcpServers.size),
                        fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                    if (mcpServers.isNotEmpty()) Text(L.settings.dialog.totaltoolsToolsAvailable(mcpServers.sumOf { it.tools.size }),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onRefreshAll, enabled = !isLoading && !isRefreshing,
                    modifier = Modifier.searchableSetting(SettingsSection.MCP, L.settings.dialog.testRefresh,
                        keywords = "reload reconnect servers tools")) { Text(L.settings.dialog.testRefresh) }
            }
            if (mcpServers.isEmpty() && !isLoading && !isRefreshing && errorMessage == null)
                Text(L.settings.dialog.noMcpServersConfigured, style = MaterialTheme.typography.bodySmall)
            mcpServers.forEach { server ->
                key(server.name) {
                    HorizontalDivider(thickness = .5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .2f))
                    AntigravityServer(
                        server, deviceId, isLoading, isRefreshing, refreshingServerName == server.name,
                        onToggleServer, onRefreshServer,
                        edit = {
                            serverToEdit = server.spec ?: McpServerSpec(serverName = server.name)
                            showDialog = true
                        },
                        remove = { serverToDelete = server.name }
                    )
                }
            }
        }
        McpSetupLinks()
    }
    if (!LocalSettingsPresented.current) return
    // Delete confirmation dialog
    if (serverToDelete != null) {
        val targetName = serverToDelete ?: ""
        AlertDialog(
            onDismissRequest = { serverToDelete = null },
            title = { Text(L.settings.dialog.removeMcpServer) },
            text = {
                Text(L.settings.dialog.areYouSureYouWantTo(targetName))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteServer(targetName)
                        serverToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.common.remove, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { serverToDelete = null }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // REA preset (the same in every agent's MCP settings): a stdio server running the rea-mcp launcher
    if (showReaDialog && !isLoading) {
        val reaServers = mcpServers.mapNotNull { srv ->
            srv.spec?.takeIf { it.serverUrl.isBlank() && ai.antigem.data.rea.ReaManager.isReaCommand(it.command) }?.let { srv.name to it }
        }.toMap()
        ReaServerDialog(
            agent = L.common.antigravity,
            existing = reaServers.mapValues { it.value.env },
            takenNames = mcpServers.map { it.name }.toSet(),
            canReplace = true,
            onDismiss = { showReaDialog = false },
            onSave = { name, env ->
                val base = reaServers[name] ?: McpServerSpec(serverName = name)
                onSaveServer(base.copy(serverName = name, command = ai.antigem.data.rea.ReaManager.LAUNCHER, args = emptyList(), env = env), null)
                showReaDialog = false
            },
            onOpenRea = onOpenRea,
            onOpenGroups = onOpenReaGroups
        )
    }

    if (choosePlugin) WebViewExtensionMcpPicker(onDismiss = { choosePlugin = false }) { plugin ->
        serverToEdit = antigravityPluginMcpSpec(plugin.id, mcpServers, deviceId)
        choosePlugin = false
        showDialog = true
    }

    // Add / Edit Dialog
    if (showDialog) {
        AddEditMcpServerDialog(
            initialSpec = serverToEdit,
            onDismiss = {
                showDialog = false
                serverToEdit = null
            },
            onSave = { spec, rawJson ->
                onSaveServer(spec, rawJson)
                showDialog = false
                serverToEdit = null
            }
        )
    }
}

internal fun antigravityPluginMcpSpec(
    pluginId: String,
    servers: List<McpServerState>,
    deviceId: String
): McpServerSpec {
    val manager = BrowserExtensionManager.instance
    val name = manager.mcpServerName(pluginId)
    return servers.firstOrNull { it.name == name }?.spec ?: McpServerSpec(
        serverName = name,
        serverUrl = manager.mcpUrl(pluginId),
        headers = mapOf(McpDeviceId.HEADER to deviceId)
    )
}

@Composable
internal fun McpNotice(error: String?, status: String?, dismiss: () -> Unit) {
    val notice = error ?: status
    if (notice.isNullOrBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(notice, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        TextButton(onClick = dismiss) { Text(L.common.dismiss) }
    }
}

@Composable
private fun AntigravityServer(
    server: McpServerState, deviceId: String, loading: Boolean, refreshing: Boolean, selected: Boolean,
    toggle: (String, Boolean) -> Unit, refresh: (String) -> Unit, edit: () -> Unit, remove: () -> Unit
) {
    val spec = server.spec
    val stale = McpDeviceId.needsUpdate(spec?.serverUrl, spec?.headers.orEmpty(), deviceId)
    val failed = !server.error.isNullOrBlank() || server.status.contains("ERROR", true) ||
        server.status.contains("FAIL", true) || stale
    val testing = refreshing && selected
    val scheme = MaterialTheme.colorScheme
    val (status, color) = when {
        !server.isEnabled -> L.common.disabled to scheme.onSurfaceVariant
        testing -> L.settings.dialog.testing to scheme.primary
        failed -> L.common.failed to scheme.error
        server.status.endsWith("_STOPPED") -> L.common.stopped to scheme.onSurfaceVariant
        server.status.endsWith("_UNKNOWN") && server.tools.isEmpty() -> L.claude.settings.unknown to scheme.onSurfaceVariant
        server.status.contains("RUNNING", true) || server.status.endsWith("_OK") || server.tools.isNotEmpty() ->
            L.common.ready to scheme.primary
        server.status.contains("START", true) -> L.common.connecting to scheme.tertiary
        else -> server.status.removePrefix("MCP_SERVER_STATUS_") to scheme.onSurfaceVariant
    }
    val local = spec != null && spec.serverUrl.isBlank()
    val address = spec?.let { it.serverUrl.ifBlank { (listOf(it.command) + it.args).joinToString(" ").trim() } }
    Column(Modifier.searchTarget(SettingsSection.MCP, server.name, "mcp:${server.name}")) {
        ConfiguredServer(
            server.name, local, server.isEnabled, "$status · ${L.settings.dialog.discoveredTools(server.tools.size)}",
            color, address, server.error, changing = false, enabled = !loading,
            toggle = { toggle(server.name, it) },
            transport = spec?.let { if (local) L.settings.dialog.stdio else L.settings.dialog.sse },
            extraDetails = {
                if (spec != null) {
                    if (spec.cwd.isNotBlank()) Text(L.settings.dialog.cwdCwd(spec.cwd), style = MaterialTheme.typography.bodySmall)
                    if (spec.headers.isNotEmpty()) Text(L.settings.dialog.headersValue(spec.headers.keys.joinToString(", ")),
                        style = MaterialTheme.typography.bodySmall)
                }
                server.tools.forEach { tool ->
                    Text(tool.name, fontSize = 12.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold)
                    if (tool.description.isNotBlank()) Text(tool.description, style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant)
                }
            }
        ) {
            IconButton({ refresh(server.name) }, enabled = !refreshing && !loading) {
                if (testing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, L.common.refresh)
            }
            TextButton(edit, enabled = !loading) { Text(L.common.edit) }
            IconButton(remove, enabled = !loading) {
                Icon(Icons.Outlined.Delete, L.common.remove, tint = scheme.error)
            }
        }
        if (stale) McpDeviceIdWarning()
    }
}
