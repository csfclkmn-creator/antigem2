package ai.antigem.ui.settings

import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import ai.antigem.data.remote.dto.BuildWithGooglePluginItemDto
import ai.antigem.data.remote.dto.InstalledPluginDto
import ai.antigem.data.remote.dto.SkillDefinitionDto
import ai.antigem.theme.*
import ai.antigem.ui.components.MarkdownContent
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.agents.AgentCard
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.data.skills.AgentSkillDto
import ai.antigem.data.skills.AgentSkillsClient
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import kotlinx.coroutines.launch
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun AntigravityLibrary(
    pluginsPage: Boolean,
    skills: List<SkillDefinitionDto>,
    isSkillsLoading: Boolean,
    skillsFilterScope: String,
    onSetSkillsFilterScope: (String) -> Unit,
    onRefreshSkills: () -> Unit,
    installedPlugins: List<InstalledPluginDto>,
    isInstalledPluginsLoading: Boolean,
    onRefreshInstalledPlugins: () -> Unit,
    googlePlugins: List<BuildWithGooglePluginItemDto>,
    isGooglePluginsLoading: Boolean,
    installingGooglePluginId: String?,
    deletingPluginId: String? = null,
    onRefreshGooglePlugins: () -> Unit,
    onInstallGooglePlugin: (String, String) -> Unit,
    onDeletePlugin: (String, String) -> Unit = { _, _ -> },
    statusMessage: String?,
    errorMessage: String?,
    onClearStatus: () -> Unit,
) {
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target
    var store by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(target?.row == "settings.skillsAndPlugins.store")
    }
    var selectedSkillForDetail by remember { mutableStateOf<SkillDefinitionDto?>(null) }
    var showSkillsFromGitHub by remember { mutableStateOf(false) }
    var showPluginFromGitHub by remember { mutableStateOf(false) }
    if (LocalSettingsReady.current) {
        LaunchedEffect(Unit) {
            onRefreshSkills()
            if (pluginsPage) onRefreshInstalledPlugins()
        }
        if (pluginsPage && store) LaunchedEffect(Unit) { onRefreshGooglePlugins() }
    }
    val header: @Composable () -> Unit = {
        AgentCard {
            ToolTarget(AgentKind.AGY)
            val message = errorMessage ?: statusMessage
            if (!message.isNullOrBlank()) {
                Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (errorMessage == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                TextButton(onClearStatus) { Text(L.common.dismiss) }
            }
            if (pluginsPage) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!store, { store = false }, label = { Text(L.common.installed) },
                        modifier = Modifier.searchableSetting(SettingsSection.AGY_PLUGINS, L.common.installed))
                    FilterChip(store, { store = true }, label = { Text(L.settings.skillsAndPlugins.store) },
                        modifier = Modifier.searchableSetting(SettingsSection.AGY_PLUGINS, L.settings.skillsAndPlugins.store,
                            keywords = "google official plugins catalog marketplace"))
                }
                if (!store) TextButton({ showPluginFromGitHub = true }, Modifier.fillMaxWidth().searchableSetting(
                    SettingsSection.AGY_PLUGINS, L.settings.skillsAndPlugins.installAPluginFromGithub,
                    hint = L.settings.skillsAndPlugins.antigravityOrClaudeCodePluginsWith, keywords = "repository plugin add")
                ) { Text(L.settings.skillsAndPlugins.installAPluginFromGithub) }
            } else {
                TextButton({ showSkillsFromGitHub = true }, Modifier.fillMaxWidth().searchableSetting(
                    SettingsSection.SKILLS_PLUGINS, L.settings.skillsAndPlugins.addSkillsFromGithub,
                    hint = L.settings.skillsAndPlugins.pickSkillsFromAnyRepositoryUpdate, keywords = "repository install skill update remove")
                ) { Text(L.settings.skillsAndPlugins.addSkillsFromGithub) }
            }
        }
    }
    when {
        !pluginsPage -> SkillsTabView(header, skills, isSkillsLoading, skillsFilterScope,
            onSetSkillsFilterScope, onRefreshSkills) { selectedSkillForDetail = it }
        store -> GooglePluginsStoreTabView(header, googlePlugins, isGooglePluginsLoading,
            installedPlugins, installingGooglePluginId, onRefreshGooglePlugins, onInstallGooglePlugin)
        else -> InstalledPluginsTabView(header, installedPlugins, isInstalledPluginsLoading, deletingPluginId,
            onRefreshInstalledPlugins, onDeletePlugin) { name ->
            selectedSkillForDetail = skills.find { it.name.equals(name, ignoreCase = true) }
        }
    }
    if (!LocalSettingsPresented.current) return
    if (showSkillsFromGitHub) {
        AgentSkillsDialog(AgentKind.AGY, L.settings.skillsAndPlugins.antigravitySkills) {
            showSkillsFromGitHub = false
            onRefreshSkills()
        }
    }
    if (showPluginFromGitHub) {
        AgyGitHubPluginDialog(
            accent = MaterialTheme.colorScheme.primary,
            onInstalled = { onRefreshInstalledPlugins(); onRefreshSkills() },
            onDismiss = { showPluginFromGitHub = false }
        )
    }

    // Detail Dialog for Skill Markdown
    selectedSkillForDetail?.let { skill ->
        if (skill.content.isBlank() && skill.path.isNotBlank()) {
            SkillMarkdown(skill.path, skill.name, skill.description) { selectedSkillForDetail = null }
        } else SkillDetailMarkdownDialog(
            skill = skill,
            onDismiss = { selectedSkillForDetail = null }
        )
    }
}

// ==================== TAB 1: SKILLS LIST & SCOPE ====================

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SkillsTabView(
    header: @Composable () -> Unit,
    skills: List<SkillDefinitionDto>,
    isLoading: Boolean,
    filterScope: String,
    onSetScope: (String) -> Unit,
    onRefresh: () -> Unit,
    onSkillClick: (SkillDefinitionDto) -> Unit
) {
    // the user's own skills folder (from the bridge): which listed skills can be turned off, and the ones already off
    // (Antigravity has no switch: a turned-off skill is moved aside, so Antigravity no longer lists it)
    val scope = rememberCoroutineScope()
    var userDir by remember { mutableStateOf("") }
    var userSkills by remember { mutableStateOf<List<AgentSkillDto>>(emptyList()) }
    var toggling by remember { mutableStateOf<String?>(null) }
    suspend fun loadUserSkills() {
        AgentSkillsClient.list(AgentKind.AGY).onSuccess { userDir = it.dir; userSkills = it.skills }
    }
    if (LocalSettingsReady.current) LaunchedEffect(skills) { loadUserSkills() }
    val prefix = userDir.trimEnd('/').let { if (it.isBlank()) "" else "$it/" }
    fun idOf(path: String): String? {
        val p = path.removePrefix("file://")
        return if (prefix.isNotEmpty() && p.startsWith(prefix)) p.removePrefix(prefix).substringBefore('/').takeIf { it.isNotBlank() } else null
    }
    val userIds = userSkills.map { it.id }.toSet()
    val offIds = userSkills.filter { !it.enabled }.map { it.id }.toSet()
    val shown = skills.filter { s -> idOf(s.path)?.let { it !in offIds } ?: true }
    val offSkills = if (filterScope == "WORKSPACE") emptyList() else userSkills.filter { !it.enabled }
    fun toggle(id: String, name: String, on: Boolean) {
        toggling = id
        scope.launch {
            AgentSkillsClient.setEnabled(AgentKind.AGY, id, on)
                .onSuccess {
                    AppToastHelper.showToast(if (on) L.settings.skillsAndPlugins.nameTurnedOnStartANew(name) else L.settings.skillsAndPlugins.nameTurnedOffNewChatsWont(name), ChatToastType.SUCCESS)
                }
                .onFailure { AppToastHelper.showToast(L.settings.skillsAndPlugins.couldNotChangeNameError(name, it.message.orEmpty()), ChatToastType.ERROR) }
            loadUserSkills()
            toggling = null
            onRefresh()
        }
    }

    SettingsList(spacing = SettingsGap) {
        item("header") { header() }
        item("filter") {
            AgentCard {
                Text(L.settings.extensions.scope, Modifier.searchableSetting(SettingsSection.SKILLS_PLUGINS,
                    L.settings.extensions.scope, keywords = "skill global project workspace all"), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("GLOBAL" to L.settings.skillsAndPlugins.globalDefault,
                        "WORKSPACE" to L.settings.skillsAndPlugins.projectWorkspace,
                        "ALL" to L.settings.skillsAndPlugins.all).forEach { (id, title) ->
                        FilterChip(filterScope == id, { onSetScope(id) }, label = { Text(title) })
                    }
                }
                TextButton(onRefresh, Modifier.searchableSetting(SettingsSection.SKILLS_PLUGINS, L.common.refresh),
                    enabled = !isLoading) { Text(L.common.refresh) }
            }
        }
        if (isLoading) item("loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!isLoading && shown.isEmpty() && offSkills.isEmpty()) item("empty") {
            AgentCard { Text(if (filterScope == "WORKSPACE") L.settings.skillsAndPlugins.noWorkspaceScopedSkillsAgentsSkills else L.settings.skillsAndPlugins.noSkillsDiscovered) }
        }
        items(shown.distinctBy { it.path.ifBlank { it.name } }, key = { "skill:" + it.path.ifBlank { it.name } }) { skill ->
            // a skill of the user's own folder can be turned off
            val id = idOf(skill.path)?.takeIf { it in userIds }
            SkillItemCard(
                skill = skill, onClick = { onSkillClick(skill) },
                enabled = if (id != null) true else null, busy = id != null && toggling == id,
                onToggle = id?.let { i -> { on: Boolean -> toggle(i, skill.name, on) } }
            )
        }
        items(offSkills, key = { "off_" + it.id }) { s ->
            SkillItemCard(
                skill = SkillDefinitionDto(path = s.path + "/SKILL.md", name = s.id, displayName = s.name, description = s.description),
                onClick = { onSkillClick(SkillDefinitionDto(path = s.path + "/SKILL.md", name = s.id, displayName = s.name, description = s.description)) }, enabled = false, busy = toggling == s.id,
                onToggle = { on -> toggle(s.id, s.name, on) }
            )
        }
    }
}

@Composable
private fun SkillItemCard(
    skill: SkillDefinitionDto,
    onClick: () -> Unit,
    enabled: Boolean? = null, // null: no switch (built-in, plugin and project skills)
    busy: Boolean = false,
    onToggle: ((Boolean) -> Unit)? = null
) {
    val categoryColor = MaterialTheme.colorScheme.primary
    val categoryBadgeText = when (skill.discoveryCategory) {
        "DISCOVERY_CATEGORY_BUILTIN" -> L.common.builtIn
        "DISCOVERY_CATEGORY_INSTALLED" -> L.settings.skillsAndPlugins.installedPlugin
        "DISCOVERY_CATEGORY_WORKSPACE" -> L.common.workspace
        else -> L.common.global
    }

    SettingsCardRow {
        Column(
            modifier = Modifier
                .fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (!skill.logo.isNullOrBlank()) {
                        AsyncImage(
                            model = skill.logo,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = categoryColor, modifier = Modifier.size(18.dp))
                    }

                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "/${skill.name}",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!skill.displayName.isNullOrBlank() && skill.displayName != skill.name) {
                                Text(
                                    text = "(${skill.displayName})",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (!skill.pluginName.isNullOrBlank()) {
                            Text(
                                text = L.settings.targets.source(skill.pluginName),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = categoryColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, categoryColor.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = categoryBadgeText,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = categoryColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (onToggle != null && enabled != null) {
                    Spacer(Modifier.width(6.dp))
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = L.common.working }, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else Switch(
                        checked = enabled, onCheckedChange = onToggle, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                        // TalkBack: which skill this turns on or off
                        modifier = Modifier.semantics { contentDescription = "/${skill.name}" }
                    )
                }
            }

            if (enabled == false) Text(
                L.settings.skillsAndPlugins.offKeptAsideAntigravityDoesntLoad,
                fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )

            Text(
                text = skill.description.ifBlank { L.settings.skillsAndPlugins.agentCapabilityInstructionsAndWorkflows },
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = skill.path.ifBlank { skill.discoveredIn },
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (enabled != false) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.settings.skillsAndPlugins.viewSkillMd, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ==================== TAB 2: INSTALLED PLUGINS ====================

@Composable
private fun InstalledPluginsTabView(
    header: @Composable () -> Unit,
    plugins: List<InstalledPluginDto>,
    isLoading: Boolean,
    deletingPluginId: String?,
    onRefresh: () -> Unit,
    onDeletePlugin: (String, String) -> Unit,
    onSkillClick: (String) -> Unit
) {
    // agy's plugin switches (~/.gemini/config/config.json, changed with `agy plugin enable|disable`)
    val scope = rememberCoroutineScope()
    var states by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var toggling by remember { mutableStateOf<String?>(null) }
    if (LocalSettingsReady.current) LaunchedEffect(plugins) { AgentSkillsClient.agyPluginStates().onSuccess { states = it } }
    SettingsList(spacing = SettingsGap) {
        item("header") { header() }
        item("refresh") {
            AgentCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.settings.skillsAndPlugins.installedBundlesExtensions, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onRefresh, enabled = !isLoading) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
                }
            }
        }
        if (isLoading) item("loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!isLoading && plugins.isEmpty()) item("empty") {
            AgentCard { Text(L.settings.skillsAndPlugins.noPluginBundlesInstalledInGemini) }
        }
        items(plugins.distinctBy { it.name }, key = { "bundle:" + it.name }) { plugin ->
            val title = plugin.displayName.ifBlank { plugin.name }
            InstalledPluginCard(
                plugin = plugin,
                isDeleting = deletingPluginId == plugin.name,
                onDelete = { onDeletePlugin(plugin.name, title) },
                onSkillClick = onSkillClick,
                enabled = states[plugin.name] != false,
                toggling = toggling == plugin.name,
                onToggle = { on ->
                    toggling = plugin.name
                    scope.launch {
                        AgentSkillsClient.setAgyPluginEnabled(plugin.name, on)
                            .onSuccess {
                                AppToastHelper.showToast(if (on) L.settings.skillsAndPlugins.nameTurnedOnStartANew(title) else L.settings.skillsAndPlugins.nameTurnedOffNewChatsWont(title), ChatToastType.SUCCESS)
                            }
                            .onFailure { AppToastHelper.showToast(L.settings.skillsAndPlugins.couldNotChangeNameError(title, it.message.orEmpty()), ChatToastType.ERROR) }
                        AgentSkillsClient.agyPluginStates().onSuccess { states = it }
                        toggling = null
                    }
                }
            )
        }
    }
}

@Composable
private fun InstalledPluginCard(
    plugin: InstalledPluginDto,
    isDeleting: Boolean,
    onDelete: () -> Unit,
    onSkillClick: (String) -> Unit,
    enabled: Boolean = true,
    toggling: Boolean = false,
    onToggle: ((Boolean) -> Unit)? = null
) {
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    if (showDeleteConfirmDialog && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text(L.settings.skillsAndPlugins.deletePlugin) },
            text = {
                Text(L.settings.targets.removePlugin(plugin.displayName.ifBlank { plugin.name }, plugin.name))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirmDialog = false
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.common.delete, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    SettingsCardRow {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (plugin.logo.isNotBlank()) {
                    AsyncImage(
                        model = plugin.logo,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Icon(Icons.Outlined.Extension, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                }

                Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = plugin.displayName.ifBlank { plugin.name },
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (plugin.version.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                            ) {
                                Text(
                                    text = "v${plugin.version}",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = plugin.name,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (plugin.isGlobal) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    ) {
                        Text(
                            text = L.common.global,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // off: agy keeps it installed but loads it in no chat
                if (onToggle != null) {
                    if (toggling) CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = L.common.working }, strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    else Switch(
                        checked = enabled, onCheckedChange = onToggle, enabled = !isDeleting, colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                        // TalkBack: which plugin this turns on or off
                        modifier = Modifier.semantics { contentDescription = plugin.displayName.ifBlank { plugin.name } }
                    )
                }

                IconButton(
                    onClick = { showDeleteConfirmDialog = true },
                    enabled = !isDeleting,
                    modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(32.dp)
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp).semantics { contentDescription = L.common.removing },
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Icon(
                            Icons.Outlined.Delete,
                            contentDescription = L.settings.skillsAndPlugins.deletePlugin2,
                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = plugin.description,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )

            // Exposed Skills
            if (plugin.skills.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = L.settings.targets.bundled(plugin.skills.size),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(plugin.skills) { s ->
                            AssistChip(
                                onClick = { onSkillClick(s.name) },
                                label = { Text("/${s.name}", fontSize = 11.sp, fontFamily = FontFamily.Monospace) },
                                leadingIcon = { Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(12.dp)) },
                                shape = RoundedCornerShape(6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== TAB 3: GOOGLE PLUGINS STORE ====================

@Composable
private fun GooglePluginsStoreTabView(
    header: @Composable () -> Unit,
    catalog: List<BuildWithGooglePluginItemDto>,
    isLoading: Boolean,
    installedPlugins: List<InstalledPluginDto>,
    installingPluginId: String?,
    onRefresh: () -> Unit,
    onInstall: (String, String) -> Unit
) {
    SettingsList(spacing = SettingsGap) {
        item("header") { header() }
        item("refresh") {
            AgentCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.settings.skillsAndPlugins.officialBuildWithGooglePlugins, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onRefresh, enabled = !isLoading) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
                }
            }
        }
        if (isLoading) item("loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (!isLoading && catalog.isEmpty()) item("empty") {
            AgentCard { Text(L.settings.skillsAndPlugins.noOfficialGooglePluginsCatalogAvailable) }
        }
        items(catalog.distinctBy { it.plugin?.uid ?: "" }, key = { "store:" + it.plugin?.uid.orEmpty() }) { item ->
            val p = item.plugin ?: return@items
            val isInstalled = installedPlugins.any { it.name.equals(p.uid, ignoreCase = true) }
            val isInstalling = installingPluginId == p.uid

            GoogleCatalogPluginCard(
                item = item,
                isInstalled = isInstalled,
                isInstalling = isInstalling,
                onInstall = { onInstall(p.uid, p.name) }
            )
        }
    }
}

@Composable
private fun GoogleCatalogPluginCard(
    item: BuildWithGooglePluginItemDto,
    isInstalled: Boolean,
    isInstalling: Boolean,
    onInstall: () -> Unit
) {
    val p = item.plugin ?: return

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
                            text = p.name,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (p.trustLevel.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            ) {
                                Text(
                                    text = p.trustLevel,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = p.uid,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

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
                        enabled = !isInstalling,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).height(32.dp)
                    ) {
                        if (isInstalling) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp).semantics { contentDescription = L.common.installing }, strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(L.common.install, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            Text(
                text = p.description,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )

            // Available versions or tool bindings
            if (item.versionShas.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = L.settings.skillsAndPlugins.versions,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                    )
                    Text(
                        text = item.versionShas.keys.take(3).joinToString(", ") + if (item.versionShas.size > 3) "..." else "",
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

// ==================== SKILL DETAIL MARKDOWN DIALOG ====================

@Composable
fun SkillDetailMarkdownDialog(
    skill: SkillDefinitionDto,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "/${skill.name}",
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.semantics { heading() }
                            )
                            if (!skill.displayName.isNullOrBlank()) {
                                Text(
                                    text = "• ${skill.displayName}",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                        Text(
                            text = skill.path.ifBlank { skill.discoveredIn },
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close)
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

                // Markdown Renderer
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    if (skill.content.isNotBlank()) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            MarkdownContent(content = skill.content)
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(L.settings.skillsAndPlugins.noMarkdownContentFoundInSkill, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}
