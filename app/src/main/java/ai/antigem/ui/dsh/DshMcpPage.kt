package ai.antigem.ui.dsh

import ai.antigem.ui.settings.McpEnvironmentPicker
import ai.antigem.domain.model.AgentKind
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import ai.antigem.data.agent.dsh.DshMcpServer
import ai.antigem.data.rea.ReaManager
import ai.antigem.data.remote.McpDeviceId
import ai.antigem.i18n.L
import ai.antigem.ui.settings.McpDeviceIdWarning
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.currentMcpDeviceId
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.theme.AppColors
import ai.antigem.ui.claude.ClaudeCard
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** dsh's transports (the bridge's McpServer.Transport). */
private const val DSH_MCP_STDIO = "stdio"
private const val DSH_MCP_HTTP = "streamable-http"

/** The bridge's server name rule (pkg/dsh/config.go mcpNameRe). */
private val DSH_MCP_NAME = Regex("^[A-Za-z0-9_-]{1,32}$")

/** A server being added or edited: remote (URL + headers) or local (a command dsh starts on the server). */
private data class DshMcpDraft(
    val name: String = "",
    val remote: Boolean = true,
    val url: String = "",
    val headers: String = "",
    val command: String = "",
    val env: String = "",
    val cwd: String = "",
    val disabled: Boolean = false,
    val isNew: Boolean = true,
    val refreshDeviceId: Boolean = false
)

/** A quick preset: [draft] opens the server dialog; null opens the plugin picker, or REA's own dialog when [rea]. */
private class DshMcpPreset(
    val tag: Modifier,
    val name: String,
    val subtitle: String,
    val icon: ImageVector,
    val draft: DshMcpDraft?,
    val rea: Boolean = false
)

private fun dshHeaderLines(map: Map<String, String>) = map.entries.joinToString("\n") { "${it.key}: ${it.value}" }

private fun dshEnvLines(map: Map<String, String>) = map.entries.joinToString("\n") { "${it.key}=${it.value}" }

/** "Name: value" / "NAME=value" lines → map (blank lines and lines without [sep] skipped). */
private fun parseDshPairs(text: String, sep: Char): Map<String, String> =
    text.lines().map { it.trim() }.filter { it.isNotEmpty() && it.contains(sep) }
        .associate { it.substringBefore(sep).trim() to it.substringAfter(sep).trim() }

/** A command line → its words (quotes keep spaces together). */
private fun splitDshCommand(text: String): List<String> {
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

/** Words → a command line [splitDshCommand] reads back the same. */
private fun joinDshCommand(words: List<String>): String = words.filter { it.isNotEmpty() }.joinToString(" ") { w ->
    when {
        w.contains('"') -> "'$w'"
        w.contains('\'') || w.any { it.isWhitespace() } -> "\"$w\""
        else -> w
    }
}

private fun DshMcpServer.toDraft(): DshMcpDraft =
    if (transport == DSH_MCP_STDIO) DshMcpDraft(
        name = name, remote = false,
        command = joinDshCommand(listOf(command) + args),
        env = dshEnvLines(env), cwd = cwd, disabled = disabled, isNew = false
    ) else DshMcpDraft(
        name = name, url = url, headers = dshHeaderLines(headers), disabled = disabled, isNew = false
    )

private fun DshMcpDraft.toServer(): DshMcpServer {
    val n = name.trim()
    if (remote) {
        return DshMcpServer(name = n, transport = DSH_MCP_HTTP, url = url.trim(), headers = parseDshPairs(headers, ':'), disabled = disabled)
    }
    val words = splitDshCommand(command)
    return DshMcpServer(
        name = n, transport = DSH_MCP_STDIO,
        command = words.firstOrNull().orEmpty(), args = words.drop(1),
        env = parseDshPairs(env, '='), cwd = cwd.trim(), disabled = disabled
    )
}

/** The bridge's checks (pkg/dsh/config.go validateMcp): the error it would give for [list], or null. */
private fun validateDshMcp(list: List<DshMcpServer>): String? {
    val seen = HashSet<String>()
    for (s in list) {
        if (!DSH_MCP_NAME.matches(s.name)) return L.dsh.mcp.mcpServerNamesMayOnlyUse(s.name)
        if (!seen.add(s.name)) return L.dsh.mcp.twoMcpServersAreNamedName(s.name)
        when (s.transport) {
            DSH_MCP_STDIO -> if (s.command.isBlank()) return L.dsh.mcp.mcpServerNameNeedsACommand(s.name)
            DSH_MCP_HTTP -> if (!s.url.startsWith("http://") && !s.url.startsWith("https://")) return "MCP server ${s.name} needs an http(s) URL"
            else -> return L.dsh.mcp.mcpServerNameTransportMustBe(s.name)
        }
    }
    return null
}

/**
 * Settings → DeepSeek Harness → MCP servers: the app's presets (its own MCP servers: browser, terminal, Android, notes,
 * Jarvis, REA…), the servers dsh mounts into every chat (on / off, edit, remove), and adding a remote or local server.
 * The bridge keeps the list (`/api/dsh/config`, saved whole); dsh reads it when it starts, so a change applies once dsh
 * restarts (by itself, on its next idle use). There is no live per-server state to show.
 */
@Composable
fun DshMcpPage(backend: ai.antigem.data.agent.dsh.DshChatBackend, onOpenRea: () -> Unit = {}, onOpenReaGroups: () -> Unit = {}) {
    val settings = backend.settings
    val scope = rememberCoroutineScope()
    val config by settings.config.collectAsState()
    val loadError by settings.error.collectAsState()
    val restartPending by settings.restartPending.collectAsState()
    val servers = config?.mcp.orEmpty()
    // never save before the list is known: a save replaces the whole list
    val loaded = config != null
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) } // the server a save runs for
    var draft by remember { mutableStateOf<DshMcpDraft?>(null) }
    var choosePlugin by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var showReaDialog by ai.antigem.ui.settings.rememberReaEditor()
    var toRemove by remember { mutableStateOf<DshMcpServer?>(null) }

    suspend fun reload() {
        loading = true
        withContext(Dispatchers.IO) { settings.load() }
        loading = false
    }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { reload() }

    /** Saves the whole [list]; [done] (main thread) gets the error, or null when saved. */
    fun saveList(list: List<DshMcpServer>, forName: String, done: (String?) -> Unit) {
        val invalid = validateDshMcp(list)
        if (invalid != null) {
            done(invalid)
            return
        }
        busy = forName
        // saveMcp turns the list into JSON before handing it on: keep that off the main thread
        scope.launch(Dispatchers.Default) {
            settings.saveMcp(list) { err ->
                busy = null
                done(err)
            }
        }
    }

    /** Adds [server], or puts it in the place of the server named [replaces]. */
    fun putServer(server: DshMcpServer, replaces: String?, done: (String?) -> Unit) {
        val current = settings.config.value?.mcp
        if (current == null) {
            done(settings.error.value ?: L.dsh.mcp.theSettingsAreNotLoadedYet)
            return
        }
        val list = if (replaces != null && current.any { it.name == replaces }) current.map { if (it.name == replaces) server else it }
        else current + server
        saveList(list, server.name, done)
    }

    fun setEnabled(srv: DshMcpServer, on: Boolean) {
        val current = settings.config.value?.mcp ?: return
        saveList(current.map { if (it.name == srv.name) it.copy(disabled = !on) else it }, srv.name) { err ->
            if (err == null) AppToastHelper.showToast(if (on) L.dsh.mcp.nameTurnedOn(srv.name) else L.dsh.mcp.nameTurnedOff(srv.name), ChatToastType.SUCCESS)
            else AppToastHelper.showToast(L.codex.mcp.couldNotChangeNameError(srv.name, err), ChatToastType.ERROR)
        }
    }

    fun removeServer(srv: DshMcpServer) {
        val current = settings.config.value?.mcp ?: return
        saveList(current.filter { it.name != srv.name }, srv.name) { err ->
            if (err == null) AppToastHelper.showToast(L.settings.extensions.removed(srv.name), ChatToastType.SUCCESS)
            else AppToastHelper.showToast(L.codex.mcp.couldNotRemoveMessage(err), ChatToastType.ERROR)
        }
    }

    val serverList = remember { BringIntoViewRequester() }
    val deviceId = currentMcpDeviceId()
    val deviceHeaders = mapOf(McpDeviceId.HEADER to deviceId)
    val bridge = ai.antigem.data.remote.AndroidLocalBridgeServer
    fun local(name: String, path: String) = DshMcpDraft(name = name, url = "http://127.0.0.1:${bridge.DEFAULT_PORT}$path", headers = dshHeaderLines(deviceHeaders))
    // the Network Interceptor preset only while it is on (Settings → Network Interceptor)
    val netcapOn by ai.antigem.data.netcap.NetcapFeature.active.collectAsState()
    ai.antigem.ui.settings.search.searchDependency(!netcapOn, "common.quickPresets", L.common.quickPresets) { it == "netcap.preset.title" }
    val presets = listOfNotNull(
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.customPluginMcp, page = "MCP"),
            L.common.customPluginMcp, L.common.pickAnInstalledPlugin, Icons.Outlined.Extension, null),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.pluginDeveloper, page = "MCP"),
            L.common.pluginDeveloper, L.codex.mcp.buildTestAntigemPlugins, Icons.Outlined.DeveloperMode, local(bridge.DEVELOPER_MCP_NAME, "/extension_developer")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.miniAppDeveloper, page = "MCP"),
            L.common.miniAppDeveloper, L.codex.mcp.buildTestSignMiniApps, Icons.Outlined.Apps, local(bridge.MINI_APP_DEVELOPER_MCP_NAME, "/mini_app_developer")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.browser, page = "MCP"),
            L.common.browser, L.common.controlTheInAppBrowser, Icons.Outlined.Language, local("browser_mcp", "/browser")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.terminal, page = "MCP"),
            L.common.terminal, L.codex.mcp.runCommandsInTheTerminal, Icons.Outlined.Terminal, local("terminal_mcp", "/terminal")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.codex.mcp.android, page = "MCP"),
            L.codex.mcp.android, L.codex.mcp.tapTypeReadThisPhone, Icons.Outlined.PhoneAndroid, local(bridge.ANDROID_AUTOMATION_MCP_NAME, "/android")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.netcap.preset.title, page = "MCP"),
            L.netcap.preset.title, L.netcap.preset.subtitle, Icons.Outlined.NetworkCheck, local(bridge.NETWORK_MCP_NAME, "/network")).takeIf { netcapOn },
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.notesToDos, page = "MCP"),
            L.common.notesToDos, L.codex.mcp.readEditYourNotes, Icons.Outlined.EditNote, local(bridge.NOTES_MCP_NAME, "/notes")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.jarvis, page = "MCP"),
            L.common.jarvis, L.codex.mcp.voiceControlOfThisApp, Icons.Outlined.RecordVoiceOver, local(bridge.JARVIS_MCP_NAME, "/jarvis")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.theme, page = "MCP"),
            L.common.theme, L.codex.mcp.createSwitchAppThemes, Icons.Outlined.Palette, local(bridge.THEME_MCP_NAME, "/theme")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.language, page = "MCP"),
            L.common.language, L.codex.mcp.translateTheAppAddLanguages, Icons.Outlined.Translate, local(bridge.LANGUAGE_MCP_NAME, "/language")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.pets.packs.mcpTitle, page = "MCP"),
            L.pets.packs.mcpTitle, L.pets.packs.mcpSub, Icons.Outlined.Pets, local(bridge.PET_MCP_NAME, "/pet")),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.stitch, page = "MCP"),
            L.common.stitch, L.codex.mcp.googleStitchUiDesignApiKey, Icons.Outlined.Palette,
            DshMcpDraft(name = "stitch", url = "https://stitch.googleapis.com/mcp", headers = "X-Goog-Api-Key: ")),
        // REA runs in the terminal's proot-distro Ubuntu; its tile picks the tool groups
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.settings.extensions.rea, page = "MCP"),
            L.settings.extensions.rea, L.codex.mcp.reverseEngineeringApkNative, Icons.Outlined.BugReport, null, rea = true),
        DshMcpPreset(Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.codex.mcp.customServer, page = "MCP")
            .searchTarget(SettingsSection.DSH_PAGE, L.settings.environment.pick, page = "MCP")
            .searchTarget(SettingsSection.DSH_PAGE, L.settings.environment.bearer, page = "MCP")
            .searchTarget(SettingsSection.DSH_PAGE, L.settings.environment.headerName, page = "MCP"),
            L.codex.mcp.customServer, L.codex.mcp.anyRemoteHttpOrLocalCommand, Icons.Outlined.Add, DshMcpDraft())
    )
    // REA servers: local servers running the rea-mcp launcher (name → env)
    val reaServers = remember(servers) {
        servers.filter { it.transport == DSH_MCP_STDIO && ReaManager.isReaCommand(it.command) }.associate { it.name to it.env }
    }
    if (showReaDialog && loaded && !loading) ai.antigem.ui.settings.ReaServerDialog(
        agent = L.common.deepseekHarness,
        existing = reaServers,
        takenNames = servers.map { it.name }.toSet(),
        canReplace = true,
        onDismiss = { showReaDialog = false },
        onSave = { name, env ->
            showReaDialog = false
            val old = settings.config.value?.mcp?.find { it.name == name }
            val server = (old ?: DshMcpServer(name = name)).copy(
                transport = DSH_MCP_STDIO, command = ReaManager.LAUNCHER, args = emptyList(), env = env, url = "", headers = emptyMap()
            )
            putServer(server, old?.name) { err ->
                if (err == null) AppToastHelper.showToast(L.settings.agents.saved(name), ChatToastType.SUCCESS)
                else AppToastHelper.showToast(L.codex.mcp.couldNotSaveMessage(err), ChatToastType.ERROR)
            }
        },
        onOpenRea = onOpenRea,
        onOpenGroups = onOpenReaGroups
    )
    if (choosePlugin) ai.antigem.ui.settings.WebViewExtensionMcpPicker(onDismiss = { choosePlugin = false }) { extension ->
        val m = ai.antigem.ui.browser.BrowserExtensionManager.instance
        draft = DshMcpDraft(name = m.mcpServerName(extension.id), url = m.mcpUrl(extension.id), headers = dshHeaderLines(deviceHeaders))
        choosePlugin = false
    }

    Column(
        Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ClaudeCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ai.antigem.ui.settings.ToolTarget(ai.antigem.domain.model.AgentKind.DSH)
                    Text(
                        L.dsh.mcp.serversAddedHereAreMountedInto,
                        fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                }
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                else IconButton(onClick = { scope.launch { reload() } }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
            }
            Spacer(Modifier.height(10.dp))
            ai.antigem.ui.settings.McpPresets(presets, servers.size, serverList, L.common.quickPresets,
                Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.common.quickPresets,
                    keywords = "add mcp server browser terminal custom local remote headers", page = "MCP")) { p ->
                val d = p.draft
                val name = d?.name.orEmpty()
                val added = if (p.rea) reaServers.isNotEmpty()
                    else name.isNotBlank() && servers.any { it.name == name || (bridge.isDeveloperMcpName(name) && bridge.isDeveloperMcpName(it.name)) }
                ai.antigem.ui.settings.McpPresetCell(
                    tag = p.tag,
                    name = p.name, subtitle = p.subtitle, icon = p.icon,
                    added = added, addedLabel = L.common.added,
                    // REA can be added more than once (different tool groups)
                    enabled = loaded && busy == null && (p.rea || !added),
                ) {
                    when {
                        p.rea -> showReaDialog = true
                        d == null -> choosePlugin = true
                        else -> draft = d
                    }
                }
            }
        }

        ClaudeCard {
            Text(L.codex.mcp.serversCount(servers.size), Modifier.bringIntoViewRequester(serverList), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            if (restartPending) {
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, tint = AppColors.warning, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        L.dsh.mcp.appliesWhenDeepseekHarnessRestartsIt,
                        fontSize = 11.5.sp, color = AppColors.warning
                    )
                }
            }
            loadError?.let { Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
            if (loaded && !loading && loadError == null && servers.isEmpty()) {
                Text(L.codex.mcp.noneYetAddOneFromThe, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(top = 4.dp))
            }
            servers.forEachIndexed { i, srv ->
                if (i > 0) ai.antigem.ui.settings.components.SettingsRule(0.dp)
                val isLocal = srv.transport == DSH_MCP_STDIO
                val where = if (isLocal) (listOf(srv.command) + srv.args).joinToString(" ") else srv.url
                val deviceIdOutdated = !isLocal && McpDeviceId.needsUpdate(srv.url, srv.headers, deviceId)
                ai.antigem.ui.settings.ConfiguredServer(
                    srv.name, isLocal, !srv.disabled,
                    when {
                        srv.disabled -> L.dsh.mcp.offNoChatGetsItsTools
                        deviceIdOutdated -> L.common.failed
                        restartPending -> L.dsh.mcp.appliesWhenDeepseekHarnessRestartsIt
                        else -> L.common.on
                    }, MaterialTheme.colorScheme.onSurfaceVariant,
                    where, null, busy == srv.name, busy == null && !loading, { on -> setEnabled(srv, on) }
                ) {
                    TextButton(onClick = {
                        val existing = srv.toDraft()
                        draft = if (deviceIdOutdated) existing.copy(
                            headers = dshHeaderLines(McpDeviceId.withCurrentHeader(srv.headers, deviceId)),
                            refreshDeviceId = true
                        ) else existing
                    }, enabled = busy == null) { Text(L.common.edit) }
                    IconButton(onClick = { toRemove = srv }, enabled = busy == null) {
                        Icon(Icons.Outlined.Delete, L.common.remove, tint = MaterialTheme.colorScheme.error)
                    }
                }
                if (deviceIdOutdated) McpDeviceIdWarning(Modifier.padding(top = 4.dp))
            }
        }
        ai.antigem.ui.settings.McpSetupLinks()
    }

    toRemove?.let { srv ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text(L.settings.agentSkills.removeName(srv.name), fontWeight = FontWeight.Bold) },
            text = { Text(L.dsh.mcp.deepseekHarnessChatsWillNoLonger) },
            confirmButton = {
                TextButton(onClick = { toRemove = null; removeServer(srv) }) { Text(L.common.remove, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text(L.common.cancel) } }
        )
    }

    draft?.let { d ->
        DshMcpServerDialog(d, takenNames = servers.map { it.name }.toSet(), onDismiss = { draft = null }) { saved, done ->
            var server = saved.toServer()
            if (d.refreshDeviceId && saved.remote) {
                val headers = McpDeviceId.editedHeaders(server.url, server.headers, deviceId)
                if (server.url == d.url.trim()) {
                    val existing = settings.config.value?.mcp?.firstOrNull { it.name == d.name && it.url == d.url && it.transport == DSH_MCP_HTTP }
                    if (existing == null) {
                        done(L.settings.mcpDeviceId.serverChanged)
                        return@DshMcpServerDialog
                    }
                    server = existing.copy(headers = headers)
                } else {
                    server = server.copy(headers = headers)
                }
            }
            putServer(server, if (saved.isNew) null else d.name) { err ->
                if (err == null) {
                    draft = null
                    AppToastHelper.showToast(L.settings.agents.saved(server.name), ChatToastType.SUCCESS)
                }
                done(err)
            }
        }
    }
}

@Composable
private fun DshMcpServerDialog(
    initial: DshMcpDraft,
    takenNames: Set<String>,
    onDismiss: () -> Unit,
    onSave: (DshMcpDraft, (String?) -> Unit) -> Unit
) {
    var d by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val name = d.name.trim()
    val nameTaken = initial.isNew && name in takenNames
    val nameBad = name.isNotEmpty() && !DSH_MCP_NAME.matches(name)
    val url = d.url.trim()
    val urlOk = url.startsWith("http://") || url.startsWith("https://")
    val ok = name.isNotEmpty() && !nameTaken && !nameBad && if (d.remote) urlOk else splitDshCommand(d.command).isNotEmpty()
    val dismiss = ai.antigem.ui.settings.toolDismiss(d != initial, saving, onDismiss)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (initial.isNew) L.codex.mcp.addAnMcpServer else L.codex.mcp.editName(initial.name), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (initial.refreshDeviceId && d.remote && McpDeviceId.isAppEndpoint(d.url)) {
                    Text(L.settings.mcpDeviceId.saveHint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                }
                OutlinedTextField(
                    d.name, { d = d.copy(name = it) }, label = { Text(L.common.name) }, singleLine = true, enabled = initial.isNew,
                    isError = nameTaken || nameBad, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text(if (nameTaken) L.dsh.mcp.anotherServerHasThisName else L.dsh.mcp.lettersDigitsAndUpTo32) }
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = d.remote, onClick = { d = d.copy(remote = true) }, label = { Text(L.codex.mcp.remoteHttp) })
                    FilterChip(selected = !d.remote, onClick = { d = d.copy(remote = false) }, label = { Text(L.codex.mcp.localCommand) })
                }
                Spacer(Modifier.height(4.dp))
                if (d.remote) {
                    OutlinedTextField(
                        d.url, { d = d.copy(url = it) }, label = { Text(L.common.url) }, singleLine = true,
                        isError = url.isNotEmpty() && !urlOk, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/mcp") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        d.headers, { d = d.copy(headers = it) }, label = { Text(L.codex.mcp.headersOnePerLineNameValue) },
                        minLines = 2, modifier = Modifier.fillMaxWidth()
                    )
                    McpEnvironmentPicker(AgentKind.DSH, d.headers,
                        Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP"), endpoint = d.url) { d = d.copy(headers = it) }
                } else {
                    OutlinedTextField(
                        d.command, { d = d.copy(command = it) }, label = { Text(L.common.command) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("npx -y @modelcontextprotocol/server-filesystem ~/projects") }
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        d.env, { d = d.copy(env = it) }, label = { Text(L.settings.targets.environment) },
                        minLines = 2, modifier = Modifier.fillMaxWidth()
                    )
                    McpEnvironmentPicker(AgentKind.DSH, d.env,
                        Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.settings.environment.pick,
                            hint = L.settings.environment.pickHint, page = "MCP")) { d = d.copy(env = it) }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        d.cwd, { d = d.copy(cwd = it) }, label = { Text(L.dsh.mcp.workingFolderOptional) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        L.dsh.mcp.itRunsOnTheServerWhere,
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                    )
                }
                saveError?.let {
                    Text(L.codex.mcp.couldNotSaveMessage(it), fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    saving = true
                    saveError = null
                    onSave(d) { err ->
                        saving = false
                        saveError = err
                    }
                },
                enabled = ok && !saving
            ) { Text(if (saving) L.common.saving else L.common.save) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(L.common.cancel) } }
    )
}
