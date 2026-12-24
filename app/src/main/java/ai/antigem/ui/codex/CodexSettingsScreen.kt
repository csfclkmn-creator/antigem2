package ai.antigem.ui.codex

import ai.antigem.ui.settings.components.*
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.codex.CodexChatBackend
import ai.antigem.data.agent.codex.CodexLimitWindow
import ai.antigem.data.agent.codex.CodexPreferences
import ai.antigem.data.agent.codex.CodexState
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.components.label
import ai.antigem.ui.claude.ClaudeCard
import ai.antigem.ui.components.CodexAccent
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting

/** The pages of Settings → Codex (each opens from the Codex row list). */
enum class CodexSettingsPage(private val titleText: () -> String, private val subtitleText: () -> String) {
    ACCOUNT({ L.common.accountCli }, { L.codex.settings.signInWithChatgptInstallUpdate }),
    USAGE({ L.codex.settings.usageLimits }, { L.codex.settings.howMuchOfYourPlansLimits }),
    PROVIDERS({ L.settings.agents.provider }, { L.codex.providers.customProvidersSubtitle }),
    PERMISSIONS({ L.common.permissions }, { L.codex.settings.whatCodexAsksBeforeActingIn }),
    MCP({ L.common.mcpServers }, { L.codex.settings.toolsCodexCanCallPresetsAnd }),
    PLUGINS({ L.common.plugins }, { L.codex.settings.installPluginsFromCodexCatalogOr }),
    SKILLS({ L.common.skills }, { L.codex.settings.addSkillsFromGithubUpdateOr })
;
    val title: String get() = titleText()
    val subtitle: String get() = subtitleText()
}

/** One page of Settings → Codex. */
@Composable
fun CodexSettingsScreen(
    backend: CodexChatBackend,
    page: CodexSettingsPage = CodexSettingsPage.ACCOUNT,
    onOpenRea: () -> Unit = {},
    onOpenReaGroups: () -> Unit = {}
) {
    if (page == CodexSettingsPage.MCP) {
        CodexMcpPage(backend, onOpenRea, onOpenReaGroups)
        return
    }
    if (page == CodexSettingsPage.PLUGINS) {
        CodexPluginsPage(backend)
        return
    }
    if (page == CodexSettingsPage.PROVIDERS) {
        CodexProvidersPage(backend)
        return
    }
    if (page == CodexSettingsPage.SKILLS) {
        Column(
            Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ai.antigem.ui.settings.AgentSkillsPanel(ai.antigem.domain.model.AgentKind.CODEX)
        }
        return
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val state by backend.state.collectAsState()
    val status by backend.status.collectAsState()
    val account by backend.account.collectAsState()
    val providers by backend.providers.collectAsState()
    val limits by backend.rateLimits.collectAsState()
    val login by backend.login.collectAsState()
    val mode by backend.prefs.permissionMode.collectAsState()
    val job by backend.cliJob.collectAsState()
    val jobRunning = job?.running == true
    var loading by remember { mutableStateOf(false) }
    var restarting by remember { mutableStateOf(false) }
    val remote = ai.antigem.data.preferences.AuthPreferences.currentRemoteMode

    suspend fun reload() {
        loading = true
        backend.refreshStatus()
        loading = false
    }
    if (page == CodexSettingsPage.ACCOUNT && ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) {
        backend.refreshCliJob()
        reload()
    }
    if (page == CodexSettingsPage.ACCOUNT && ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(jobRunning) { if (!jobRunning && job != null) reload() }

    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }

    Column(
        Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (page == CodexSettingsPage.ACCOUNT) ai.antigem.ui.settings.agents.AgentTarget(L.common.codex)
        // ---- CLI (install, update, restart)
        if (page == CodexSettingsPage.ACCOUNT) ClaudeCard(Modifier.searchableSetting(
            SettingsSection.CODEX_PAGE, L.codex.settings.codexCli, hint = L.codex.settings.restartingEndsRepliesThatAreRunning,
            keywords = "install update restart version", page = "ACCOUNT"
        )) {
            Text(L.codex.settings.codexCli, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                listOfNotNull(status?.version?.let { L.codex.settings.codexValue(it) }, if (status?.running == true) L.common.running else if (status?.installed == true) L.codex.settings.startsWhenNeeded else null)
                    .joinToString(" · ").ifBlank { state.label },
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
            )
            status?.binary?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
            }
            if (state == CodexState.NOT_INSTALLED) {
                Spacer(Modifier.height(8.dp))
                Text(
                    if (status?.termux_package == true) L.codex.settings.codexIsNotInstalledOnThis
                    else L.codex.settings.codexIsNotInstalledOnThe,
                    fontSize = 12.5.sp, lineHeight = 17.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            SettingsActions {
                if (state == CodexState.NOT_INSTALLED) {
                    Button(
                        onClick = { backend.startCliJob("install") },
                        enabled = !jobRunning,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text(if (jobRunning) L.common.installing else L.codex.settings.installCodex) }
                } else {
                    OutlinedButton(onClick = { backend.startCliJob("update") }, enabled = !jobRunning, shape = RoundedCornerShape(12.dp)) {
                        Text(if (jobRunning) L.common.checking else L.common.checkForUpdates)
                    }
                    OutlinedButton(
                        onClick = {
                            restarting = true
                            backend.restartServer { err ->
                                restarting = false
                                ai.antigem.ui.components.AppToastHelper.showToast(
                                    err?.let { L.codex.settings.restartFailedValue(it) } ?: L.codex.settings.codexRestarted,
                                    if (err == null) ai.antigem.ui.components.ChatToastType.SUCCESS else ai.antigem.ui.components.ChatToastType.ERROR
                                )
                            }
                        },
                        enabled = !restarting && !jobRunning,
                        shape = RoundedCornerShape(12.dp)
                    ) { Text(if (restarting) L.common.restarting else L.common.restart) }
                }
                if (jobRunning || restarting) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = CodexAccent)
                }
            }
            job?.let { j -> ai.antigem.ui.settings.agents.AgentJob(j.kind, j.running, j.exit_code, j.log) }
            Text(
                L.codex.settings.restartingEndsRepliesThatAreRunning,
                fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), modifier = Modifier.padding(top = 8.dp)
            )
            status?.error?.takeIf { state != CodexState.READY }?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }

        // ---- account
        if (page == CodexSettingsPage.ACCOUNT) ClaudeCard {
            val apiKeyAuth = account?.isApiKey == true
            val usingCustomApi = account == null && state.isReadyViaApi(null, providers.any { it.models.isNotEmpty() })
            Row(verticalAlignment = Alignment.CenterVertically) {
                ai.antigem.ui.agents.AgentMark(AgentKind.CODEX, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.common.codex, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        when {
                            apiKeyAuth -> L.codex.settings.openaiApiKey
                            account != null -> listOfNotNull(account?.email, account?.plan?.replaceFirstChar { it.uppercase() }?.let { L.settings.agents.plan(it) }).joinToString(" · ").ifBlank { L.common.signedIn }
                            usingCustomApi -> L.common.notSignedInCustomApiConfigured
                            else -> state.label
                        },
                        fontSize = 12.sp,
                        color = when {
                            usingCustomApi -> MaterialTheme.colorScheme.onSurfaceVariant
                            state == CodexState.READY -> CodexAccent
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                }
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { scope.launch { reload() } }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
            }
            val l = login
            when {
                l != null -> {
                    Spacer(Modifier.height(10.dp))
                    if (l.code != null) {
                        Text(L.codex.settings.openTheLinkSignInWith, fontSize = 12.5.sp, lineHeight = 17.sp)
                        SelectionContainer {
                            Text(l.code, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = CodexAccent,
                                modifier = Modifier.padding(vertical = 8.dp))
                        }
                    } else {
                        Text(L.codex.settings.finishSigningInInYourBrowser, fontSize = 12.5.sp, lineHeight = 17.sp)
                    }
                    SettingsActions {
                        Button(
                            onClick = { open(l.url) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                        ) { Text(L.codex.settings.openSignInPage) }
                        TextButton(onClick = { backend.cancelLogin() }) { Text(L.common.cancel) }
                    }
                    Text(l.url, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                }
                state == CodexState.SIGNED_OUT || usingCustomApi || (state == CodexState.READY && apiKeyAuth) -> {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        L.codex.settings.signInWithTheChatgptAccount,
                        fontSize = 12.5.sp, lineHeight = 17.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    SettingsActions {
                        val signInModifier = if (apiKeyAuth) Modifier.searchableSetting(
                            SettingsSection.CODEX_PAGE, L.codex.settings.switchToChatgpt,
                            keywords = "login subscription switch account api key", page = "ACCOUNT"
                        ) else Modifier.searchableSetting(
                            SettingsSection.CODEX_PAGE, L.codex.settings.signInWithChatgpt,
                            keywords = "login subscription account", page = "ACCOUNT"
                        )
                        Button(
                            modifier = signInModifier,
                            onClick = { backend.startLogin(deviceCode = remote) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                        ) { Text(if (apiKeyAuth) L.codex.settings.switchToChatgpt else L.codex.settings.signInWithChatgpt) }
                        if (!remote) TextButton(onClick = { backend.startLogin(deviceCode = true) }) { Text(L.codex.settings.useACode) }
                    }
                    Text(
                        if (remote) L.codex.settings.theServerIsRemoteYouGet
                        else L.codex.settings.useACodeWorksWhenThe,
                        fontSize = 11.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
            if (l == null && account != null && state != CodexState.SIGNED_OUT) {
                Spacer(Modifier.height(8.dp))
                var confirmSignOut by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { confirmSignOut = true }, shape = RoundedCornerShape(12.dp)) { Text(L.common.signOut) }
                if (confirmSignOut) {
                    ai.antigem.ui.agents.ConfirmSignOutDialog(
                        AgentKind.CODEX.label(), account?.email,
                        onConfirm = { backend.logout() }, onDismiss = { confirmSignOut = false }
                    )
                }
            }
        }
        if (page == CodexSettingsPage.ACCOUNT && status?.installed == true) {
            ai.antigem.ui.agents.AgentUninstallCard(
                agentName = L.common.codex,
                jobRunning = jobRunning,
                uninstalling = jobRunning && job?.kind == "uninstall",
                loadInfo = { backend.uninstallInfo() },
                onConfirmUninstall = { deleteData -> backend.startCliJob("uninstall", deleteData) },
                modifier = Modifier.searchableSetting(
                    SettingsSection.CODEX_PAGE,
                    L.codex.settings.uninstallCodex,
                    keywords = "uninstall remove delete free storage",
                    page = "ACCOUNT"
                )
            )
        }

        // ---- usage
        if (page == CodexSettingsPage.USAGE) {
            if (page == CodexSettingsPage.ACCOUNT && ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { backend.refreshRateLimits() }
            ClaudeCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(L.codex.settings.usageLimits, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        (limits?.plan ?: account?.plan)?.let {
                            Text(L.codex.settings.valuePlanEveryCodexModelCounts(it.replaceFirstChar { c -> c.uppercase() }),
                                fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                    }
                    IconButton(onClick = { scope.launch { backend.refreshRateLimits() } }) { Icon(Icons.Outlined.Refresh, L.common.refresh) }
                }
                Spacer(Modifier.height(8.dp))
                val lim = limits
                when {
                    lim == null -> Text(
                        if (state == CodexState.READY) L.codex.settings.noUsageInformationYet else L.codex.settings.signInToCodexToSee,
                        fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )
                    lim.primary == null && lim.secondary == null -> Text(L.codex.settings.noLimitsReportedForThisAccount, fontSize = 12.sp)
                    else -> {
                        lim.primary?.let { LimitRow(it) }
                        lim.secondary?.let { Spacer(Modifier.height(10.dp)); LimitRow(it) }
                    }
                }
            }
        }

        // ---- approvals for new chats
        if (page == CodexSettingsPage.PERMISSIONS) ClaudeCard(Modifier.searchableSetting(
            SettingsSection.CODEX_PAGE, L.common.approvals, hint = L.codex.settings.whatCodexAsksBeforeActingEach,
            keywords = "permission mode sandbox ask auto", page = "PERMISSIONS"
        )) {
            Text(L.common.approvals, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(L.codex.settings.whatCodexAsksBeforeActingEach,
                fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
            Spacer(Modifier.height(8.dp))
            CodexPreferences.MODES.forEach { m ->
                ai.antigem.ui.claude.PickerOption(
                    title = codexModeLabel(m),
                    description = codexModeDescription(m),
                    color = codexModeColor(m),
                    selected = m == mode,
                    icon = codexModeIcon(m),
                    onClick = { backend.setPermissionMode(m) }
                )
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun LimitRow(w: CodexLimitWindow) {
    val used = (w.usedPercent / 100.0).coerceIn(0.0, 1.0).toFloat()
    val window = w.windowMinutes?.let { m ->
        when {
            m >= 60 * 24 * 7 && m % (60 * 24) == 0L -> L.settings.agents.dayLimit(m / (60 * 24))
            m >= 60 * 24 -> L.settings.agents.dayLimit(m / (60 * 24))
            m >= 60 -> L.settings.agents.hourLimit(m / 60)
            else -> L.settings.agents.minuteLimit(m)
        }
    } ?: L.codex.settings.limit
    val resets = w.resetsAt?.let { s ->
        val left = s * 1000 - System.currentTimeMillis()
        if (left <= 0) L.codex.settings.resetsNow else {
            val h = left / 3_600_000
            if (h >= 48) L.codex.settings.resetsInValueDays(h / 24) else if (h >= 1) L.codex.settings.resetsInHH(h) else L.codex.settings.resetsInValueMin(left / 60_000)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(window, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(L.settings.agents.percent(w.usedPercent.toInt()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
    }
    Spacer(Modifier.height(4.dp))
    LinearProgressIndicator(
        progress = { used },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = if (used >= 0.9f) MaterialTheme.colorScheme.error else CodexAccent,
        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    )
    resets?.let { Text(it, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), modifier = Modifier.padding(top = 3.dp)) }
}
