package ai.antigem.ui.opencode

import ai.antigem.ui.settings.McpEnvironmentPicker
import ai.antigem.domain.model.AgentKind
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.opencode.OpenCodeBridgeClient
import ai.antigem.data.agent.opencode.OpenCodeChatBackend
import ai.antigem.data.agent.opencode.a
import ai.antigem.data.agent.opencode.o
import ai.antigem.data.agent.opencode.str
import ai.antigem.data.remote.McpDeviceId
import ai.antigem.ui.claude.ClaudeCard
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import ai.antigem.i18n.L
import ai.antigem.ui.settings.McpDeviceIdWarning
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.currentMcpDeviceId
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting

/** A server being added or edited: remote (URL + headers) or local (a command OpenCode starts). */
private data class McpDraft(
    val name: String = "",
    val remote: Boolean = true,
    val url: String = "",
    val headers: String = "",
    val command: String = "",
    val env: String = "",
    val isNew: Boolean = true,
    val refreshDeviceId: Boolean = false
)

private class OpenCodeMcpPreset(val tag: Modifier, val name: String, val subtitle: String, val icon: ImageVector, val draft: McpDraft?)

private fun lines(map: Map<String, String>) = map.entries.joinToString("\n") { "${it.key}: ${it.value}" }

/** "Key: value" / "KEY=value" lines → map (blank lines skipped). */
private fun parsePairs(text: String, sep: Char): Map<String, String> =
    text.lines().map { it.trim() }.filter { it.isNotEmpty() && it.contains(sep) }
        .associate { it.substringBefore(sep).trim() to it.substringAfter(sep).trim() }

/** A command line → its words (quotes keep spaces together). */
private fun splitCommand(text: String): List<String> {
    val out = mutableListOf<String>()
    val cur = StringBuilder()
    var quote: Char? = null
    for (c in text.trim()) {
        when {
            quote != null && c == quote -> quote = null
            quote == null && (c == '"' || c == '\'') -> quote = c
            quote == null && c.isWhitespace() -> if (cur.isNotEmpty()) { out.add(cur.toString()); cur.setLength(0) }
            else -> cur.append(c)
        }
    }
    if (cur.isNotEmpty()) out.add(cur.toString())
    return out
}

/**
 * Settings → OpenCode → MCP servers: the app's presets (its own MCP servers: browser, terminal, Android, notes,
 * Jarvis…), the servers OpenCode knows with their state, and adding a remote or local server. Servers added here are
 * kept in the bridge's OpenCode config, so they survive restarts; the ones from the user's own OpenCode config are shown
 * but changed there.
 */
@Composable
fun OpenCodeMcpPage(backend: OpenCodeChatBackend, onOpenRea: () -> Unit = {}, onOpenReaGroups: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var servers by remember { mutableStateOf<List<OpenCodeBridgeClient.McpServer>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<McpDraft?>(null) }
    var toggling by remember { mutableStateOf<String?>(null) } // server being turned off or on
    var choosePlugin by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showReaDialog by ai.antigem.ui.settings.rememberReaEditor()

    var pendingRemove by remember { mutableStateOf<String?>(null) }
    var loadedServers by remember { mutableStateOf(false) }
    suspend fun reload() {
        loading = true
        backend.client.mcpList().onSuccess { servers = it; error = null }.onFailure { error = it.message ?: L.settings.shell.unavailable }
        loadedServers = error == null
        loading = false
    }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { reload() }

    val serverList = remember { BringIntoViewRequester() }
    val deviceId = currentMcpDeviceId()
    val deviceHeaders = mapOf(McpDeviceId.HEADER to deviceId)
    val bridge = ai.antigem.data.remote.AndroidLocalBridgeServer
    fun local(name: String, path: String) = McpDraft(name = name, url = "http://127.0.0.1:${bridge.DEFAULT_PORT}$path", headers = lines(deviceHeaders))
    // the Network Interceptor preset only while it is on (Settings → Network Interceptor)
    val netcapOn by ai.antigem.data.netcap.NetcapFeature.active.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(!netcapOn, "common.quickPresets", L.common.quickPresets) { it == "netcap.preset.title" }
    val presets = listOfNotNull(
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.customPluginMcp, page = "MCP"),
            L.common.customPluginMcp, L.common.pickAnInstalledPlugin, Icons.Outlined.Extension, null),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.pluginDeveloper, page = "MCP"),
            L.common.pluginDeveloper, L.opencode.mcp.buildTestAntigemPlugins, Icons.Outlined.DeveloperMode, local(bridge.DEVELOPER_MCP_NAME, "/extension_developer")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.miniAppDeveloper, page = "MCP"),
            L.common.miniAppDeveloper, L.opencode.mcp.buildTestSignMiniApps, Icons.Outlined.Apps, local(bridge.MINI_APP_DEVELOPER_MCP_NAME, "/mini_app_developer")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.browser, page = "MCP"),
            L.common.browser, L.common.controlTheInAppBrowser, Icons.Outlined.Language, local("browser_mcp", "/browser")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.terminal, page = "MCP"),
            L.common.terminal, L.opencode.mcp.runCommandsInTheTerminal, Icons.Outlined.Terminal, local("terminal_mcp", "/terminal")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.opencode.mcp.android, page = "MCP"),
            L.opencode.mcp.android, L.opencode.mcp.tapTypeReadThisPhone, Icons.Outlined.PhoneAndroid, local(bridge.ANDROID_AUTOMATION_MCP_NAME, "/android")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.netcap.preset.title, page = "MCP"),
            L.netcap.preset.title, L.netcap.preset.subtitle, Icons.Outlined.NetworkCheck, local(bridge.NETWORK_MCP_NAME, "/network")).takeIf { netcapOn },
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.notesToDos, page = "MCP"),
            L.common.notesToDos, L.opencode.mcp.readEditYourNotes, Icons.Outlined.EditNote, local(bridge.NOTES_MCP_NAME, "/notes")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.jarvis, page = "MCP"),
            L.common.jarvis, L.opencode.mcp.voiceControlOfThisApp, Icons.Outlined.RecordVoiceOver, local(bridge.JARVIS_MCP_NAME, "/jarvis")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.theme, page = "MCP"),
            L.common.theme, L.opencode.mcp.createSwitchAppThemes, Icons.Outlined.Palette, local(bridge.THEME_MCP_NAME, "/theme")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.language, page = "MCP"),
            L.common.language, L.opencode.mcp.translateTheAppAddLanguages, Icons.Outlined.Translate, local(bridge.LANGUAGE_MCP_NAME, "/language")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.pets.packs.mcpTitle, page = "MCP"),
            L.pets.packs.mcpTitle, L.pets.packs.mcpSub, Icons.Outlined.Pets, local(bridge.PET_MCP_NAME, "/pet")),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.stitch, page = "MCP"),
            L.common.stitch, L.opencode.mcp.googleStitchUiDesignApiKey, Icons.Outlined.Palette,
            McpDraft(name = "stitch", url = "https://stitch.googleapis.com/mcp", headers = "X-Goog-Api-Key: ")),
        // REA runs in the terminal's proot-distro Ubuntu; its tile picks the tool groups
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.extensions.rea, page = "MCP"),
            L.settings.extensions.rea, L.opencode.mcp.reverseEngineeringApkNative, Icons.Outlined.BugReport, null),
        OpenCodeMcpPreset(Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.opencode.mcp.customServer, page = "MCP")
            .searchTarget(SettingsSection.OPENCODE_PAGE, L.settings.environment.pick, page = "MCP")
            .searchTarget(SettingsSection.OPENCODE_PAGE, L.settings.environment.bearer, page = "MCP")
            .searchTarget(SettingsSection.OPENCODE_PAGE, L.settings.environment.headerName, page = "MCP"),
            L.opencode.mcp.customServer, L.opencode.mcp.anyRemoteHttpOrLocalCommand, Icons.Outlined.Add, McpDraft())
    ).filterNotNull()
    // REA servers: local servers running the rea-mcp launcher (name → env)
    val reaServers = servers.mapNotNull { srv ->
        val c = srv.config ?: return@mapNotNull null
        val command = c.a("command")?.firstOrNull()?.let { (it as? JsonPrimitive)?.content }
        if (c.str("type") != "local" || !ai.antigem.data.rea.ReaManager.isReaCommand(command)) return@mapNotNull null
        srv.name to c.o("environment")?.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
    }.toMap()
    if (showReaDialog && loadedServers && !loading) ai.antigem.ui.settings.ReaServerDialog(
        agent = SettingsSection.OPENCODE.title,
        existing = reaServers,
        takenNames = servers.map { it.name }.toSet(),
        canReplace = true,
        onDismiss = { showReaDialog = false },
        onSave = { name, env ->
            showReaDialog = false
            scope.launch {
                backend.client.addLocalMcp(name, listOf(ai.antigem.data.rea.ReaManager.LAUNCHER), env)
                    .onSuccess { AppToastHelper.showToast(L.settings.agents.saved(name), ChatToastType.SUCCESS); reload() }
                    .onFailure { AppToastHelper.showToast(L.opencode.mcp.couldNotSaveMessage(it.message), ChatToastType.ERROR) }
            }
        },
        onOpenRea = onOpenRea,
        onOpenGroups = onOpenReaGroups
    )
    if (choosePlugin) ai.antigem.ui.settings.WebViewExtensionMcpPicker(onDismiss = { choosePlugin = false }) { extension ->
        val m = ai.antigem.ui.browser.BrowserExtensionManager.instance
        draft = McpDraft(name = m.mcpServerName(extension.id), url = m.mcpUrl(extension.id), headers = lines(deviceHeaders))
        choosePlugin = false
    }

    ClaudeCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ai.antigem.ui.settings.ToolTarget(ai.antigem.domain.model.AgentKind.OPENCODE)
                Text(
                    L.opencode.mcp.serversAddedHereWorkInEvery,
                    fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
            }
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
            else IconButton(onClick = { scope.launch { reload() } }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
        }
        Spacer(Modifier.height(10.dp))
        ai.antigem.ui.settings.McpPresets(presets, servers.size, serverList, L.common.quickPresets,
            Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.common.quickPresets,
                keywords = "add mcp server browser terminal custom local remote headers", page = "MCP")) { p ->
            val d = p.draft
            val name = d?.name.orEmpty()
            val isRea = p.icon == Icons.Outlined.BugReport && d == null
            val added = if (isRea) reaServers.isNotEmpty()
                else name.isNotBlank() && servers.any { it.name == name || (bridge.isDeveloperMcpName(name) && bridge.isDeveloperMcpName(it.name)) }
            ai.antigem.ui.settings.McpPresetCell(
                tag = p.tag,
                name = p.name, subtitle = p.subtitle, icon = p.icon,
                added = added, addedLabel = L.common.added,
                // REA can be added more than once (different tool groups)
                enabled = loadedServers && !loading && (isRea || !added),
            ) {
                when {
                    isRea -> showReaDialog = true
                    d == null -> choosePlugin = true
                    else -> draft = d
                }
            }
        }
    }

    ClaudeCard {
        Text(L.opencode.mcp.serversCount(servers.size), Modifier.bringIntoViewRequester(serverList), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        error?.let { Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
        if (loadedServers && !loading && servers.isEmpty() && error == null) {
            Text(L.opencode.mcp.noneYetAddOneFromThe, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(top = 4.dp))
        }
        servers.forEachIndexed { i, srv ->
            if (i > 0) ai.antigem.ui.settings.components.SettingsRule(0.dp)
            val c = srv.config
            val url = c.str("url")
            val headers = c.o("headers")?.mapValues { (it.value as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
            val deviceIdOutdated = srv.saved && c.str("type") == "remote" && McpDeviceId.needsUpdate(url, headers, deviceId)
            val status = if (deviceIdOutdated && srv.status != "disabled") "failed" else srv.status
            val (label, color) = when (status) {
                "connected" -> L.opencode.mcp.connected to MaterialTheme.colorScheme.primary
                "failed" -> L.common.failed to MaterialTheme.colorScheme.error
                "disabled" -> L.common.disabled to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                "needs_auth", "needs_client_registration" -> L.common.needsSignIn to MaterialTheme.colorScheme.tertiary
                "pending" -> L.common.connecting to MaterialTheme.colorScheme.tertiary
                null -> L.opencode.mcp.connectsWithTheNextChat to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                else -> status to MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            }
            val where = url ?: c.a("command")?.joinToString(" ") { (it as? JsonPrimitive)?.content.orEmpty() }
            ai.antigem.ui.settings.ConfiguredServer(
                srv.name, url == null, srv.status != "disabled", label + if (!srv.saved) L.opencode.mcp.fromYourOpencodeConfig else "", color,
                where, srv.error, toggling == srv.name, toggling == null && !loading, { on ->
                    toggling = srv.name
                    scope.launch {
                        backend.client.setMcpEnabled(srv.name, on)
                            .onSuccess { AppToastHelper.showToast(if (on) L.opencode.mcp.nameTurnedOnNewChatsStart(srv.name) else L.opencode.mcp.nameTurnedOffNewChatsWont(srv.name), ChatToastType.SUCCESS) }
                            .onFailure { AppToastHelper.showToast(L.opencode.mcp.couldNotChangeNameError(srv.name, it.message.orEmpty()), ChatToastType.ERROR) }
                        reload()
                        toggling = null
                    }
                }
            ) {
                if (srv.saved) {
                    TextButton(onClick = {
                        draft = if (c.str("type") == "local") McpDraft(
                            name = srv.name, remote = false,
                            command = c.a("command").orEmpty().joinToString(" ") { e -> (e as? JsonPrimitive)?.content.orEmpty().let { if (it.contains(' ')) "\"$it\"" else it } },
                            env = c.o("environment")?.entries?.joinToString("\n") { "${it.key}=${(it.value as? JsonPrimitive)?.content.orEmpty()}" }.orEmpty(),
                            isNew = false
                        ) else McpDraft(
                            name = srv.name, url = url.orEmpty(),
                            headers = lines(if (deviceIdOutdated) McpDeviceId.withCurrentHeader(headers, deviceId) else headers),
                            isNew = false, refreshDeviceId = deviceIdOutdated
                        )
                    }) { Text(L.common.edit) }
                    IconButton(onClick = { pendingRemove = srv.name }) { Icon(Icons.Outlined.Delete, L.common.remove, tint = MaterialTheme.colorScheme.error) }
                }
            }
            if (deviceIdOutdated) McpDeviceIdWarning(Modifier.padding(top = 4.dp))
        }
    }

    ai.antigem.ui.settings.McpSetupLinks()

    pendingRemove?.let { name ->
        ai.antigem.ui.settings.ConfirmToolRemoval(name, L.settings.extensions.disconnect(name), { pendingRemove = null }) {
            pendingRemove = null
            scope.launch {
                backend.client.removeMcp(name)
                    .onSuccess { AppToastHelper.showToast(L.settings.extensions.removed(name), ChatToastType.SUCCESS) }
                    .onFailure { AppToastHelper.showToast(L.opencode.mcp.couldNotRemoveMessage(it.message), ChatToastType.ERROR) }
                reload()
            }
        }
    }

    draft?.let { d ->
        McpServerDialog(d, onDismiss = { draft = null }) { saved, done ->
            scope.launch {
                val name = saved.name.trim()
                val r = if (saved.remote) {
                    val url = saved.url.trim()
                    val entered = parsePairs(saved.headers, ':')
                    val headers = if (d.refreshDeviceId) McpDeviceId.editedHeaders(url, entered, deviceId) else entered
                    if (d.refreshDeviceId && url == d.url.trim()) backend.client.updateMcpHeaders(name, d.url, headers)
                    else backend.client.addRemoteMcp(name, url, headers)
                } else backend.client.addLocalMcp(name, splitCommand(saved.command), parsePairs(saved.env, '='))
                r.onSuccess {
                    AppToastHelper.showToast(L.settings.agents.saved(saved.name.trim()), ChatToastType.SUCCESS)
                    draft = null
                    reload()
                }.onFailure { AppToastHelper.showToast(L.opencode.mcp.couldNotSaveMessage(it.message), ChatToastType.ERROR) }
                done()
            }
        }
    }
}

@Composable
private fun McpServerDialog(initial: McpDraft, onDismiss: () -> Unit, onSave: (McpDraft, () -> Unit) -> Unit) {
    var d by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    val nameOk = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$").matches(d.name.trim())
    val ok = nameOk && if (d.remote) d.url.trim().let { it.startsWith("http://") || it.startsWith("https://") } else splitCommand(d.command).isNotEmpty()
    val dismiss = ai.antigem.ui.settings.toolDismiss(d != initial, saving, onDismiss)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (initial.isNew) L.opencode.mcp.addAnMcpServer else L.opencode.mcp.editName(initial.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (initial.refreshDeviceId && d.remote && McpDeviceId.isAppEndpoint(d.url)) {
                    Text(L.settings.mcpDeviceId.saveHint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                }
                OutlinedTextField(
                    d.name, { d = d.copy(name = it) }, label = { Text(L.common.name) }, singleLine = true, enabled = initial.isNew,
                    isError = d.name.isNotBlank() && !nameOk, modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = d.remote, onClick = { d = d.copy(remote = true) }, label = { Text(L.opencode.mcp.remoteHttp) })
                    FilterChip(selected = !d.remote, onClick = { d = d.copy(remote = false) }, label = { Text(L.opencode.mcp.localCommand) })
                }
                Spacer(Modifier.height(4.dp))
                if (d.remote) {
                    OutlinedTextField(d.url, { d = d.copy(url = it) }, label = { Text(L.common.url) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/mcp") })
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(d.headers, { d = d.copy(headers = it) }, label = { Text(L.opencode.mcp.headersOnePerLineNameValue) },
                        minLines = 2, modifier = Modifier.fillMaxWidth())
                    McpEnvironmentPicker(AgentKind.OPENCODE, d.headers,
                        Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP"), endpoint = d.url) { d = d.copy(headers = it) }
                } else {
                    OutlinedTextField(d.command, { d = d.copy(command = it) }, label = { Text(L.common.command) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("npx -y @modelcontextprotocol/server-filesystem ~/projects") })
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(d.env, { d = d.copy(env = it) }, label = { Text(L.settings.targets.environment) },
                        minLines = 2, modifier = Modifier.fillMaxWidth())
                    McpEnvironmentPicker(AgentKind.OPENCODE, d.env,
                        Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP")) { d = d.copy(env = it) }
                    Text(L.opencode.mcp.itRunsOnTheServerIn, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
            }
        },
        confirmButton = {
            Button(onClick = { saving = true; onSave(d) { saving = false } }, enabled = ok && !saving) { Text(if (saving) L.common.saving else L.common.save) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(L.common.cancel) } }
    )
}
