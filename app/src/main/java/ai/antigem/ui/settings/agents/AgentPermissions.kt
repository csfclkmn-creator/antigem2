package ai.antigem.ui.settings.agents

import ai.antigem.data.remote.AgyHubClient
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private const val ASK_COMMAND = "CASCADE_COMMANDS_AUTO_EXECUTION_OFF"
private const val AUTO_COMMAND = "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER"
private const val ASK_FILE = "AGENT_SETTING_POLICY_ASK"
private const val ALLOW_FILE = "AGENT_SETTING_POLICY_ALLOW"
private const val DENY_FILE = "AGENT_SETTING_POLICY_DENY"

private data class Preset(val title: String, val outcome: String, val command: String, val files: String)
private fun presets() = listOf(
    Preset(L.settings.dialog.defaultMode, L.settings.dialog.terminalCommandsRequireConfirmationFiles, ASK_COMMAND, ASK_FILE),
    Preset(L.settings.dialog.fullMachineMode, L.settings.dialog.terminalCommandsRequireConfirmationFull, ASK_COMMAND, ALLOW_FILE),
    Preset(L.settings.dialog.turboMode, L.settings.dialog.fullAutoRunTerminalCommandsExecute, AUTO_COMMAND, ALLOW_FILE)
)

@Composable
internal fun AgentPermissions(vm: ChatViewModel, section: SettingsSection, open: (SettingsSection) -> Unit) {
    val settings by vm.globalSecuritySettings.collectAsState()
    val loading by vm.isGlobalSettingsLoading.collectAsState()
    val error by vm.globalSettingsError.collectAsState()
    if (LocalSettingsReady.current) LaunchedEffect(vm) {
        if (!vm.isGlobalSettingsLoading.value && !vm.isProjectsLoading.value) vm.loadSecurityAndProjectSettings()
    }
    AgentColumn {
        AgentCard {
            Text(L.settings.agents.permissionScope(agentLocation()))
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (error != null) Text(L.settings.dialog.couldNotRetrieveDaemonPermissionsAnd(error ?: L.settings.dialog.rpcConnectionFailed), color = MaterialTheme.colorScheme.error)
            else if (settings == null) Text(L.settings.dialog.connectingToAgyHubLoadingPermissions)
            TextButton(enabled = !loading, onClick = { vm.loadSecurityAndProjectSettings() }) {
                Text(if (error == null) L.common.refresh else L.settings.dialog.retryConnection)
            }
        }
        val current = settings ?: return@AgentColumn
        when (section) {
            SettingsSection.COMMANDS -> {
                DirectoryLinks(
                    SettingsSection.AGY_RULES to Icons.Outlined.Security,
                    SettingsSection.AGY_PROJECTS to Icons.Outlined.Folder,
                    SettingsSection.AGY_APPROVAL to Icons.Outlined.Schedule, open = open
                )
                SettingsGroupLabel(L.settings.agents.review)
                val edits by vm.requireApprovalForFileEdits.collectAsState(initial = null)
                ReviewPolicy(current, edits, { vm.updateGlobalArtifactReviewMode(it) },
                    { vm.updateGlobalSecurityPreset(it.command, it.files) },
                    { vm.updateGlobalCustomTerminalPolicy(it) }, { vm.updateGlobalCustomFileAccessPolicy(it) },
                    { vm.updateGlobalTerminalSandbox(it) }, { vm.setRequireApprovalForFileEdits(it) })
            }
            SettingsSection.AGY_RULES -> PermissionRules(current,
                { action, pattern, decision -> vm.addGlobalPermissionGrant(action, pattern, decision) },
                { rule, decision -> vm.changeGlobalPermissionGrantDecision(rule, decision) },
                { vm.removeGlobalPermissionGrant(it) })
            SettingsSection.AGY_PROJECTS -> ProjectPolicies(vm.projectsList.collectAsState().value,
                vm.isProjectsLoading.collectAsState().value, { vm.setProjectInheritGlobal(it) },
                { project, preset -> vm.updateProjectPreset(project, preset.command, preset.files) })
            SettingsSection.AGY_APPROVAL -> {
                val scope by vm.defaultApprovalScope.collectAsState(initial = null)
                SearchableSetting(SettingsSection.AGY_APPROVAL, L.settings.dialog.defaultApprovalScope,
                    hint = L.settings.dialog.whenYouClickApproveOnA, keywords = "approve once chat workspace remember") {
                    SettingsCardRow {
                        SettingsGroupLabel(L.settings.dialog.defaultApprovalScope)
                        Text(L.settings.dialog.whenYouClickApproveOnA, Modifier.padding(horizontal = 16.dp))
                        listOf(
                            Triple("PERMISSION_SCOPE_ONCE", L.settings.dialog.runOnce, L.settings.dialog.singleCall),
                            Triple("PERMISSION_SCOPE_CONVERSATION", L.settings.dialog.thisChat, L.settings.dialog.currentSession),
                            Triple("PERMISSION_SCOPE_WORKSPACE", L.common.workspace, L.common.always)
                        ).forEach { (id, label, outcome) ->
                            PolicyOption(label, outcome, scope == id) { vm.setDefaultApprovalScope(id) }
                        }
                    }
                }
            }
            else -> Unit
        }
    }
}

@Composable
private fun PolicyOption(title: String, outcome: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = choose)
        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RadioButton(selected, onClick = null)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(outcome, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ReviewPolicy(
    current: AgyHubClient.GlobalUserSettings, edits: Boolean?,
    review: (String) -> Unit, preset: (Preset) -> Unit, terminal: (String) -> Unit,
    files: (String) -> Unit, sandbox: (Boolean) -> Unit, edit: (Boolean) -> Unit
) {
    val options = presets()
    val selected = options.find { it.command == current.autoExecutionPolicy && it.files == current.nonWorkspaceFileAccessPolicy }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val custom = expanded || selected == null
    val target = ai.antigem.ui.settings.search.LocalSettingsSearchNav.current?.target
    LaunchedEffect(target?.token) {
        if (target?.row in listOf("settings.dialog.terminalCommandExecution", "settings.dialog.filesOutsideWorkspace")) expanded = true
    }
    SearchableSetting(SettingsSection.COMMANDS, L.settings.dialog.artifactReviewPolicy,
        hint = L.settings.dialog.controlsWhetherTheAssistantAsksYou, keywords = "approve documents plans turbo") {
        SettingsCardRow {
            SettingsGroupLabel(L.settings.dialog.artifactReviewPolicy)
            val auto = current.artifactReviewMode.contains("TURBO", ignoreCase = true)
            PolicyOption(L.settings.dialog.alwaysAsk, L.settings.dialog.suspendsAndRequestsYourApprovalBefore, !auto) { review("ARTIFACT_REVIEW_MODE_ALWAYS") }
            PolicyOption(L.settings.dialog.autoTurbo, L.settings.dialog.editsAndCreatesDocumentsImmediately, auto) { review("ARTIFACT_REVIEW_MODE_TURBO") }
        }
    }
    SearchableSetting(SettingsSection.COMMANDS, L.settings.dialog.securityPresets,
        hint = L.settings.dialog.controlsTerminalCommandExecutionAndFile, keywords = "auto run turbo full machine permissions") {
        SettingsCardRow {
            SettingsGroupLabel(L.settings.dialog.securityPresets)
            options.forEach {
                PolicyOption(it.title, it.outcome, !custom && selected == it) { expanded = false; preset(it) }
            }
            PolicyOption(L.settings.dialog.customGranularMode, L.settings.dialog.configureTerminalCommandExecutionAnd, custom) { expanded = true }
            if (custom) {
                SettingsRule()
                SearchableSetting(SettingsSection.COMMANDS, L.settings.dialog.terminalCommandExecution) {
                    SettingsChoice(L.settings.dialog.terminalCommandExecution, current.autoExecutionPolicy,
                        listOf(ASK_COMMAND to L.settings.dialog.askEveryTime, AUTO_COMMAND to L.settings.dialog.autoRunEager), terminal)
                }
                SearchableSetting(SettingsSection.COMMANDS, L.settings.dialog.filesOutsideWorkspace) {
                    SettingsChoice(L.settings.dialog.filesOutsideWorkspace, current.nonWorkspaceFileAccessPolicy,
                        listOf(ASK_FILE to L.settings.agents.ask, ALLOW_FILE to L.common.allow, DENY_FILE to L.settings.agents.deny), files)
                }
            }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.COMMANDS, L.settings.dialog.terminalSandboxIsolation,
            hint = L.settings.dialog.isolatesCommandsInASandboxWithout, keywords = "safe secure container commands") {
            SettingsSwitch(L.settings.dialog.terminalSandboxIsolation, current.enableTerminalSandbox, sandbox,
                hint = L.settings.dialog.isolatesCommandsInASandboxWithout)
        }
        SettingsRule()
        SearchableSetting(SettingsSection.COMMANDS, L.settings.dialog.reviewFileEditsWrites,
            hint = L.settings.dialog.promptForConfirmationBeforeAssistant, keywords = "approve confirm changes") {
            SettingsSwitch(L.settings.dialog.reviewFileEditsWrites, edits == true, edit, enabled = edits != null,
                hint = L.settings.dialog.promptForConfirmationBeforeAssistant)
        }
    }
}

@Composable
private fun ProjectPolicies(
    projects: List<AgyHubClient.ProjectItem>, loading: Boolean, inherit: (AgyHubClient.ProjectItem) -> Unit,
    setOverride: (AgyHubClient.ProjectItem, Preset) -> Unit
) {
    SearchableSetting(SettingsSection.AGY_PROJECTS, L.settings.dialog.projectOverridesInheritance,
        hint = L.settings.dialog.projectsCanInheritTheGlobalPolicy, keywords = "per workspace policy repo") {
        AgentCard {
            Text(L.settings.dialog.projectOverridesInheritance, style = MaterialTheme.typography.titleMedium)
            Text(L.settings.dialog.projectsCanInheritTheGlobalPolicy)
            if (loading) LinearProgressIndicator()
            else if (projects.isEmpty()) Text(L.settings.dialog.noWorkspaceProjectsRegisteredYetOn)
        }
    }
    projects.forEach { project ->
        SettingsCardRow {
            SettingsGroupLabel(project.name.ifBlank { project.id })
            if (project.name.isNotBlank()) Text(project.id, Modifier.padding(horizontal = 16.dp))
            CheckedSetting(L.settings.dialog.inheritsGlobal, project.isInheritingGlobal) {
                if (!project.isInheritingGlobal) inherit(project)
            }
            if (!project.isInheritingGlobal && presets().none {
                    it.command == project.autoExecutionPolicy && it.files == project.fileAccessPolicy
                }) SettingsGroupLabel(L.settings.dialog.customOverride)
            presets().forEach { option ->
                PolicyOption(option.title, option.outcome, !project.isInheritingGlobal &&
                    option.command == project.autoExecutionPolicy && option.files == project.fileAccessPolicy) { setOverride(project, option) }
            }
        }
    }
}
