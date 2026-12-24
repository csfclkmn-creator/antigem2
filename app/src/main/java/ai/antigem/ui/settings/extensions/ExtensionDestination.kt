package ai.antigem.ui.settings

import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.settings.navigation.SettingsNavigation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import ai.antigem.ui.settings.SettingsSection.*

@Composable
internal fun ExtensionDestination(vm: ChatViewModel, nav: SettingsNavigation, section: SettingsSection) {
    when (section) {
        WEBVIEW_EXTENSIONS, PLUGIN_REPOSITORIES -> WebViewExtensionsScreen(section, nav::open) {
            if (ai.antigem.domain.model.AgentKind.AGY in vm.enabledAgents.value) vm.refreshMcpServers()
        }
        PLUGIN_AUTHORS -> PluginAuthors()
        SLASH_COMMANDS -> CustomSlashCommandsScreen()
        MCP -> AntigravityServers(vm, nav)
        AGY_MCP_CATALOG -> CascadeMcpCatalog(vm)
        SKILLS_PLUGINS, AGY_PLUGINS -> AntigravityTools(vm, section == AGY_PLUGINS)
        else -> error("Unexpected extension section $section")
    }
}

@Composable
private fun AntigravityServers(vm: ChatViewModel, nav: SettingsNavigation) {
    AntigravityMcp(
        mcpServers = vm.mcpServers.collectAsState().value,
        isLoading = vm.isMcpLoading.collectAsState().value,
        isRefreshing = vm.isMcpRefreshing.collectAsState().value,
        refreshingServerName = vm.refreshingMcpServer.collectAsState().value,
        errorMessage = vm.mcpErrorMessage.collectAsState().value,
        statusMessage = vm.mcpStatusMessage.collectAsState().value,
        onClearStatus = { vm.clearMcpStatus() },
        onRefreshAll = { vm.refreshMcpServers() },
        onRefreshServer = { vm.refreshMcpServers(it) },
        onToggleServer = { name, enabled -> vm.toggleMcpServer(name, enabled) },
        onSaveServer = { spec, json -> vm.saveMcpServer(spec, json) },
        onDeleteServer = { vm.deleteMcpServer(it) },
        onOpenRea = { nav.openPrerequisite(SettingsSection.REA) },
        onOpenReaGroups = { nav.openPrerequisite(SettingsSection.REA_GROUPS) }
    )
}

@Composable
private fun AntigravityTools(vm: ChatViewModel, plugins: Boolean) {
    AntigravityLibrary(
        pluginsPage = plugins,
        skills = vm.allSkills.collectAsState().value,
        isSkillsLoading = vm.isSkillsLoading.collectAsState().value,
        skillsFilterScope = vm.skillsFilterScope.collectAsState().value,
        onSetSkillsFilterScope = { vm.setSkillsFilterScope(it) },
        onRefreshSkills = { vm.loadAllSkills() },
        installedPlugins = vm.installedPlugins.collectAsState().value,
        isInstalledPluginsLoading = vm.isInstalledPluginsLoading.collectAsState().value,
        onRefreshInstalledPlugins = { vm.loadAllInstalledPlugins() },
        googlePlugins = vm.googlePluginsCatalog.collectAsState().value,
        isGooglePluginsLoading = vm.isGooglePluginsLoading.collectAsState().value,
        installingGooglePluginId = vm.installingGooglePluginId.collectAsState().value,
        deletingPluginId = vm.deletingPluginId.collectAsState().value,
        onRefreshGooglePlugins = { vm.loadGooglePluginsCatalog() },
        onInstallGooglePlugin = { id, name -> vm.installGooglePlugin(id, name) },
        onDeletePlugin = { id, name -> vm.deleteInstalledPlugin(id, name) },
        statusMessage = vm.pluginActionStatusMessage.collectAsState().value,
        errorMessage = vm.pluginActionErrorMessage.collectAsState().value,
        onClearStatus = { vm.clearPluginActionStatus() },
    )
}
