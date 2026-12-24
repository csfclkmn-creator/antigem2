package ai.antigem.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import ai.antigem.i18n.L
import ai.antigem.ui.browser.BrowserExtension
import ai.antigem.ui.browser.PluginBridge
import ai.antigem.ui.browser.PluginRepo
import ai.antigem.ui.browser.PluginVersions
import ai.antigem.ui.browser.RepoPlugin
import ai.antigem.ui.browser.RepoPluginDetails
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** What one manifest permission means for the user; [sensitive] ones are shown with a warning. */
private data class PermissionInfo(val icon: ImageVector, val title: String, val text: String, val sensitive: Boolean)

private fun permissionInfo(name: String): PermissionInfo = when (name) {
    "antigemFiles" -> PermissionInfo(Icons.Outlined.Folder, L.settings.pluginDetails.permFilesTitle, L.settings.pluginDetails.permFilesText, true)
    "storage", "unlimitedStorage" -> PermissionInfo(Icons.Outlined.Storage, L.settings.pluginDetails.permStorageTitle, L.settings.pluginDetails.permStorageText, false)
    "alarms" -> PermissionInfo(Icons.Outlined.Schedule, L.settings.pluginDetails.permAlarmsTitle, L.settings.pluginDetails.permAlarmsText, false)
    "downloads" -> PermissionInfo(Icons.Outlined.Download, L.settings.pluginDetails.permDownloadsTitle, L.settings.pluginDetails.permDownloadsText, false)
    "scripting" -> PermissionInfo(Icons.Outlined.Code, L.settings.pluginDetails.permScriptingTitle, L.settings.pluginDetails.permScriptingText, true)
    "debugger" -> PermissionInfo(Icons.Outlined.BugReport, L.settings.pluginDetails.permDebuggerTitle, L.settings.pluginDetails.permDebuggerText, true)
    "cookies" -> PermissionInfo(Icons.Outlined.Cookie, L.settings.pluginDetails.permCookiesTitle, L.settings.pluginDetails.permCookiesText, true)
    "tabs" -> PermissionInfo(Icons.Outlined.Tab, L.settings.pluginDetails.permTabsTitle, L.settings.pluginDetails.permTabsText, false)
    "activeTab" -> PermissionInfo(Icons.Outlined.Tab, L.settings.pluginDetails.permActiveTabTitle, L.settings.pluginDetails.permActiveTabText, false)
    else -> PermissionInfo(Icons.Outlined.Extension, name, L.settings.pluginDetails.unknownPermission, false)
}

/** Site patterns that mean every website. */
private val ALL_SITES = setOf("<all_urls>", "*://*/*", "http://*/*", "https://*/*")

/** Host patterns may also sit in "permissions" (as the extension host reads them): split them out. */
private fun isHost(p: String) = p.contains("://") || p == "<all_urls>"

/** What an installed plugin asks for now (permissions, hosts, content-script pages), to show what an update adds. */
internal fun installedAsks(extension: BrowserExtension): Set<String> {
    val asks = extension.permissions.toMutableSet()
    if (extension.dirPath.isBlank() || ai.antigem.data.preferences.AuthPreferences.currentRemoteMode) return asks
    runCatching {
        val manifest = JSONObject(File(extension.dirPath, "manifest.json").readText())
        manifest.optJSONArray("host_permissions")?.let { a -> (0 until a.length()).forEach { asks += a.optString(it) } }
        val scripts = manifest.optJSONArray("content_scripts")
        if (scripts != null) for (i in 0 until scripts.length()) {
            val m = scripts.optJSONObject(i)?.optJSONArray("matches") ?: continue
            (0 until m.length()).forEach { asks += "content:" + m.optString(it) }
        }
    }
    return asks
}

/**
 * Who made a repository plugin, where it comes from and what it can do, read from its manifest through the IDE
 * bridge. The same dialog is the View screen and the question before an install or update ([askFirst]): its button
 * installs, updates or reinstalls with what it showed ([onInstall] gets the details the user saw).
 */
@Composable
fun PluginDetailsDialog(repo: PluginRepo, plugin: RepoPlugin, installed: BrowserExtension?, askFirst: Boolean, busy: Boolean,
                        onInstall: (RepoPluginDetails) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var details by remember(repo.label, plugin.path) { mutableStateOf<RepoPluginDetails?>(null) }
    var error by remember(repo.label, plugin.path) { mutableStateOf<String?>(null) }
    var before by remember(installed?.dirPath) { mutableStateOf<Set<String>?>(null) }
    var showTools by remember { mutableStateOf(false) }
    LaunchedEffect(repo.label, plugin.path) {
        runCatching { PluginBridge.repoDetails(repo.label, plugin.path) }
            .onSuccess { details = it }.onFailure { error = it.message ?: it.toString() }
    }
    LaunchedEffect(installed?.dirPath) { before = installed?.let { withContext(Dispatchers.IO) { installedAsks(it) } } }

    val comparison = installed?.let { PluginVersions.compare(plugin.version, it.version) }
    val isUpdate = comparison != null && comparison > 0
    val confirmLabel = when { installed == null -> L.common.install; isUpdate -> L.common.update; else -> L.common.reinstall }
    val title = when {
        !askFirst -> plugin.name
        isUpdate && installed != null -> L.browser.extensionManager.updateNameFromFromToTo(plugin.name, PluginVersions.label(installed.version), PluginVersions.label(plugin.version))
        else -> L.browser.extensionManager.installName(plugin.name)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PluginIcon(plugin.iconUrl, 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(details?.name?.ifBlank { null } ?: plugin.name, style = MaterialTheme.typography.titleSmall)
                        Text(PluginVersions.label(details?.version?.ifBlank { null } ?: plugin.version), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        (details?.id?.ifBlank { null } ?: plugin.id).takeIf { it.isNotBlank() }?.let {
                            Text(L.settings.pluginDetails.pluginId(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                val d = details
                when {
                    error != null -> Text(L.settings.pluginDetails.couldNotRead(error.orEmpty()), color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    d == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(L.settings.pluginDetails.readingThePlugin, style = MaterialTheme.typography.bodySmall)
                    }
                    else -> {
                        if (d.description.isNotBlank()) Text(d.description, style = MaterialTheme.typography.bodySmall)
                        InfoLine(Icons.Outlined.Person, L.settings.pluginDetails.madeBy, d.author.ifBlank { L.settings.pluginDetails.notStated })
                        if (d.owner.isNotBlank()) InfoLine(Icons.Outlined.Shield, L.settings.pluginDetails.listedBy, L.settings.pluginDetails.communityListedBy(d.owner, repo.slug))
                        val source = if (d.upstream.isNotBlank()) d.upstream.substringBefore('@') + " @ " + d.upstream.substringAfter('@').take(12)
                                     else repo.label + "/" + plugin.path
                        InfoLine(Icons.Outlined.Code, L.settings.pluginDetails.source, source)
                        if (d.license.isNotBlank()) InfoLine(Icons.Outlined.Info, L.settings.pluginDetails.license, d.license)
                        if (d.files > 0) InfoLine(Icons.Outlined.FolderZip, L.settings.pluginDetails.size,
                            L.settings.pluginDetails.filesCount(d.files) + " · " + android.text.format.Formatter.formatShortFileSize(context, d.bytes))
                        PluginLinks(d)
                        HorizontalDivider()
                        PermissionsSection(d, installed, before)
                        HorizontalDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Build, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Text(L.settings.pluginDetails.tools(d.tools.size), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (d.tools.isNotEmpty()) TextButton(onClick = { showTools = !showTools }) { Text(if (showTools) L.common.hide else L.common.show) }
                        }
                        if (showTools) Text(d.tools.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                        d.skills?.takeIf { it.isNotEmpty() }?.let { skills ->
                            InfoLine(Icons.Outlined.Description, L.settings.pluginDetails.skills(skills.size), skills.joinToString(", "))
                        }
                        Text(L.settings.pluginDetails.everyPluginNote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = details != null && (installed == null || before != null) && !busy, onClick = { details?.let(onInstall) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (askFirst) L.common.cancel else L.common.close) } }
    )
}

/** The permissions, websites and pages the plugin asks for; for an installed plugin, what this version adds. */
@Composable
private fun PermissionsSection(d: RepoPluginDetails, installed: BrowserExtension?, before: Set<String>?, complete: Boolean = true) {
    val names = d.permissions.filterNot(::isHost).distinct()
    val hosts = (d.hostPermissions + d.permissions.filter(::isHost)).distinct()
    Text(L.settings.pluginDetails.whatItCanDo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
    if (installed != null && before != null) {
        val added = ((names + hosts).filter { it !in before } +
            d.sites.filter { "content:$it" !in before }).distinct()
        Surface(color = if (added.isEmpty()) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                if (added.isEmpty()) Text(L.settings.pluginDetails.nothingNewInThisUpdate, style = MaterialTheme.typography.bodySmall)
                else {
                    Text(L.settings.pluginDetails.newInThisUpdate, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
                    Text(added.joinToString(", ") { if (isHost(it) || it in d.sites) it else permissionInfo(it).title },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
    if (complete && names.isEmpty() && hosts.isEmpty() && d.sites.isEmpty()) Text(L.settings.pluginDetails.noExtraPermissions, style = MaterialTheme.typography.bodySmall)
    names.forEach { name ->
        val info = permissionInfo(name)
        PermissionRow(info.icon, info.title, info.text, info.sensitive)
    }
    if (hosts.isNotEmpty()) {
        val all = hosts.any { it in ALL_SITES }
        PermissionRow(Icons.Outlined.Public, L.settings.pluginDetails.websites,
            if (all) L.settings.pluginDetails.allWebsites else hosts.joinToString(", "), sensitive = all)
    }
    if (d.sites.isNotEmpty()) {
        val all = d.sites.any { it in ALL_SITES }
        PermissionRow(Icons.Outlined.Language, L.settings.pluginDetails.runsOnPages,
            if (all) L.settings.pluginDetails.allWebsites else d.sites.joinToString(", "), sensitive = all)
    }
}

/** Opens the plugin on GitHub: its code, its repository's issues (to report a problem to its author), the author's page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PluginLinks(d: RepoPluginDetails) {
    val context = LocalContext.current
    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val links = listOfNotNull(
        d.sourceUrl.takeIf { it.isNotBlank() }?.let { Triple(Icons.Outlined.Code, L.settings.pluginDetails.codeOnGithub, it) },
        d.issuesUrl.takeIf { it.isNotBlank() }?.let { Triple(Icons.Outlined.BugReport, L.settings.pluginDetails.reportAnIssue, it) },
        d.authorUrl.takeIf { it.isNotBlank() }?.let { Triple(Icons.Outlined.Person, L.settings.pluginDetails.authorsPage, it) },
        d.homepage.takeIf { it.isNotBlank() && it != d.sourceUrl }?.let { Triple(Icons.Outlined.Public, L.settings.pluginDetails.homepage, it) }
    )
    if (links.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        links.forEach { (icon, label, url) ->
            AssistChip(onClick = { open(url) }, label = { Text(label) }, leadingIcon = { Icon(icon, null, Modifier.size(AssistChipDefaults.IconSize)) })
        }
    }
}

@Composable
private fun PermissionRow(icon: ImageVector, title: String, text: String, sensitive: Boolean) {
    val tint = if (sensitive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Icon(if (sensitive) Icons.Outlined.WarningAmber else icon, null, Modifier.size(18.dp), tint = tint)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = if (sensitive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InfoLine(icon: ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.Top) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun JSONObject.valuesOf(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.optString(it) }.filter { it.isNotBlank() }
}

private fun JSONObject.pluginInfo(installed: BrowserExtension? = null): RepoPluginDetails {
    val scripts = optJSONArray("content_scripts")
    val tools = optJSONArray("mcp_tools")
    val repo = installed?.source?.repo
    return RepoPluginDetails(
        id = optString("id"), name = optString("name"), version = optString("version"),
        description = optString("description"), author = optString("author"), license = optString("license"),
        owner = "", upstream = "", homepage = optString("homepage_url").takeIf { it.startsWith("https://") }.orEmpty(),
        permissions = (valuesOf("permissions") + installed?.permissions.orEmpty()).distinct(),
        hostPermissions = valuesOf("host_permissions"),
        sites = (0 until (scripts?.length() ?: 0)).flatMap { scripts?.optJSONObject(it)?.valuesOf("matches").orEmpty() }.distinct(),
        tools = (0 until (tools?.length() ?: 0)).mapNotNull { tools?.optJSONObject(it)?.optString("name") },
        skills = installed?.skills?.map { it.name }, files = 0, bytes = 0,
        sourceUrl = if (repo.isNullOrBlank()) "" else "https://github.com/$repo"
    )
}

@Composable
internal fun ZipReview(manifest: JSONObject, previous: BrowserExtension?, before: Set<String>?) {
    val incoming = remember(manifest) { manifest.pluginInfo() }
    Text(incoming.name, style = MaterialTheme.typography.titleMedium)
    if (incoming.id.isNotBlank()) Text(L.settings.pluginDetails.pluginId(incoming.id))
    if (incoming.author.isNotBlank()) InfoLine(Icons.Outlined.Person, L.settings.pluginDetails.madeBy, incoming.author)
    if (incoming.license.isNotBlank()) InfoLine(Icons.Outlined.Info, L.settings.pluginDetails.license, incoming.license)
    PermissionsSection(incoming, previous, before)
    Text(L.settings.pluginDetails.everyPluginNote, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun InstalledPluginDetails(plugin: BrowserExtension, close: () -> Unit) {
    val info by produceState<RepoPluginDetails?>(null, plugin) {
        value = withContext(Dispatchers.IO) {
            val root = File(plugin.dirPath)
            val manifest = if (plugin.dirPath.isBlank() || ai.antigem.data.preferences.AuthPreferences.currentRemoteMode) null
                else runCatching { JSONObject(File(root, "manifest.json").readText()) }.getOrNull()
            val data = (manifest ?: JSONObject()).pluginInfo(plugin)
            if (manifest == null) data else {
                val files = root.walkTopDown().onEnter { it.canonicalFile == it.absoluteFile }
                    .filter { it.isFile && it.canonicalFile == it.absoluteFile }
                runCatching {
                    var count = 0
                    var size = 0L
                    files.forEach { count++; size += it.length() }
                    data.copy(files = count, bytes = size)
                }.getOrDefault(data)
            }
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text(plugin.name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(L.settings.pluginDetails.pluginId(plugin.id))
            Text(PluginVersions.label(plugin.version))
            Text(if (plugin.needsApproval) L.settings.webViewExtensions.notApprovedNewInThisFolder
                else if (plugin.isEnabled) L.common.on else L.common.off)
            InfoLine(Icons.Outlined.Code, L.settings.pluginDetails.source, plugin.source?.let {
                listOf(it.repo, it.ref, it.path, it.commit).filter(String::isNotBlank).joinToString(" · ")
            } ?: plugin.dirPath)
            val d = info
            if (d == null) Text(L.common.loading) else {
                InfoLine(Icons.Outlined.Person, L.settings.pluginDetails.madeBy, d.author.ifBlank { L.settings.pluginDetails.notStated })
                InfoLine(Icons.Outlined.Info, L.settings.pluginDetails.license, d.license.ifBlank { L.settings.pluginDetails.notStated })
                if (d.files > 0) InfoLine(Icons.Outlined.FolderZip, L.settings.pluginDetails.size,
                    L.settings.pluginDetails.filesCount(d.files) + " · " + android.text.format.Formatter.formatShortFileSize(LocalContext.current, d.bytes))
                else Text(L.settings.extensions.partialManifest)
                PluginLinks(d)
                Text(L.settings.pluginDetails.tools(plugin.toolCount))
                if (d.tools.isNotEmpty()) Text(d.tools.joinToString(", "))
                Text(L.settings.pluginDetails.skills(plugin.skillCount))
                if (!d.skills.isNullOrEmpty()) Text(d.skills.joinToString(", "))
                PermissionsSection(d, null, null, complete = d.files > 0)
            }
        }
    }, confirmButton = { TextButton(close) { Text(L.common.close) } })
}
