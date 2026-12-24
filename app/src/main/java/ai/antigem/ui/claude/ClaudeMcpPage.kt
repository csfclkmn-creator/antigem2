package ai.antigem.ui.claude

import ai.antigem.ui.settings.McpEnvironmentPicker
import ai.antigem.domain.model.AgentKind
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.claude.ClaudeMcpAddRequest
import ai.antigem.data.remote.McpDeviceId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ai.antigem.i18n.L
import ai.antigem.ui.components.label
import ai.antigem.ui.settings.McpDeviceIdWarning
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.currentMcpDeviceId
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch

// ======================================================================== MCP servers

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClaudeMcpPage(deps: ClaudeSettingsDeps, onOpenRea: () -> Unit, onOpenReaGroups: () -> Unit) {
    val session = remember(deps.config) { deps.config.McpSession() }
    val listError by session.loadError.collectAsState()
    val servers by session.mcpServers.collectAsState()
    val loading by session.mcpLoading.collectAsState()
    val ops by session.mcpOps.collectAsState()
    val addError by session.mcpAddError.collectAsState()
    val cwd = ai.antigem.ui.settings.toolProject()
    val scope = rememberCoroutineScope()
    var addDraft by remember { mutableStateOf<ClaudeMcpAddRequest?>(null) }
    var editDraft by remember { mutableStateOf<ClaudeMcpAddRequest?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }
    var savingEdit by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<ai.antigem.data.agent.claude.ClaudeMcpServer?>(null) }
    var expandedTools by remember { mutableStateOf(setOf<String>()) }
    var expandedErrors by remember { mutableStateOf(setOf<String>()) }
    var requestedServers by remember { mutableStateOf(false) }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(session) { session.loadMcp(cwd); requestedServers = true }

    ClaudeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ai.antigem.ui.settings.ToolTarget(ai.antigem.domain.model.AgentKind.CLAUDE, cwd)
                if (cwd == null) ToolHint(L.claude.settings.openAProjectToAlsoSee)
            }
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else IconButton(onClick = { session.loadMcp(cwd) }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
        }
    }

    // quick presets, like the Antigravity MCP screen
    val serverList = remember { BringIntoViewRequester() }
    val deviceId = currentMcpDeviceId()
    val bridge = ai.antigem.data.remote.AndroidLocalBridgeServer
    val deviceHeaders = mapOf(McpDeviceId.HEADER to deviceId)
    fun local(name: String, path: String) =
        ClaudeMcpAddRequest(name = name, transport = "http", url = "http://127.0.0.1:${bridge.DEFAULT_PORT}$path", headers = deviceHeaders)
    // the Network Interceptor preset only while it is on (Settings → Network Interceptor)
    val netcapOn by ai.antigem.data.netcap.NetcapFeature.active.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(!netcapOn, "common.quickPresets", L.common.quickPresets) { it == "netcap.preset.title" }
    val presets = listOfNotNull(
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.pluginDeveloper, page = "MCP"),
            L.common.pluginDeveloper, L.claude.settings.buildTestAntigemPlugins, Icons.Outlined.DeveloperMode, local(bridge.DEVELOPER_MCP_NAME, "/extension_developer")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.miniAppDeveloper, page = "MCP"),
            L.common.miniAppDeveloper, L.claude.settings.buildTestSignMiniApps, Icons.Outlined.Apps, local(bridge.MINI_APP_DEVELOPER_MCP_NAME, "/mini_app_developer")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.browser, page = "MCP"),
            L.common.browser, L.common.controlTheInAppBrowser, Icons.Outlined.Language, local("browser_mcp", "/browser")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.terminal, page = "MCP"),
            L.common.terminal, L.claude.settings.runCommandsInTheTerminal, Icons.Outlined.Terminal, local("terminal_mcp", "/terminal")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.claude.settings.android, page = "MCP"),
            L.claude.settings.android, L.claude.settings.tapTypeReadThisPhone, Icons.Outlined.PhoneAndroid, local(bridge.ANDROID_AUTOMATION_MCP_NAME, "/android")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.netcap.preset.title, page = "MCP"),
            L.netcap.preset.title, L.netcap.preset.subtitle, Icons.Outlined.NetworkCheck, local(bridge.NETWORK_MCP_NAME, "/network")).takeIf { netcapOn },
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.notesToDos, page = "MCP"),
            L.common.notesToDos, L.claude.settings.readEditYourNotes, Icons.Outlined.EditNote, local(bridge.NOTES_MCP_NAME, "/notes")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.jarvis, page = "MCP"),
            L.common.jarvis, L.claude.settings.voiceControlOfThisApp, Icons.Outlined.RecordVoiceOver, local(bridge.JARVIS_MCP_NAME, "/jarvis")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.theme, page = "MCP"),
            L.common.theme, L.claude.settings.createSwitchAppThemes, Icons.Outlined.Palette, local(bridge.THEME_MCP_NAME, "/theme")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.language, page = "MCP"),
            L.common.language, L.claude.settings.translateTheAppAddLanguages, Icons.Outlined.Translate, local(bridge.LANGUAGE_MCP_NAME, "/language")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.pets.packs.mcpTitle, page = "MCP"),
            L.pets.packs.mcpTitle, L.pets.packs.mcpSub, Icons.Outlined.Pets, local(bridge.PET_MCP_NAME, "/pet")),
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.stitch, page = "MCP"),
            L.common.stitch, L.claude.settings.googleStitchUiDesignApiKey, Icons.Outlined.Palette,
            ClaudeMcpAddRequest(name = "stitch", transport = "http", url = "https://stitch.googleapis.com/mcp", headers = mapOf("X-Goog-Api-Key" to "")))
    )
    var chooseWebViewExtension by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showReaDialog by ai.antigem.ui.settings.rememberReaEditor()
    // REA servers: stdio servers running the rea-mcp launcher (name → env)
    val reaServers = servers.mapNotNull { srv ->
        val config = srv.config ?: return@mapNotNull null
        val command = (config["command"] as? JsonPrimitive)?.content
        if (!ai.antigem.data.rea.ReaManager.isReaCommand(command)) return@mapNotNull null
        srv.name to (config["env"] as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
    }.toMap()
    if (showReaDialog && requestedServers && !loading && listError == null) ai.antigem.ui.settings.ReaServerDialog(
        agent = L.common.claudeCode,
        existing = reaServers,
        takenNames = servers.map { it.name }.toSet(),
        canReplace = false,
        onDismiss = { showReaDialog = false },
        onSave = { name, env ->
            session.addMcp(ClaudeMcpAddRequest(name = name, transport = "stdio", command = ai.antigem.data.rea.ReaManager.LAUNCHER, env = env), cwd)
            showReaDialog = false
        },
        onOpenRea = onOpenRea,
        onOpenGroups = onOpenReaGroups
    )
    val extensionManager = remember { ai.antigem.ui.browser.BrowserExtensionManager.instance }
    if (chooseWebViewExtension) ai.antigem.ui.settings.WebViewExtensionMcpPicker(onDismiss = { chooseWebViewExtension = false }) { extension ->
        addDraft = ClaudeMcpAddRequest(
            name = extensionManager.mcpServerName(extension.id), transport = "http",
            url = extensionManager.mcpUrl(extension.id), headers = deviceHeaders
        )
        chooseWebViewExtension = false
    }
    val tiles = listOf(
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.customPluginMcp, page = "MCP"),
            L.common.customPluginMcp, L.common.pickAnInstalledPlugin, Icons.Outlined.Extension, null),
    ) + presets +
        // REA runs in the terminal's proot-distro Ubuntu; its tile picks the tool groups
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.extensions.rea, page = "MCP"),
            L.settings.extensions.rea, L.claude.settings.reverseEngineeringApkNative, Icons.Outlined.BugReport, null) +
        ClaudeMcpPreset(Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.claude.settings.customServer, page = "MCP")
            .searchTarget(SettingsSection.CLAUDE_PAGE, L.settings.environment.pick, page = "MCP")
            .searchTarget(SettingsSection.CLAUDE_PAGE, L.settings.environment.bearer, page = "MCP")
            .searchTarget(SettingsSection.CLAUDE_PAGE, L.settings.environment.headerName, page = "MCP"),
            L.claude.settings.customServer, L.claude.settings.anyStdioHttpOrSseServer, Icons.Outlined.Add, null)
    ClaudeCard {
        ai.antigem.ui.settings.McpPresets(tiles, servers.size, serverList, L.common.quickPresets,
            Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.quickPresets,
                keywords = "add mcp server browser terminal custom local remote headers", page = "MCP")) { p ->
            val req = p.request
            val isRea = p.icon == Icons.Outlined.BugReport && req == null
            // The plugin developer may already be added under its old name
            val added = if (isRea) reaServers.isNotEmpty()
                else req != null && servers.any { it.name == req.name || (bridge.isDeveloperMcpName(req.name) && bridge.isDeveloperMcpName(it.name)) }
            val busy = req != null && req.name in ops
            ai.antigem.ui.settings.McpPresetCell(
                tag = p.tag,
                name = p.name,
                subtitle = if (busy) L.claude.settings.adding else p.subtitle,
                icon = p.icon,
                added = added,
                addedLabel = L.common.added,
                // REA can be added more than once (different tool groups)
                enabled = isRea || (!added && !busy),
            ) {
                when {
                    req != null -> addDraft = req
                    isRea -> showReaDialog = true
                    p.icon == Icons.Outlined.Add -> addDraft = ClaudeMcpAddRequest(name = "")
                    else -> chooseWebViewExtension = true
                }
            }
        }
    }

    Row(Modifier.fillMaxWidth().bringIntoViewRequester(serverList), verticalAlignment = Alignment.CenterVertically) {
        Text(L.claude.settings.configuredServersCount(servers.size), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (servers.isNotEmpty()) ToolHint(L.claude.settings.countTools(servers.sumOf { it.tools.size }))
    }

    // servers being added show up right away with their progress
    ops.filterKeys { name -> servers.none { it.name == name } }.forEach { (name, op) ->
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    ToolHint(if (op == L.common.connecting) L.claude.settings.addedCheckingThatItStartsAnd else op)
                }
            }
        }
    }

    when {
        listError != null -> ClaudeCard {
            Text(listError.orEmpty(), color = MaterialTheme.colorScheme.error)
            TextButton({ session.loadMcp(cwd) }) { Text(L.common.retry) }
        }
        servers.isEmpty() && (!requestedServers || loading) && ops.isEmpty() -> ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(L.claude.settings.checkingMcpServers, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    ToolHint(L.claude.settings.claudeCodeStartsEachServerTo)
                }
            }
        }
        servers.isEmpty() && ops.isEmpty() -> ClaudeCard {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Hub, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(6.dp))
                Text(L.claude.settings.noMcpServersYet, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                ToolHint(L.claude.settings.addOneFromThePresetsAbove)
            }
        }
    }

    servers.forEach { srv ->
        val op = ops[srv.name]
        val cfg = srv.config
        fun cfgStr(key: String) = (cfg?.get(key) as? JsonPrimitive)?.content
        val url = cfgStr("url")
        val transport = cfgStr("type") ?: if (url != null) "http" else "stdio"
        val savedScope = (srv.scope ?: srv.source)?.takeIf { it == "user" || it == "project" || it == "local" }
        val headers = (cfg?.get("headers") as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
        val deviceIdOutdated = url != null && savedScope != null && transport != "stdio" &&
            McpDeviceId.needsUpdate(url, headers, deviceId)
        val (statusColor, statusLabel) = when {
            op != null -> MaterialTheme.colorScheme.primary to op
            srv.status == "disabled" -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f) to L.common.disabled
            deviceIdOutdated -> MaterialTheme.colorScheme.error to L.common.failed
            srv.status == "connected" -> MaterialTheme.colorScheme.primary to L.claude.settings.connected
            srv.status == "pending" -> MaterialTheme.colorScheme.tertiary to L.claude.settings.starting
            srv.status == "failed" -> MaterialTheme.colorScheme.error to L.common.failed
            srv.status == "needs-auth" -> MaterialTheme.colorScheme.tertiary to L.common.needsSignIn
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f) to srv.status.ifBlank { L.claude.settings.unknown }.replaceFirstChar { it.uppercase() }
        }
        val target = url ?: listOfNotNull(cfgStr("command"),
            (cfg?.get("args") as? kotlinx.serialization.json.JsonArray)?.joinToString(" ") { (it as? JsonPrimitive)?.content.orEmpty() }).joinToString(" ").trim()
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Extension, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(srv.name, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TransportBadge(transport)
                        Badge(statusLabel, statusColor)
                        (srv.scope ?: srv.source)?.let { ToolHint(scopeLabel(it)) }
                    }
                }
                when {
                    op != null -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else -> {
                        // off: Claude neither starts nor lists it in any chat (the bridge lists it back as "disabled")
                        if (srv.scope in setOf("user", "project", "local") || srv.status == "disabled") Switch(
                            checked = srv.status != "disabled",
                            onCheckedChange = { session.setMcpEnabled(srv.name, it, cwd) },
                            colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                            // TalkBack: which one this turns on or off
                            modifier = Modifier.semantics { contentDescription = srv.name }
                        )
                        if (srv.scope in setOf("user", "project", "local")) IconButton(onClick = { toDelete = srv }) {
                            Icon(Icons.Outlined.Delete, L.common.remove, tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f))
                        }
                    }
                }
            }
            if (target.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                    Text(if (transport == "stdio") "> $target" else L.claude.settings.urlTarget(target), fontSize = 11.5.sp, fontFamily = FontFamily.Monospace,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (deviceIdOutdated) {
                McpDeviceIdWarning(Modifier.padding(top = 8.dp))
                TextButton(onClick = {
                    editError = null
                    editDraft = ClaudeMcpAddRequest(
                        name = srv.name, scope = savedScope, transport = transport, url = url,
                        headers = McpDeviceId.withCurrentHeader(headers, deviceId), cwd = cwd.orEmpty()
                    )
                }, enabled = op == null) { Text(L.common.edit) }
            } else srv.error?.takeIf { it.isNotBlank() }?.let { err ->
                val open = srv.name in expandedErrors
                Spacer(Modifier.height(8.dp))
                Surface(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { expandedErrors = if (open) expandedErrors - srv.name else expandedErrors + srv.name },
                    shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f)
                ) {
                    Text(err, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                }
            }
            if (srv.tools.isNotEmpty()) {
                val open = srv.name in expandedTools
                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { expandedTools = if (open) expandedTools - srv.name else expandedTools + srv.name }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(L.settings.targets.tools(srv.tools.size), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    Text(if (open) L.common.hide else L.common.show, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
                if (open) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        srv.tools.forEach { tool ->
                            Surface(shape = RoundedCornerShape(5.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
                                Text(tool.name, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    ai.antigem.ui.settings.McpSetupLinks()

    addDraft?.let { draft ->
        AddMcpDialog(
            initial = draft,
            cwd = cwd,
            error = addError?.takeIf { it.first == draft.name }?.second,
            onDismiss = { addDraft = null }
        ) { req ->
            session.addMcp(req, cwd)
            addDraft = null
        }
    }
    editDraft?.let { draft ->
        AddMcpDialog(
            initial = draft,
            cwd = cwd,
            error = editError,
            editDeviceId = true,
            saving = savingEdit,
            onDismiss = { editDraft = null }
        ) { req ->
            savingEdit = true
            editError = null
            scope.launch {
                session.updateMcpDeviceId(req, deviceId)
                    .onSuccess { editDraft = null }
                    .onFailure { editError = L.codex.mcp.couldNotSaveMessage(it.message) }
                savingEdit = false
            }
        }
    }
    toDelete?.let { srv ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(L.settings.agentSkills.removeName(srv.name), fontWeight = FontWeight.Bold) },
            text = { Text(L.claude.settings.claudeWillNoLongerBeAble, fontSize = 13.5.sp) },
            confirmButton = {
                TextButton(onClick = {
                    session.removeMcp(srv.name, srv.scope, cwd)
                    toDelete = null
                }) { Text(L.common.remove, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(L.common.cancel) } }
        )
    }
}

private fun transportColor(transport: String) = if (transport == "stdio") ai.antigem.theme.AppColors.accentAlt else ai.antigem.theme.AppColors.info

@Composable
private fun TransportBadge(transport: String) = Badge(if (transport == "stdio") L.claude.settings.stdio else transport.uppercase(), transportColor(transport))

@Composable
private fun Badge(text: String, color: Color) {
    Surface(shape = RoundedCornerShape(4.dp), color = color.copy(alpha = 0.15f)) {
        Text(text, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = color, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
    }
}

private fun scopeLabel(scope: String) = when (scope) {
    "user" -> L.claude.settings.allProjects
    "local" -> L.claude.settings.thisProjectYou
    "project" -> L.claude.settings.thisProjectMcpJson
    else -> scope
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddMcpDialog(
    initial: ClaudeMcpAddRequest,
    cwd: String?,
    error: String?,
    editDeviceId: Boolean = false,
    saving: Boolean = false,
    onDismiss: () -> Unit,
    onAdd: (ClaudeMcpAddRequest) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var transport by remember { mutableStateOf(initial.transport) }
    var scope by remember { mutableStateOf(initial.scope) }
    var command by remember { mutableStateOf((listOf(initial.command) + initial.args).filter { it.isNotBlank() }.joinToString(" ")) }
    var url by remember { mutableStateOf(initial.url) }
    var env by remember { mutableStateOf(initial.env.entries.joinToString("\n") { "${it.key}=${it.value}" }) }
    var headers by remember { mutableStateOf(initial.headers.entries.joinToString("\n") { "${it.key}: ${it.value}" }) }
    val pairs = if (transport == "stdio") env else headers
    val fields = listOf(name, transport, scope, command, url, env, headers)
    val original = remember { fields }
    val dismiss = ai.antigem.ui.settings.toolDismiss(fields != original, saving, onDismiss)
    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            val title = when {
                editDeviceId -> L.codex.mcp.editName(initial.name)
                initial.name.isBlank() -> L.claude.settings.addMcpServer
                else -> L.claude.settings.addName(initial.name)
            }
            Text(title, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                error?.let {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f), modifier = Modifier.fillMaxWidth()) {
                        Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp))
                    }
                }
                if (editDeviceId) {
                    Text(L.settings.mcpDeviceId.saveHint, style = MaterialTheme.typography.bodySmall)
                } else {
                    OutlinedTextField(name, { name = it.trim() }, label = { Text(L.common.name) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text(L.claude.settings.transport, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("stdio", "http", "sse").forEach { t ->
                            ControlChip(t, highlighted = transport == t, color = if (transport == t) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), onClick = { transport = t })
                        }
                    }
                    Text(L.claude.settings.availableIn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("user" to L.common.allProjects, "local" to L.claude.settings.thisProjectMe, "project" to L.claude.settings.thisProjectMcpJson2).forEach { (sc, label) ->
                            val enabled = sc == "user" || cwd != null
                            ControlChip(label, highlighted = scope == sc, color = if (scope == sc) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.7f else 0.3f),
                                onClick = { if (enabled) scope = sc })
                        }
                    }
                }
                if (transport == "stdio") {
                    OutlinedTextField(command, { command = it }, label = { Text(L.claude.settings.commandAndArguments) }, placeholder = { Text("npx -y @modelcontextprotocol/server-filesystem /sdcard") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(env, { env = it }, label = { Text(L.settings.targets.environment) }, minLines = 2, modifier = Modifier.fillMaxWidth())
                    McpEnvironmentPicker(AgentKind.CLAUDE, env,
                        Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP")) { env = it }
                } else {
                    OutlinedTextField(url, { url = it.trim() }, label = { Text(L.common.url) }, singleLine = true,
                        readOnly = editDeviceId, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(headers, { headers = it }, label = { Text(L.claude.settings.headersNameValuePerLine) }, minLines = 2,
                        readOnly = editDeviceId, modifier = Modifier.fillMaxWidth())
                    if (!editDeviceId) McpEnvironmentPicker(AgentKind.CLAUDE, headers,
                        Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP"), endpoint = url) { headers = it }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (editDeviceId) {
                    onAdd(initial)
                    return@Button
                }
                val parts = command.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                val sep = if (transport == "stdio") "=" else ":"
                val map = pairs.lines().mapNotNull { line ->
                    val i = line.indexOf(sep)
                    if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
                }.toMap()
                onAdd(
                    ClaudeMcpAddRequest(
                        name = name, scope = scope, transport = transport,
                        command = parts.firstOrNull().orEmpty(), args = parts.drop(1),
                        env = if (transport == "stdio") map else emptyMap(),
                        url = url, headers = if (transport != "stdio") map else emptyMap(),
                        cwd = cwd.orEmpty()
                    )
                )
            }, enabled = !saving && name.isNotBlank() && (if (transport == "stdio") command.isNotBlank() else url.isNotBlank()),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                Text(if (saving) L.common.saving else if (editDeviceId) L.common.save else L.common.add)
            }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !saving) { Text(L.common.cancel) } }
    )
}

private data class ClaudeMcpPreset(
    val tag: Modifier,
    val name: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val request: ClaudeMcpAddRequest?
)
