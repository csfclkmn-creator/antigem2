package ai.antigem.ui.claude

import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.claude.ClaudePluginAction
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

// ======================================================================== Plugins

@Composable
internal fun ClaudePluginsPage(deps: ClaudeSettingsDeps) {
    val data by deps.config.plugins.collectAsState()
    val failure by deps.config.pluginLoadError.collectAsState()
    val ops by deps.config.pluginOps.collectAsState()
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target
    var pending by remember { mutableStateOf<ai.antigem.ui.settings.PluginRemoval?>(null) }
    pending?.let { request ->
        ai.antigem.ui.settings.ConfirmToolRemoval(request.name, request.warning, { pending = null }) {
            pending = null
            request.remove()
        }
    }
    var tab by androidx.compose.runtime.saveable.rememberSaveable {
        mutableIntStateOf(when (target?.row) {
            "claude.settings.discover" -> 1
            "claude.settings.marketplaces", "claude.settings.addAMarketplace" -> 2
            else -> 0
        })
    }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var marketSource by remember { mutableStateOf("") }
    ai.antigem.ui.settings.agents.AgentEditGuard(marketSource.isNotBlank()) { marketSource = "" }
    var addingMarket by remember { mutableStateOf<String?>(null) }
    // Marketplaces tab: the marketplace whose plugins are shown under it, and the filter of that list
    var expandedMarket by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var marketQuery by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var namesBeforeAdd by remember { mutableStateOf<Set<String>>(emptySet()) }
    var scrollToMarket by remember { mutableStateOf<String?>(null) }
    // a repository Claude couldn't add as a marketplace: offer the "Set up with AI" request (the CLI's error is a toast)
    var aiSetup by remember { mutableStateOf<String?>(null) }
    var lastFailed by remember { mutableStateOf<String?>(null) }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { deps.config.loadPlugins() }
    // the field empties once the marketplace add has finished, and the marketplace just added opens with its
    // plugins (the list is reloaded before the action ends), so they can be installed right there
    LaunchedEffect(ops) {
        addingMarket?.let { src ->
            if (src !in ops) {
                val markets = data?.marketplaces.orEmpty()
                val added = markets.firstOrNull { it.name !in namesBeforeAdd } ?: markets.firstOrNull { sameMarketSource(it, src) }
                added?.let { expandedMarket = it.name; marketQuery = ""; scrollToMarket = it.name }
                if (added == null) { aiSetup = src; lastFailed = src } else lastFailed = null
                addingMarket = null
                marketSource = ""
            }
        }
    }

    // the catalog has thousands of plugins: search once typing pauses, off the main thread
    // rows are keyed by plugin id: a marketplace that lists a plugin twice would crash the list
    val available = remember(data) { data?.plugins?.available.orEmpty().distinctBy { it.key } }
    val searchIndex = remember(available) { available.map { p -> "${p.name}\n${p.description}\n${p.category.orEmpty()}".lowercase() } }
    var results by remember { mutableStateOf(available) }
    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query, available) {
        searching = true
        if (query.isNotBlank()) kotlinx.coroutines.delay(300)
        val q = query.trim().lowercase()
        results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            if (q.isEmpty()) available else available.filterIndexed { i, _ -> searchIndex[i].contains(q) }
        }
        searching = false
    }

    val tabs: @Composable () -> Unit = {
        ai.antigem.ui.settings.agents.AgentCard {
            ai.antigem.ui.settings.ToolTarget(ai.antigem.domain.model.AgentKind.CLAUDE, project = null)
            ai.antigem.ui.settings.PluginChoices(tab, { tab = it },
                listOf(L.common.installed, L.claude.settings.discover, L.claude.settings.marketplaces),
                listOf(
                    Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.common.installed, page = "PLUGINS"),
                    Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.claude.settings.discover, keywords = "catalog store search", page = "PLUGINS"),
                    Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.claude.settings.marketplaces, page = "PLUGINS")
                )
            )
        }
    }
    Column(Modifier.fillMaxSize()) {
        val d = data
        if (d == null) {
            ai.antigem.ui.settings.agents.AgentColumn {
                tabs()
                ai.antigem.ui.settings.components.SettingsCardRow {
                    if (failure != null) {
                        Text(failure.orEmpty(), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                        TextButton({ deps.config.loadPlugins() }) { Text(L.common.retry) }
                    } else Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        ToolHint(L.claude.settings.loadingPluginsTheCatalogCanTake)
                    }
                }
            }
            return@Column
        }
        val installedIds = remember(d) { d.plugins.installed.map { it.key }.toSet() }
        // every marketplace's plugins (ids are name@marketplace), the installed ones included
        val byMarket = remember(d) {
            val availableIds = d.plugins.available.map { it.key }.toSet()
            (d.plugins.available + d.plugins.installed.filter { it.key !in availableIds })
                .distinctBy { it.key }
                .groupBy { it.key.substringAfter('@', "") }
                .mapValues { (_, list) -> list.sortedBy { it.name.lowercase() } }
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(scrollToMarket, d) {
            val name = scrollToMarket ?: return@LaunchedEffect
            val i = d.marketplaces.indexOfFirst { it.name == name }
            // the Marketplaces tab lists "about" and "add" first; only the opened marketplace has rows under it
            if (tab == 2 && i >= 0) listState.animateScrollToItem(3 + i)
            scrollToMarket = null
        }
        ai.antigem.ui.settings.search.SearchList(
            state = listState, spacing = 12.dp,
            keyFor = { if (it.row == "claude.settings.addAMarketplace") "add" else "tabs" }
        ) {
            item("tabs") {
                tabs()
                failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            when (tab) {
                0 -> {
                    if (d.plugins.installed.isEmpty()) item { ToolHint(L.claude.settings.noPluginsInstalledFindSomeIn) }
                    items(d.plugins.installed.size, key = { "i_${d.plugins.installed[it].key}_${d.plugins.installed[it].scope}_$it" }) { i ->
                        val p = d.plugins.installed[i]
                        val op = ops[p.key]
                        ClaudeCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name.ifBlank { p.key }, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                    ToolHint(listOfNotNull(p.version?.let { "v$it" }, p.scope, p.key.substringAfter('@', "").takeIf { it.isNotBlank() }).joinToString(" · "))
                                }
                                if (op != null) PluginProgress(op)
                                else if (p.enabled != null) Switch(
                                    checked = p.enabled,
                                    onCheckedChange = { deps.config.pluginAction(if (it) "enable" else "disable", ClaudePluginAction(plugin = p.key, scope = p.scope)) },
                                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                                    // TalkBack: which one this turns on or off
                                    modifier = Modifier.semantics { contentDescription = p.name.ifBlank { p.key } }
                                )
                            }
                            if (p.description.isNotBlank()) Text(p.description, fontSize = 11.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                            SettingsActions(Modifier.padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { deps.config.pluginAction("update", ClaudePluginAction(plugin = p.key)) }, enabled = op == null) { Text(L.common.update, fontSize = 12.sp) }
                                OutlinedButton(onClick = { pending = ai.antigem.ui.settings.PluginRemoval(p.key, L.settings.extensions.removeAgentPlugin(p.key)) { deps.config.pluginAction("uninstall", ClaudePluginAction(plugin = p.key, scope = p.scope)) } }, enabled = op == null) {
                                    Text(L.common.uninstall, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
                1 -> {
                    item(key = "search") { ai.antigem.ui.settings.agents.AgentCard {
                        OutlinedTextField(
                            query, { query = it }, singleLine = true,
                            placeholder = { Text(L.claude.settings.searchAvailablecountPlugins(available.size)) },
                            trailingIcon = { if (searching) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } }
                    // Keep the count, keys and rows on the same list when a search finishes.
                    val visibleResults = results
                    item(key = "count") { ToolHint(if (searching) L.claude.settings.searching else L.settings.targets.plugins(visibleResults.size)) }
                    items(visibleResults, key = { "a_" + it.key }) { p ->
                        val op = ops[p.key]
                        ClaudeCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                    ToolHint(listOfNotNull(p.category, p.key.substringAfter('@', "").takeIf { it.isNotBlank() }).joinToString(" · "))
                                }
                                when {
                                    op != null -> PluginProgress(op)
                                    p.key in installedIds -> Text(L.common.installed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                    else -> Button(onClick = { deps.config.pluginAction("install", ClaudePluginAction(plugin = p.key, scope = "user")) },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.common.install, fontSize = 12.sp) }
                                }
                            }
                            if (p.description.isNotBlank()) Text(p.description, fontSize = 11.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                        }
                    }
                }
                else -> {
                    item(key = "about") {
                        ToolHint(L.claude.settings.aMarketplaceIsACatalogOf)
                    }
                    item(key = "add") {
                        ClaudeCard(Modifier.searchableSetting(
                            SettingsSection.CLAUDE_PAGE, L.claude.settings.addAMarketplace, hint = L.claude.settings.githubOwnerRepoAGitUrl,
                            keywords = "plugin catalog repository", page = "PLUGINS"
                        )) {
                            Text(L.claude.settings.addAMarketplace, style = MaterialTheme.typography.titleMedium)
                            ToolHint(L.claude.settings.githubOwnerRepoAGitUrl)
                            lastFailed?.let { failed ->
                                ai.antigem.ui.settings.SetupWithAiLink(MaterialTheme.colorScheme.primary) { aiSetup = failed }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(marketSource, { marketSource = it.trim() }, singleLine = true, placeholder = { Text(L.settings.targets.repo) }, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                val adding = addingMarket != null
                                Button(onClick = {
                                    namesBeforeAdd = d.marketplaces.map { it.name }.toSet()
                                    addingMarket = marketSource
                                    deps.config.pluginAction("marketplace-add", ClaudePluginAction(source = marketSource))
                                }, enabled = marketSource.isNotBlank() && !adding, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                                    if (adding) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(L.common.add)
                                }
                            }
                        }
                    }
                    d.marketplaces.forEach { m ->
                        val plugins = byMarket[m.name].orEmpty()
                        val open = expandedMarket == m.name
                        item(key = "m_" + m.name) {
                            val op = ops[m.name]
                            ClaudeCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Row(
                                        Modifier.weight(1f).clickable { expandedMarket = if (open) null else m.name; marketQuery = "" },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(m.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                            ToolHint(listOfNotNull(L.settings.targets.plugins(plugins.size), listOfNotNull(m.repo, m.url, m.source).firstOrNull()).joinToString(" · "))
                                        }
                                        Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) L.claude.settings.hidePlugins else L.claude.settings.showPlugins)
                                    }
                                    if (op != null) PluginProgress(op)
                                    else {
                                        IconButton(onClick = { deps.config.pluginAction("marketplace-update", ClaudePluginAction(name = m.name)) }) {
                                            Icon(Icons.Outlined.Refresh, L.claude.settings.refreshCatalog)
                                        }
                                        IconButton(onClick = { pending = ai.antigem.ui.settings.PluginRemoval(m.name, L.settings.extensions.removeMarket(m.name)) { deps.config.pluginAction("marketplace-remove", ClaudePluginAction(name = m.name)) } }) {
                                            Icon(Icons.Outlined.Delete, L.common.remove, tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f))
                                        }
                                    }
                                }
                            }
                        }
                        if (open) {
                            // its plugins, to install right here (the same as from Discover)
                            if (plugins.size > 8) item(key = "mq_" + m.name) {
                                OutlinedTextField(marketQuery, { marketQuery = it }, singleLine = true, placeholder = { Text(L.claude.settings.searchPluginscountPluginsInName(plugins.size, m.name)) },
                                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp))
                            }
                            val q = marketQuery.trim().lowercase()
                            val shown = if (q.isEmpty()) plugins else plugins.filter { "${it.name}\n${it.description}\n${it.category.orEmpty()}".lowercase().contains(q) }
                            if (plugins.isEmpty()) item(key = "me_" + m.name) {
                                Box(Modifier.padding(start = 12.dp)) { ToolHint(L.claude.settings.noPluginsInThisMarketplaceYet) }
                            }
                            items(shown.size, key = { "mp_" + m.name + "_" + shown[it].key }) { j ->
                                val p = shown[j]
                                val pop = ops[p.key]
                                ClaudeCard(Modifier.padding(start = 12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(p.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            p.category?.let { ToolHint(it) }
                                        }
                                        when {
                                            pop != null -> PluginProgress(pop)
                                            p.key in installedIds -> Text(L.common.installed, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                                            else -> Button(onClick = { deps.config.pluginAction("install", ClaudePluginAction(plugin = p.key, scope = "user")) },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.common.install, fontSize = 12.sp) }
                                        }
                                    }
                                    if (p.description.isNotBlank()) Text(p.description, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    aiSetup?.let { src ->
        ai.antigem.ui.settings.SetupWithAiDialog(src, ai.antigem.domain.model.AgentKind.CLAUDE, L.claude.settings.claudeCodeFoundNoPluginMarketplace, ai.antigem.ui.settings.RepoSetupKind.PLUGINS) { aiSetup = null }
    }
}

/** Whether marketplace [m] is the one added from [source] (owner/repo, a GitHub URL or a git URL). */
private fun sameMarketSource(m: ai.antigem.data.agent.claude.ClaudeMarketplace, source: String): Boolean {
    fun norm(x: String) = x.trim().trimEnd('/').removeSuffix(".git").lowercase()
        .removePrefix("https://").removePrefix("http://").removePrefix("www.").removePrefix("github.com/")
    val src = norm(source)
    if (src.isEmpty()) return false
    return listOfNotNull(m.repo, m.url, m.source).map(::norm).any { it == src || it.endsWith("/$src") || src.endsWith("/$it") }
}

/** The running (or queued) action of one plugin / marketplace. */
@Composable
private fun PluginProgress(action: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(6.dp))
        Text(
            when (action) {
                "install" -> L.common.installing
                "uninstall" -> L.common.removing
                "enable" -> L.claude.settings.enabling
                "disable" -> L.claude.settings.disabling
                "update", "marketplace-update" -> L.common.updating
                "marketplace-remove" -> L.common.removing
                else -> L.common.working
            },
            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary
        )
    }
}

