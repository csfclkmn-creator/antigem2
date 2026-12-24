package ai.antigem.ui.dsh

import ai.antigem.ui.settings.components.*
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.dsh.DshChatBackend
import ai.antigem.data.agent.dsh.DshState
import ai.antigem.ui.claude.ClaudeCard
import ai.antigem.ui.components.DshAccent
import kotlinx.coroutines.launch
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

/** The pages of Settings → DeepSeek Harness (each opens from its row list). */
enum class DshSettingsPage(private val titleText: () -> String, private val subtitleText: () -> String) {
    SERVER({ L.dsh.settings.installServer }, { L.dsh.settings.installUpdateOrRemoveDshStart }),
    PROVIDERS({ L.dsh.settings.providersModels }, { L.dsh.settings.apiKeysYourOwnEndpointsThe }),
    MCP({ L.dsh.settings.mcpServers }, { L.dsh.settings.toolsEveryDeepseekHarnessChatCan }),
    PLUGINS({ L.dsh.settings.plugins }, { L.dsh.settings.dshsOwnPluginsFromNpmOr }),
    SKILLS({ L.dsh.settings.skillsTitle }, { L.dsh.settings.skillsSubtitle }),
    BROWSER({ L.dsh.settings.browserAccess }, { L.dsh.settings.dshsWebPageForTheSame }),
    PERMISSIONS({ L.dsh.settings.permissions }, { L.dsh.settings.whatDshMayDoOnThis });
    val title: String get() = titleText()
    val subtitle: String get() = subtitleText()
}

/** One page of Settings → DeepSeek Harness. */
@Composable
fun DshSettingsScreen(
    backend: DshChatBackend,
    page: DshSettingsPage = DshSettingsPage.SERVER,
    onOpenRea: () -> Unit = {},
    onOpenReaGroups: () -> Unit = {}
) {
    when (page) {
        DshSettingsPage.PROVIDERS -> DshProvidersPage(backend)
        DshSettingsPage.MCP -> DshMcpPage(backend, onOpenRea, onOpenReaGroups)
        DshSettingsPage.PLUGINS -> DshPluginsPage(backend)
        DshSettingsPage.SKILLS -> Column(
            Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ~/.dsh/skills, which dsh watches: a skill added or turned off applies without a restart
            ai.antigem.ui.settings.AgentSkillsPanel(ai.antigem.domain.model.AgentKind.DSH)
        }
        DshSettingsPage.SERVER -> DshServerPage(backend)
        DshSettingsPage.BROWSER -> DshBrowserPage(backend)
        DshSettingsPage.PERMISSIONS -> DshPermissionsPage(backend)
    }
}

private fun gb(bytes: Long): String = if (bytes <= 0) "?" else String.format(java.util.Locale.US, "%.1f GB", bytes / 1_000_000_000.0)

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, fontSize = 12.sp, lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = modifier)

/** Install / update / remove, the running process, its log. */
@Composable
private fun DshServerPage(backend: DshChatBackend) {
    val scope = rememberCoroutineScope()
    val state by backend.state.collectAsState()
    val status by backend.status.collectAsState()
    val job by backend.cliJob.collectAsState()
    val config by backend.settings.config.collectAsState()
    val jobRunning = job?.running == true
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var confirmInstall by remember { mutableStateOf(false) }

    suspend fun reload() {
        loading = true
        backend.refreshStatus()
        backend.settings.load()
        loading = false
    }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) {
        backend.refreshCliJob()
        reload()
    }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(jobRunning) { if (!jobRunning && job != null) reload() }
    fun done(okText: String): (String?) -> Unit = { err ->
        busy = false
        ai.antigem.ui.components.AppToastHelper.showToast(err ?: okText,
            if (err == null) ai.antigem.ui.components.ChatToastType.SUCCESS else ai.antigem.ui.components.ChatToastType.ERROR)
        scope.launch { reload() }
    }

    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ai.antigem.ui.settings.agents.AgentTarget(L.common.deepseekHarness)
        val st = status
        ClaudeCard(Modifier.searchableSetting(
            SettingsSection.DSH_PAGE, L.dsh.settings.deepseekHarness, hint = L.dsh.settings.restartingOrStoppingEndsRepliesThat,
            keywords = "install update restart stop version", page = "SERVER"
        )) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ai.antigem.ui.agents.AgentMark(ai.antigem.domain.model.AgentKind.DSH, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.dsh.settings.deepseekHarness, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text(
                        when {
                            st?.installed == true -> listOfNotNull(
                                st.version.ifBlank { null }?.let { "dsh $it" },
                                when {
                                    st.starting -> L.dsh.settings.stateStarting
                                    st.running -> L.dsh.settings.stateRunning
                                    else -> L.dsh.settings.startsWhenNeeded
                                }
                            ).joinToString(" · ")
                            else -> state.label
                        },
                        fontSize = 12.sp, color = if (state == DshState.READY) DshAccent else MaterialTheme.colorScheme.error
                    )
                }
                if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { scope.launch { reload() } }) { Icon(Icons.Outlined.Refresh, L.dsh.settings.refresh) }
            }
            st?.custom_bin?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                Muted(L.dsh.settings.theServerRunsThisDshDsh)
            }
            if (st != null && st.installed && st.update_available) {
                Spacer(Modifier.height(6.dp))
                Text(L.dsh.settings.theAppsTestedVersionIsPinned(st.pinned_version), fontSize = 12.5.sp, color = ai.antigem.theme.AppColors.warning)
            }
            if (st != null && !st.installed) {
                Spacer(Modifier.height(8.dp))
                val pinned = st.pinned_version.ifBlank { "?" }
                val size = gb(st.install_size_bytes.takeIf { it > 0 } ?: 700_000_000L)
                Text(
                    L.settings.agents.dshInstall(pinned, size),
                    fontSize = 12.5.sp, lineHeight = 17.sp
                )
                if (st.free_bytes > 0) Muted(L.dsh.settings.freeOnTheServerGbNeeds(gb(st.free_bytes), gb(st.install_needed_bytes)))
            }
            Spacer(Modifier.height(10.dp))
            SettingsActions {
                val customBin = st?.custom_bin?.isNotBlank() == true
                if (st != null && !st.installed && !customBin) {
                    Button(
                        onClick = { confirmInstall = true },
                        enabled = !jobRunning,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                    ) { Text(if (jobRunning) L.dsh.settings.installing else L.dsh.settings.install) }
                } else if (st?.installed == true) {
                    if (!customBin) OutlinedButton(onClick = { backend.startCliJob("update") }, enabled = !jobRunning, shape = RoundedCornerShape(12.dp)) {
                        Text(if (jobRunning && job?.kind == "update") L.dsh.settings.updating else if (st.update_available) L.dsh.settings.update else L.dsh.settings.checkRepair)
                    }
                    OutlinedButton(
                        onClick = { busy = true; backend.restartServer(done(L.dsh.settings.deepseekHarnessRestarted)) },
                        enabled = !busy && !jobRunning, shape = RoundedCornerShape(12.dp)
                    ) { Text(if (st.running) L.dsh.settings.restart else L.dsh.settings.start) }
                    if (st.running) OutlinedButton(
                        onClick = { busy = true; backend.stopServer(done(L.dsh.settings.deepseekHarnessStopped)) },
                        enabled = !busy && !jobRunning, shape = RoundedCornerShape(12.dp)
                    ) { Text(L.dsh.settings.stop) }
                }
                if (jobRunning || busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = DshAccent)
            }
            if (st?.installed == true) Muted(L.dsh.settings.restartingOrStoppingEndsRepliesThat, Modifier.padding(top = 8.dp))
            st?.error?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.error, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
            job?.let { j -> ai.antigem.ui.settings.agents.AgentJob(j.kind, j.running, j.exit_code, j.log) }
        }

        if (st != null && st.installed) ClaudeCard {
            Text(L.dsh.settings.thisDevice, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            Fact("Node.js", if (!st.node_ok) L.dsh.settings.nodeNeedsVersion(st.node_version.ifBlank { "—" }, st.min_node_version) else st.node_version, st.node_ok)
            st.ripgrep_ok?.let { Fact(L.dsh.settings.ripgrepSearchTools, if (it) L.common.ok else L.dsh.settings.missing, it) }
            st.route?.takeIf { it.isNotBlank() }?.let { Fact(L.dsh.settings.defaultRoute, it, true) }
            Fact(L.dsh.settings.platform, st.platform, true)
            if (st.running) {
                Fact(L.dsh.settings.runningJobs, st.running_jobs.toString(), true)
                st.uptime_seconds?.let { Fact(L.dsh.settings.upFor, L.dsh.settings.mMin(it / 60), true) }
            }
        }

        // ---- idle stop
        val cfg = config
        if (st != null && st.installed && cfg != null) ClaudeCard(Modifier.searchableSetting(
            SettingsSection.DSH_PAGE, L.dsh.settings.stopWhenIdle, hint = L.dsh.settings.deepseekHarnessUsesAbout300Mb,
            keywords = "idle memory ram minutes", page = "SERVER"
        )) {
            Text(L.dsh.settings.stopWhenIdle, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Muted(L.dsh.settings.deepseekHarnessUsesAbout300Mb)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 30, 120, 0).forEach { m ->
                    FilterChip(
                        selected = cfg.idle_stop_minutes == m,
                        onClick = { backend.settings.setIdleStopMinutes(m) { err -> err?.let { e -> ai.antigem.ui.components.AppToastHelper.showToast(e, ai.antigem.ui.components.ChatToastType.ERROR) } } },
                        label = { Text(if (m == 0) L.dsh.settings.never else if (m >= 60) L.settings.agents.hours(m / 60) else L.dsh.settings.mMin(m), fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), selectedLabelColor = DshAccent)
                    )
                }
            }
        }

        // ---- server log
        if (st != null && st.logs.isNotEmpty()) ClaudeCard {
            Text(L.dsh.settings.recentLog, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(
                st.logs.takeLast(30).joinToString("\n"),
                fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f)).padding(8.dp)
            )
        }

        if (st != null && st.installed && st.custom_bin.isBlank()) {
            ai.antigem.ui.agents.AgentUninstallCard(
                agentName = L.common.deepseekHarness,
                jobRunning = jobRunning,
                uninstalling = jobRunning && (job?.kind == "remove" || job?.kind == "uninstall"),
                loadInfo = { backend.uninstallInfo() },
                onConfirmUninstall = { deleteData -> backend.startCliJob("remove", deleteData) },
                modifier = Modifier.searchableSetting(
                    SettingsSection.DSH_PAGE,
                    L.dsh.settings.removeDeepseekHarness,
                    keywords = "uninstall remove delete free storage",
                    page = "SERVER"
                )
            )
        }
    }

    if (confirmInstall) AlertDialog(
        onDismissRequest = { confirmInstall = false },
        title = { Text(L.dsh.settings.installDeepseekHarness, fontWeight = FontWeight.Bold) },
        text = { Text(L.dsh.settings.theServerDownloadsDshAndIts) },
        confirmButton = {
            Button(onClick = { confirmInstall = false; backend.startCliJob("install") },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Text(L.dsh.settings.install) }
        },
        dismissButton = { TextButton(onClick = { confirmInstall = false }) { Text(L.dsh.settings.cancel) } }
    )
}

@Composable
private fun Fact(label: String, value: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 12.5.sp, color = if (ok) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f) else MaterialTheme.colorScheme.error,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Browser access on / off, and the link. */
@Composable
private fun DshBrowserPage(backend: DshChatBackend) {
    val config by backend.settings.config.collectAsState()
    val restartPending by backend.settings.restartPending.collectAsState()
    var saving by remember { mutableStateOf(false) }
    var showLink by remember { mutableStateOf(false) }
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { backend.settings.load() }
    val on = config?.web == true
    ai.antigem.ui.settings.search.searchDependency(config != null && !on, "dsh.settings.browserAccess", L.dsh.settings.browserAccess) {
        it == "dsh.settings.openInABrowser"
    }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ai.antigem.ui.settings.components.SettingsCardRow {
            ai.antigem.ui.settings.search.SearchableSetting(
                SettingsSection.DSH_PAGE, L.dsh.settings.browserAccess, hint = L.dsh.settings.dshAlsoServesItsOwnWeb,
                keywords = "web address login", page = "BROWSER"
            ) {
                ai.antigem.ui.settings.components.SettingsSwitch(L.dsh.settings.browserAccess, on, { v ->
                    saving = true
                    backend.settings.setWeb(v) { err ->
                        saving = false
                        err?.let { ai.antigem.ui.components.AppToastHelper.showToast(it, ai.antigem.ui.components.ChatToastType.ERROR) }
                    }
                }, enabled = config != null && !saving, hint = L.dsh.settings.dshAlsoServesItsOwnWeb)
            }
        }
        if (on || restartPending) ClaudeCard {
            config?.web_port?.takeIf { on && it > 0 }?.let { Muted(L.dsh.settings.address127001Value(it), Modifier.padding(top = 6.dp)) }
            if (restartPending) Muted(L.dsh.settings.appliesWhenDeepseekHarnessRestartsIt, Modifier.padding(top = 6.dp))
            if (on) {
                Spacer(Modifier.height(10.dp))
                Button(onClick = { showLink = true }, shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.dsh.settings.openInABrowser, page = "BROWSER"),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Text(L.dsh.settings.openInABrowser) }
            }
        }
        ClaudeCard {
            Text(L.dsh.settings.goodToKnow, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Muted(L.dsh.settings.thePageBelongsToDshIt)
            Muted(L.dsh.settings.theLoginLasts30DaysIn)
            Muted(L.dsh.settings.withTheServerOnAnotherMachine)
        }
    }
    if (showLink) DshBrowserDialog(backend, null) { showLink = false }
}

/** What dsh chats may do before they ask: the mode new chats start with (each chat changes its own from its chip). */
@Composable
private fun DshPermissionsPage(backend: DshChatBackend) {
    val approvals by backend.approvals.collectAsState()
    if (ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(Unit) { backend.refreshApprovals() }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ClaudeCard {
            Muted(L.settings.agents.projectHint)
            Text(
                L.dsh.settings.newChatsStartWith, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                modifier = Modifier.searchableSetting(
                    SettingsSection.DSH_PAGE, L.dsh.settings.newChatsStartWith, keywords = "approval mode ask auto permission", page = "PERMISSIONS"
                )
            )
            ai.antigem.data.agent.dsh.DshApprovals.MODES.forEach { m ->
                ai.antigem.ui.claude.PickerOption(
                    title = ai.antigem.ui.dsh.dshApprovalLabel(m),
                    description = ai.antigem.ui.dsh.dshApprovalDescription(m),
                    color = ai.antigem.ui.dsh.dshApprovalColor(m),
                    selected = m == approvals.default,
                    icon = ai.antigem.ui.dsh.dshApprovalIcon(m),
                    onClick = { backend.setDefaultApprovalMode(m) }
                )
            }
            Spacer(Modifier.height(4.dp))
            Muted(L.dsh.settings.permissionsExplain)
            Muted(L.dsh.settings.permissionsAlways)
        }
    }
}
