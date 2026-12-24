package ai.antigem.ui.claude

import ai.antigem.ui.settings.components.*
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.claude.ClaudeAccountManager
import ai.antigem.data.agent.claude.ClaudeStatus
import ai.antigem.data.agent.claude.ClaudeChatBackend
import ai.antigem.data.agent.claude.ClaudeConfigManager
import ai.antigem.data.agent.claude.ClaudePreferences
import ai.antigem.theme.QuotaAmber
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import ai.antigem.ui.components.ClaudeAccent
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ai.antigem.i18n.L
import ai.antigem.ui.components.label
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role

/** Pages of the Claude Code settings. */
enum class ClaudeSettingsPage(private val titleText: () -> String, private val subtitleText: () -> String) {
    ACCOUNT({ L.common.accountCli }, { L.claude.settings.signInPlanUsageInstallAnd }),
    DEFAULTS({ L.claude.settings.chatDefaults }, { L.claude.settings.modelEffortThinkingPermissionModeOutput }),
    PROVIDERS({ L.settings.agents.provider }, { L.claude.settings.openrouterKimiAndOtherAnthropic }),
    PERMISSIONS({ L.claude.settings.permissionRules }, { L.claude.settings.whatClaudeMayDoWithoutAsking }),
    MCP({ L.common.mcpServers }, { L.claude.settings.toolsClaudeCanCall }),
    PLUGINS({ L.common.plugins }, { L.claude.settings.installedPluginsCatalogAndMarketplaces }),
    SKILLS({ L.common.skills }, { L.claude.settings.addSkillsFromGithubUpdateOr }),
    MEMORY({ L.claude.settings.memory }, { L.claude.settings.instructionsClaudeMdAndTheNotes }),
    ADVANCED({ L.claude.settings.advanced }, { L.claude.settings.editClaudeSettingsJsonDirectly })
;
    val title: String get() = titleText()
    val subtitle: String get() = subtitleText()
}

/** Holder passed from the ViewModel into settings. */
class ClaudeSettingsDeps(
    val account: ClaudeAccountManager,
    val config: ClaudeConfigManager,
    val backend: ClaudeChatBackend,
    val prefs: ClaudePreferences
)

/** One Claude page. The Settings host owns the title and both Back paths, including search. */
@Composable
fun ClaudeSettingsScreen(
    deps: ClaudeSettingsDeps,
    page: ClaudeSettingsPage,
    onOpenRea: () -> Unit = {},
    onOpenReaGroups: () -> Unit = {},
    onDefaults: () -> Unit = {}
) {
    val context = LocalContext.current
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) {
        deps.config.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) {
        deps.account.messages.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
    }
    // the plugin catalog is a lazy list of its own (thousands of entries); every other page scrolls as a whole
    if (page == ClaudeSettingsPage.PLUGINS) {
        ClaudePluginsPage(deps)
        return
    }
    Column(
        Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (page == ClaudeSettingsPage.ACCOUNT) ai.antigem.ui.settings.agents.AgentTarget(L.common.claudeCode)
        if (page == ClaudeSettingsPage.PERMISSIONS) {
            ai.antigem.ui.settings.SettingsRowGroup(listOf(
                ai.antigem.ui.settings.SettingsRowItem(Icons.Outlined.Tune, ai.antigem.ui.settings.home.homeAccents()[0],
                    ClaudeSettingsPage.DEFAULTS.title, onClick = onDefaults)
            ))
        }
        when (page) {
            ClaudeSettingsPage.ACCOUNT -> AccountPage(deps)
            ClaudeSettingsPage.DEFAULTS -> DefaultsPage(deps)
            ClaudeSettingsPage.PROVIDERS -> ProvidersPage(deps)
            ClaudeSettingsPage.PERMISSIONS -> PermissionsPage(deps)
            ClaudeSettingsPage.MCP -> ClaudeMcpPage(deps, onOpenRea, onOpenReaGroups)
            ClaudeSettingsPage.PLUGINS -> Unit
            ClaudeSettingsPage.SKILLS -> ai.antigem.ui.settings.AgentSkillsPanel(ai.antigem.domain.model.AgentKind.CLAUDE)
            ClaudeSettingsPage.MEMORY -> MemoryPage(deps)
            ClaudeSettingsPage.ADVANCED -> AdvancedPage(deps)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Hint(text: String) {
    Text(text, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
}

@Composable
internal fun ToolHint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ======================================================================== Account & CLI

@Composable
private fun AccountPage(deps: ClaudeSettingsDeps) {
    val status by deps.account.status.collectAsState()
    val statusError by deps.account.statusError.collectAsState()
    val usage by deps.account.usage.collectAsState()
    val busy by deps.account.isBusy.collectAsState()
    val job by deps.config.cliJob.collectAsState()
    val state by deps.account.state.collectAsState()
    val providers by deps.backend.providers.collectAsState()
    var showLogin by remember { mutableStateOf(false) }

    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) {
        deps.account.refreshStatus()
        deps.account.refreshUsage(force = true)
    }

    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.claude.settings.claudeCodeCli, keywords = "install update version", page = "ACCOUNT"
    )) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(L.claude.settings.claudeCodeCli, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { deps.account.refreshStatus() }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
        }
        when (state) {
            ClaudeStatus.CHECKING -> Text(L.common.checking, fontSize = 12.5.sp)
            ClaudeStatus.BRIDGE_OFFLINE, ClaudeStatus.BRIDGE_OUTDATED, ClaudeStatus.ERROR -> {
                Text(state.label, color = state.dotColor, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                statusError?.let { Hint(it) }
            }
            ClaudeStatus.NOT_INSTALLED -> Text(L.claude.settings.claudeCodeNotFoundOnThis, fontSize = 12.5.sp, color = state.dotColor)
            else -> {
                Text(status?.version ?: L.common.installed, fontSize = 13.sp)
                status?.bin_path?.let { Hint(it) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val running = job?.running == true
            if (state == ClaudeStatus.NOT_INSTALLED) {
                Button(onClick = { deps.config.startCliJob("install") }, enabled = !running,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.claude.settings.installClaudeCode) }
            } else if (status?.installed == true) {
                OutlinedButton(onClick = { deps.config.startCliJob("update") }, enabled = !running) { Text(L.common.checkForUpdates) }
            }
            if (running) CircularProgressIndicator(Modifier.size(20.dp).align(Alignment.CenterVertically), strokeWidth = 2.dp)
        }
        job?.let { j -> ai.antigem.ui.settings.agents.AgentJob(j.kind, j.running, j.exit_code, j.log) }
    }

    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.common.account, hint = L.claude.settings.signInWithYourClaudeSubscription,
        keywords = "sign in login logout email subscription", page = "ACCOUNT"
    )) {
        Text(L.common.account, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        val auth = status?.auth
        if (auth?.loggedIn == true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(ClaudeAccent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Text((auth.email?.firstOrNull()?.uppercaseChar() ?: '✻').toString(), color = ClaudeAccent, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(auth.email ?: L.common.signedIn, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Hint(listOfNotNull(auth.subscriptionType?.let { L.claude.settings.planValue(it.replaceFirstChar { c -> c.uppercase() }) },
                        auth.authMethod?.let { L.settings.agents.via(it) }).joinToString(" · "))
                }
                var confirmSignOut by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { confirmSignOut = true }, enabled = !busy) { Text(L.common.signOut, color = QuotaRed) }
                if (confirmSignOut) {
                    ai.antigem.ui.agents.ConfirmSignOutDialog(
                        ai.antigem.domain.model.AgentKind.CLAUDE.label(), auth.email,
                        onConfirm = { deps.account.logout() }, onDismiss = { confirmSignOut = false }
                    )
                }
            }
        } else {
            Hint(
                if (state == ClaudeStatus.SIGNED_OUT && providers.any { it.models.isNotEmpty() }) L.common.notSignedInCustomApiConfigured
                else L.claude.settings.signInWithYourClaudeSubscription
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = { showLogin = true }, enabled = !state.isBlocking && state != ClaudeStatus.CHECKING && (!busy || state == ClaudeStatus.SIGNING_IN),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                Text(if (state == ClaudeStatus.SIGNING_IN) L.claude.settings.signingIn else L.common.signIn)
            }
        }
    }

    val usageRefreshing by deps.account.isRefreshingUsage.collectAsState()
    val usageError by deps.account.usageError.collectAsState()
    val usageUpdatedAt by deps.account.usageUpdatedAt.collectAsState()
    if (usage != null || usageRefreshing || usageError != null) {
        ClaudeCard(Modifier.searchableSetting(
            SettingsSection.CLAUDE_PAGE, L.claude.settings.planUsage, keywords = "limits quota weekly rate", page = "ACCOUNT"
        )) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L.claude.settings.planUsage, fontWeight = FontWeight.Bold)
                    Hint(
                        when {
                            usageRefreshing -> L.common.updating
                            usageUpdatedAt > 0 -> L.claude.settings.updatedSimpledateformat(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(usageUpdatedAt)))
                            else -> ""
                        }
                    )
                }
                if (usageRefreshing) CircularProgressIndicator(Modifier.padding(12.dp).size(20.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                else IconButton(onClick = { deps.account.refreshUsage(force = true) }) { Icon(Icons.Outlined.Refresh, L.claude.settings.refreshUsage) }
            }
            usageError?.let { Text(L.claude.settings.couldNotUpdateValue(it), fontSize = 12.sp, color = QuotaRed) }
            val u = usage ?: return@ClaudeCard
            val rl = u.rate_limits
            if (rl == null || !u.rate_limits_available) {
                Hint(L.claude.settings.planLimitsAreNotAvailableFor)
            } else {
                rl.five_hour?.let { UsageBar(L.claude.settings.n5HourLimit, (it.utilization ?: 0.0) / 100.0, formatReset(it.resets_at)) }
                Spacer(Modifier.height(8.dp))
                rl.seven_day?.let { UsageBar(L.claude.settings.weeklyLimitAllModels, (it.utilization ?: 0.0) / 100.0, formatReset(it.resets_at)) }
                // a model's own weekly share (Fable on Max), on top of the all-models limit
                ai.antigem.data.agent.claude.ClaudeQuotaGroups.scopedLimits(rl).forEach {
                    Spacer(Modifier.height(8.dp))
                    UsageBar(L.settings.agents.weekly(it.name), it.used, formatReset(it.resetsAt))
                }
            }
        }
    }

    if (status?.installed == true) {
        val jobRunning = job?.running == true
        ai.antigem.ui.agents.AgentUninstallCard(
            agentName = L.common.claudeCode,
            jobRunning = jobRunning,
            uninstalling = jobRunning && job?.kind == "uninstall",
            loadInfo = { deps.config.uninstallInfo() },
            onConfirmUninstall = { deleteData -> deps.config.startCliJob("uninstall", deleteData) },
            modifier = Modifier.searchableSetting(
                SettingsSection.CLAUDE_PAGE,
                L.claude.settings.uninstallClaudeCode,
                keywords = "uninstall remove delete free storage",
                page = "ACCOUNT"
            )
        )
    }

    if (showLogin) ClaudeLoginDialog(deps.account) { showLogin = false }
}

// ======================================================================== Chat defaults

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DefaultsPage(deps: ClaudeSettingsDeps) {
    val settings by deps.config.settings.collectAsState()
    val models by deps.backend.modelInfos.collectAsState()
    val styles by deps.backend.outputStyles.collectAsState()
    val voiceLang by deps.prefs.voiceLanguage.collectAsState()
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) {
        deps.config.loadSettings()
        if (models.isEmpty()) deps.backend.refreshInfo(force = false)
    }
    val s = settings ?: JsonObject(emptyMap())
    fun str(key: String) = (s[key] as? JsonPrimitive)?.content
    val model = str("model") ?: "default"
    val effort = str("effortLevel")
    val thinking = (s["alwaysThinkingEnabled"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: true
    val style = str("outputStyle") ?: "default"
    // no default in settings.json: new chats start in Auto
    val mode = deps.config.defaultMode()?.takeIf { it != "bypassPermissions" } ?: "auto"

    if (settings == null) {
        ClaudeCard {
            Text(deps.config.settingsError.collectAsState().value ?: L.claude.settings.loadingSettings)
            TextButton(onClick = { deps.config.loadSettings() }) { Text(L.common.retry) }
        }
        return
    }
    Hint(L.claude.settings.theseApplyToNewClaudeChats)
    ai.antigem.ui.settings.components.SettingsGroupLabel(L.settings.agents.reasoning)

    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.claude.settings.defaultModel, keywords = "opus sonnet haiku new chats", page = "DEFAULTS"
    )) {
        SectionTitle(L.claude.settings.defaultModel)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val options = models.map { it.value to it.displayName.ifBlank { it.value } }.ifEmpty { listOf("default" to L.common.default) }
            options.forEach { (value, label) ->
                ControlChip(label, highlighted = value == model, color = if (value == model) ClaudeAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    onClick = { deps.config.setValue("model", if (value == "default") null else JsonPrimitive(value)) })
            }
        }
        val levels = models.find { it.value == model }?.supportedEffortLevels ?: models.firstOrNull()?.supportedEffortLevels.orEmpty()
        if (levels.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SearchableSetting(SettingsSection.CLAUDE_PAGE, L.claude.settings.defaultEffort, keywords = "reasoning level", page = "DEFAULTS") {
                SectionTitle(L.claude.settings.defaultEffort)
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (listOf<String?>(null) + levels).forEach { level ->
                    ControlChip(effortLabel(level), highlighted = level == effort,
                        color = if (level == effort) ClaudeAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        onClick = { deps.config.setValue("effortLevel", level?.let { JsonPrimitive(it) }) })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.searchableSetting(
            SettingsSection.CLAUDE_PAGE, L.common.thinking, hint = L.claude.settings.reasonBeforeAnswering, keywords = "extended reasoning", page = "DEFAULTS"
        ).toggleRowSemantics(thinking, { deps.config.setValue("alwaysThinkingEnabled", JsonPrimitive(it)) })) {
            Column(Modifier.weight(1f)) {
                SectionTitle(L.common.thinking)
                Hint(L.claude.settings.reasonBeforeAnswering)
            }
            Switch(checked = thinking, onCheckedChange = { deps.config.setValue("alwaysThinkingEnabled", JsonPrimitive(it)) },
                colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary), modifier = Modifier.mergedIntoRow())
        }
    }

    ai.antigem.ui.settings.components.SettingsGroupLabel(L.settings.agents.newChats)
    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.claude.settings.defaultPermissionMode, keywords = "auto accept edits plan approval", page = "DEFAULTS"
    )) {
        SectionTitle(L.claude.settings.defaultPermissionMode)
        Spacer(Modifier.height(6.dp))
        ClaudeChatBackend.PERMISSION_MODES.forEach { (value, label) ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).selectable(selected = value == mode, role = Role.RadioButton) { deps.config.setDefaultMode(value) }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                androidx.compose.material3.RadioButton(selected = value == mode, onClick = { deps.config.setDefaultMode(value) }, modifier = Modifier.mergedIntoRow())
                Column {
                    Text(label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Hint(permissionModeDescription(value))
                }
            }
        }
    }

    if (styles.isNotEmpty()) {
        ClaudeCard(Modifier.searchableSetting(
            SettingsSection.CLAUDE_PAGE, L.claude.settings.outputStyle, hint = L.claude.settings.howClaudeWritesItsReplies,
            keywords = "explanatory learning reply format", page = "DEFAULTS"
        )) {
            SectionTitle(L.claude.settings.outputStyle)
            Hint(L.claude.settings.howClaudeWritesItsReplies)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                styles.forEach { st ->
                    ControlChip(st, highlighted = st.equals(style, true),
                        color = if (st.equals(style, true)) ClaudeAccent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                        onClick = { deps.config.setValue("outputStyle", if (st == "default") null else JsonPrimitive(st)) })
                }
            }
        }
    }

    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.claude.settings.dictationLanguage, hint = L.claude.settings.languageCodeForVoiceInputIn,
        keywords = "voice speech locale", page = "DEFAULTS"
    )) {
        SectionTitle(L.claude.settings.dictationLanguage)
        Hint(L.claude.settings.languageCodeForVoiceInputIn)
        Spacer(Modifier.height(6.dp))
        var lang by androidx.compose.runtime.saveable.rememberSaveable(voiceLang) { mutableStateOf(voiceLang) }
        ai.antigem.ui.settings.agents.AgentEditGuard(lang != voiceLang) { lang = voiceLang }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(lang, { lang = it.trim() }, singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = { deps.prefs.setVoiceLanguage(lang.ifBlank { "en" }) }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.common.save) }
        }
    }
}

// ======================================================================== Permission rules

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionsPage(deps: ClaudeSettingsDeps) {
    val settings by deps.config.settings.collectAsState()
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { deps.config.loadSettings() }
    var newRule by remember { mutableStateOf("") }
    var behavior by remember { mutableStateOf("allow") }
    var removing by remember { mutableStateOf<Pair<String, String>?>(null) }
    ai.antigem.ui.settings.agents.AgentEditGuard(newRule.isNotBlank()) { newRule = "" }
    removing?.let { (decision, rule) ->
        AlertDialog(onDismissRequest = { removing = null },
            title = { Text(L.settings.dialog.deleteRule) },
            text = { Text(L.settings.agents.confirmRule(rule)) },
            confirmButton = { TextButton(onClick = { deps.config.removeRule(decision, rule); removing = null }) { Text(L.common.remove) } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(L.common.cancel) } })
    }
    if (settings == null) {
        ClaudeCard {
            Text(deps.config.settingsError.collectAsState().value ?: L.claude.settings.loadingSettings)
            TextButton(onClick = { deps.config.loadSettings() }) { Text(L.common.retry) }
        }
        return
    }
    Text(L.settings.agents.projectHint)
    deps.config.settingsPath.collectAsState().value.takeIf { it.isNotBlank() }?.let { Hint(it) }

    // Claude Code's command sandbox: the safe way to have fewer prompts (Bypass is never used by this app)
    val sandbox by deps.config.sandbox.collectAsState()
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { deps.config.loadSandbox() }
    ClaudeCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.searchableSetting(
                SettingsSection.CLAUDE_PAGE, L.claude.settings.sandboxCommands, hint = L.claude.settings.runClaudesShellCommandsInAn,
                keywords = "isolation safe shell bash", page = "PERMISSIONS"
            ).toggleRowSemantics(sandbox?.enabled == true, { deps.config.setSandboxEnabled(it) }, enabled = sandbox?.available == true)
        ) {
            Column(Modifier.weight(1f)) {
                SectionTitle(L.claude.settings.sandboxCommands)
                Hint(
                    when {
                        sandbox == null -> L.claude.settings.checkingWhetherTheSandboxCanRun
                        sandbox?.available == true -> L.claude.settings.runClaudesShellCommandsInAn
                        else -> L.claude.settings.notAvailableHereValueAutoMode(sandbox?.reason ?: L.claude.settings.unknownReason)
                    }
                )
            }
            Switch(
                checked = sandbox?.enabled == true,
                enabled = sandbox?.available == true,
                onCheckedChange = { deps.config.setSandboxEnabled(it) },
                colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.mergedIntoRow()
            )
        }
    }

    Hint(L.claude.settings.rulesUseTheCliSyntaxBash)
    ClaudeCard(Modifier.searchableSetting(
        SettingsSection.CLAUDE_PAGE, L.claude.settings.addARule, hint = L.claude.settings.rulesUseTheCliSyntaxBash,
        keywords = "permission allow deny ask", page = "PERMISSIONS"
    )) {
        SectionTitle(L.claude.settings.addARule)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(newRule, { newRule = it }, singleLine = true, placeholder = { Text(L.claude.settings.bashNpmRunTest) }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("allow" to QuotaGreen, "ask" to QuotaAmber, "deny" to QuotaRed).forEach { (b, c) ->
                ControlChip(when (b) { "allow" -> L.common.allow; "ask" -> L.settings.agents.ask; else -> L.settings.agents.deny }, highlighted = behavior == b, color = if (behavior == b) c else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), onClick = { behavior = b })
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                deps.config.addRule(behavior, newRule)
                newRule = ""
            }, enabled = newRule.isNotBlank(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) { Text(L.common.add) }
        }
    }
    listOf("allow" to L.claude.settings.allowedWithoutAsking, "ask" to L.claude.settings.alwaysAsk, "deny" to L.claude.settings.neverAllowed).forEach { (b, title) ->
        val rules = deps.config.rules(b)
        ClaudeCard {
            SectionTitle("$title (${rules.size})")
            if (rules.isEmpty()) Hint(L.claude.settings.noRules)
            rules.forEach { rule ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(rule, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { removing = b to rule }) { Icon(Icons.Outlined.Delete, L.common.remove, tint = QuotaRed.copy(alpha = 0.8f)) }
                }
            }
        }
    }
}

