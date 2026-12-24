package ai.antigem.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.remote.dto.AvailableCascadePluginDto
import ai.antigem.domain.model.McpServerSpec
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.settings.agents.AgentCard
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsForm
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.runtime.saveable.rememberSaveable
import ai.antigem.ui.components.MarkdownContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import ai.antigem.i18n.L

/** AGY-only installation paths. The standard MCP page owns presets and configured servers. */
@Composable
internal fun CascadeMcpCatalog(vm: ChatViewModel) {
    val plugins by vm.availableCascadePlugins.collectAsState()
    val loading by vm.isCascadePluginsLoading.collectAsState()
    val installing by vm.installingCascadePluginId.collectAsState()
    val servers by vm.mcpServers.collectAsState()
    val saving by vm.isMcpLoading.collectAsState()
    val error by vm.mcpErrorMessage.collectAsState()
    val status by vm.mcpStatusMessage.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var readme by remember { mutableStateOf<Pair<String, String>?>(null) }
    var choosePlugin by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<McpServerSpec?>(null) }
    val deviceId = currentMcpDeviceId()
    if (LocalSettingsReady.current) {
        LaunchedEffect(Unit) {
            if (servers.isEmpty() && !saving && !vm.isMcpRefreshing.value) vm.loadMcpServers()
        }
        LaunchedEffect(query) {
            if (query.isNotBlank()) kotlinx.coroutines.delay(250)
            vm.loadAvailableCascadePlugins(query)
        }
    }
    val canAdd = !saving && installing == null
    SettingsForm {
        part("add", "actions", "settings.dialog.addServer", "common.customPluginMcp") {
            SettingsCardRow {
                TextButton(
                    onClick = { draft = null; editing = true }, enabled = canAdd,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.AGY_MCP_CATALOG,
                        L.settings.dialog.addServer, keywords = "custom mcp stdio command cwd environment remote SSE headers JSON"),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(L.settings.dialog.addServer, Modifier.weight(1f))
                }
                ai.antigem.ui.settings.components.SettingsRule(56.dp)
                TextButton(
                    onClick = { choosePlugin = true }, enabled = canAdd,
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.AGY_MCP_CATALOG,
                        L.common.customPluginMcp, hint = L.common.pickAnInstalledPlugin),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Outlined.Extension, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(L.common.customPluginMcp, Modifier.weight(1f))
                }
            }
        }
        part("catalog", "search", "settings.cascadeMcpCatalog.searchMcpPackagesEGFirebase") {
            AgentCard {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.AGY_MCP_CATALOG,
                        L.settings.cascadeMcpCatalog.searchMcpPackagesEGFirebase, keywords = "marketplace install plugins"),
                    placeholder = { Text(L.settings.cascadeMcpCatalog.searchMcpPackagesEGFirebase, fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.isNotEmpty()) {{
                        IconButton({ query = "" }) { Icon(Icons.Outlined.Clear, L.common.clear) }
                    }} else null,
                    singleLine = true, shape = RoundedCornerShape(12.dp)
                )
                if (loading || saving) LinearProgressIndicator(Modifier.fillMaxWidth())
                McpNotice(error, status, vm::clearMcpStatus)
                if (plugins.isEmpty() && error == null) {
                    Text(if (loading) L.settings.cascadeMcpCatalog.loadingAvailableMcpCatalog
                        else L.settings.cascadeMcpCatalog.noMcpPackagesFoundMatchingSearchquery(query),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        plugins.distinctBy { it.id.ifBlank { it.title } }.forEach { plugin ->
            part("package:${plugin.id.ifBlank { plugin.title }}", "package") {
                CascadePluginCard(
                    plugin = plugin,
                    isInstalled = servers.any { it.name.equals(plugin.id, true) || it.name.equals(plugin.title, true) },
                    isInstalling = installing == plugin.id,
                    canInstall = canAdd && !loading,
                    onInstall = { vm.installCascadeMcpPlugin(plugin) },
                    onViewReadme = { readme = plugin.title to plugin.readme }
                )
            }
        }
    }
    if (!LocalSettingsPresented.current) return
    if (choosePlugin) WebViewExtensionMcpPicker(onDismiss = { choosePlugin = false }) { plugin ->
        draft = antigravityPluginMcpSpec(plugin.id, servers, deviceId)
        choosePlugin = false
        editing = true
    }
    if (editing) AddEditMcpServerDialog(
        initialSpec = draft,
        onDismiss = { editing = false; draft = null },
        onSave = { spec, rawJson ->
            vm.saveMcpServer(spec, rawJson)
            editing = false
            draft = null
        }
    )
    readme?.let { (title, url) ->
        ReadmePreviewDialog(L.settings.cascadeMcpCatalog.titleDocumentation(title), url) { readme = null }
    }
}

@Composable
private fun CascadePluginCard(
    plugin: AvailableCascadePluginDto,
    isInstalled: Boolean,
    isInstalling: Boolean,
    canInstall: Boolean,
    onInstall: () -> Unit,
    onViewReadme: () -> Unit
) {
    SettingsCardRow {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plugin.title,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (plugin.trustLevel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = plugin.trustLevel,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = L.settings.cascadeMcpCatalog.idId(plugin.id),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Install or Installed badge
                if (isInstalled) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                            Text(L.common.installed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                } else {
                    Button(
                        onClick = onInstall,
                        enabled = canInstall && !isInstalling,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(L.common.install, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(
                text = plugin.description,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )

            // Transport type info & Readme button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val commands = plugin.local?.commands.orEmpty()
                val remoteTemplate = plugin.remote?.template
                if (commands.isNotEmpty()) {
                    val cmd = commands.values.firstOrNull()?.template
                    Text(
                        text = listOf(L.settings.dialog.stdio, cmd?.command.orEmpty(), cmd?.args.orEmpty().take(2).joinToString(" ")).joinToString(" "),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else if (remoteTemplate != null) {
                    Text(
                        text = L.codex.mcp.remoteHttp + " · " + remoteTemplate.serverUrl,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (plugin.readme.isNotBlank()) {
                    TextButton(
                        onClick = onViewReadme,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(L.settings.cascadeMcpCatalog.readme, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun ReadmePreviewDialog(
    title: String,
    readmeUrl: String,
    onDismiss: () -> Unit
) {
    var content by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(readmeUrl) {
        coroutineScope.launch {
            isLoading = true
            error = null
            try {
                val text = withContext(Dispatchers.IO) {
                    val conn = URL(readmeUrl).openConnection()
                    conn.connectTimeout = 8000
                    conn.readTimeout = 8000
                    conn.getInputStream().bufferedReader().use { it.readText() }
                }
                content = text
            } catch (e: Exception) {
                error = L.settings.cascadeMcpCatalog.failedToLoadReadmeMessage(e.message)
            } finally {
                isLoading = false
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.82f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (isLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    } else if (error != null) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = error ?: L.settings.cascadeMcpCatalog.error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                        }
                    } else if (!content.isNullOrBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            MarkdownContent(content = content ?: "")
                        }
                    }
                }
            }
        }
    }
}
