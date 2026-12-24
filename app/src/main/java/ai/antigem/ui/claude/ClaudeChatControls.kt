package ai.antigem.ui.claude

import ai.antigem.ui.components.AgentControlMenu
import ai.antigem.ui.components.ChipOrder
import ai.antigem.ui.components.ContextDropdown
import ai.antigem.ui.components.ContextMeter
import ai.antigem.ui.components.ContextTokenRow
import androidx.compose.foundation.text.input.rememberTextFieldState
import ai.antigem.ui.models.ModelPickerPanel
import ai.antigem.ui.models.ModelResults
import ai.antigem.ui.models.ModelUsage
import ai.antigem.ui.models.QuotaControls
import ai.antigem.ui.models.QuotaModel
import ai.antigem.ui.models.selectedModelRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.DataUsage
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.claude.ClaudeAccountManager
import ai.antigem.data.agent.claude.ClaudeChatBackend
import ai.antigem.data.agent.claude.contextLabel
import ai.antigem.data.agent.claude.thinkingLabel
import ai.antigem.data.agent.claude.ClaudeQuotaGroups
import ai.antigem.theme.QuotaAmber
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ModelGroupPrefs
import ai.antigem.domain.model.QuotaAgent
import ai.antigem.ui.agents.SheetSectionLabel
import ai.antigem.ui.components.ClaudeAccent
import kotlinx.coroutines.delay
import ai.antigem.i18n.L
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

/** Provider chips of the Claude model menu besides "@provider": every model, and the Claude plan's own. */
private const val FILTER_ALL = "all"
private const val FILTER_PLAN = "claude"

/** Accent of the model menu's n-th plan group: Claude's own for "All models", then one hue per model limit. */
private fun claudeGroupColor(index: Int): Color = when (index) {
    0 -> ClaudeAccent
    1 -> Color(0xFF8E6CEF)
    2 -> Color(0xFF14B8A6)
    else -> Color(0xFFE0A100)
}

private fun compactTokens(n: Long): String = when {
    n >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1000 -> "${n / 1000}k"
    else -> n.toString()
}

/**
 * Claude composer controls: permission mode, effort, thinking, and the live indicators
 * (prompt-cache timer, context window, plan usage).
 */
@Composable
fun ClaudeControlsStrip(
    backend: ClaudeChatBackend,
    account: ClaudeAccountManager,
    onOpenContext: () -> Unit,
    /** Subagents this chat started (and theirs), newest first: the agents chip, shown once there is one. */
    subagents: List<ai.antigem.domain.model.Conversation> = emptyList(),
    /** Opens a subagent's chat (Back returns here). */
    onOpenSubagent: (String) -> Unit = {}
) {
    val mode by backend.permissionMode.collectAsState()
    val effort by backend.effort.collectAsState()
    val thinking by backend.thinkingEnabled.collectAsState()
    val cache by backend.cacheInfo.collectAsState()
    val context by backend.contextUsage.collectAsState()
    val limits by backend.rateLimits.collectAsState()
    val modelInfos by backend.modelInfos.collectAsState()
    val selectedModel by backend.selectedModelId.collectAsState()
    val appliedEffort by backend.appliedEffort.collectAsState()
    val androidContext = androidx.compose.ui.platform.LocalContext.current
    // a control the CLI refused is reverted; say why
    LaunchedEffect(Unit) {
        backend.controlMessages.collect { android.widget.Toast.makeText(androidContext, it, android.widget.Toast.LENGTH_LONG).show() }
    }

    // a custom provider's model has none of Claude's model options
    val custom = ClaudeChatBackend.providerOf(selectedModel).isNotEmpty()
    val info = if (custom) null else modelInfos.find { it.value == selectedModel } ?: modelInfos.firstOrNull()
    var showCache by remember { mutableStateOf(false) }

    // re-evaluate the cache timer every 30 s
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }

    val running = subagents.count { it.isRunning }
    AgentControlMenu(
        AgentKind.CLAUDE,
        indicator = when {
            mode != "default" -> permissionModeColor(mode)
            running > 0 -> ai.antigem.theme.AppColors.success
            !thinking -> ClaudeAccent
            else -> null
        },
        status = listOfNotNull(
            permissionModeLabel(mode),
            if (running > 0) L.claude.chatControls.runningRunning(running) else null,
            if (!thinking) L.claude.chatControls.noThinking else null
        ).joinToString()
    ) {
        val autoSupported = !custom && info?.supportsAutoMode != false
        val modes = ClaudeChatBackend.PERMISSION_MODES.filter { (id, _) -> id != "auto" || autoSupported }
        Choice(
            L.common.permissions, permissionModeIcon(mode), permissionModeLabel(mode), permissionModeColor(mode),
            options = modes.map { it.first }, selected = mode,
            label = { id -> modes.first { it.first == id }.second }, select = backend::setPermissionMode
        )
        val levels = info?.supportedEffortLevels.orEmpty()
        if (levels.isNotEmpty()) {
            val applied = if (effort == null && appliedEffort != null) " (${effortLabel(appliedEffort)})" else ""
            Choice(
                L.claude.chatControls.effort, Icons.Outlined.Speed, effortLabel(effort) + applied, ClaudeAccent, effortChip = true,
                options = listOf<String?>(null) + levels, selected = effort,
                label = ::effortLabel, select = { backend.setEffort(it) }
            )
        }
        Toggle(L.common.thinking, Icons.Outlined.Lightbulb, thinking) { backend.setThinking(it) }
        if (subagents.isNotEmpty()) {
            Section(
                L.claude.chatControls.subagents, Icons.AutoMirrored.Filled.CallSplit,
                "$running / ${subagents.size}",
                if (running > 0) ai.antigem.theme.AppColors.success else MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                SubagentsMenuHeader(subagents.size, running)
                subagentTree(subagents).forEach { row ->
                    SubagentTreeRow(row) { choose { onOpenSubagent(row.conv.id) } }
                }
            }
        }
        cache?.let { c ->
            val left = c.anchorMs + c.ttlMs - now
            val warm = !c.compacted && c.ttlMs > 0 && left > 0
            Action(
                L.claude.chatControls.promptCache, Icons.Outlined.Timer,
                if (warm) L.claude.chatControls.cacheValueM((left + 59_999) / 60_000) else L.claude.chatControls.cacheCold,
                if (warm) QuotaGreen else MaterialTheme.colorScheme.onSurfaceVariant, chip = ChipOrder.Extra
            ) { showCache = true }
        }
        context?.let { ctx ->
            val pct = ctx.percentage
            Action(L.local.chatUi.context, Icons.Outlined.DataUsage, "${pct.toInt()}%", usageColor(pct / 100.0), chip = ChipOrder.Context) {
                onOpenContext()
            }
        }
        if (showingChips) return@AgentControlMenu
        val planUsage by account.usage.collectAsState()
        val groups = remember(planUsage, limits) { ClaudeQuotaGroups.groups(planUsage, limits) }
        if (!custom) QuotaControls(QuotaAgent.CLAUDE, groups, ClaudeAccent) {
            val options = modelInfos.map { it.value to it.displayName.ifBlank { it.value } }.ifEmpty {
                backend.availableModels.value.filter { ClaudeChatBackend.providerOf(it.id).isEmpty() }
                    .map { it.id to it.displayName }
            }
            options.map { (id, name) -> QuotaModel(id, name, ClaudeQuotaGroups.autoGroup(id, name, groups)) }
        }
        limits["five_hour"]?.takeIf { !custom }?.let { w ->
            Action(L.claude.chatControls.usage, Icons.Outlined.Bolt, "5h · ${(w.utilization * 100).toInt()}%", usageColor(w.utilization))
        }
    }


    if (showCache) {
        val c = cache
        AlertDialog(
            onDismissRequest = { showCache = false },
            title = { Text(L.claude.chatControls.promptCache, fontWeight = FontWeight.Bold) },
            text = {
                val left = c?.let { it.anchorMs + it.ttlMs - now } ?: 0
                Text(
                    when {
                        c == null -> L.claude.chatControls.noCacheInformationYet
                        c.compacted -> L.claude.chatControls.theConversationWasCompactedSoYour
                        left > 0 -> L.claude.chatControls.cacheWarmAboutValueMinLeft((left + 59_999) / 60_000, if (c.ttlMs >= 3_600_000) L.claude.chatControls.oneHour else L.claude.chatControls.fiveMinute)
                        else -> L.claude.chatControls.thePromptCacheHasLikelyExpired(compactTokens(c.recacheTokens))
                    },
                    fontSize = 13.5.sp
                )
            },
            confirmButton = { TextButton(onClick = { showCache = false }) { Text(L.common.ok) } }
        )
    }
}

/** Claude plan usage and models, alongside configured API providers. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ClaudeModelPicker(
    backend: ClaudeChatBackend,
    account: ClaudeAccountManager,
    apiModelsOnly: Boolean,
    onDismiss: () -> Unit
) {
    val confirmChoice = ai.antigem.ui.components.rememberChatConfirmation()
    val models by backend.modelInfos.collectAsState()
    val fallback by backend.availableModels.collectAsState()
    val selected by backend.selectedModelId.collectAsState()
    val isRunning by backend.isCurrentChatActivelyRunning.collectAsState()
    val refreshingModels by backend.isRefreshingModels.collectAsState()
    val refreshingUsage by account.isRefreshingUsage.collectAsState()
    val refreshing = refreshingModels
    val modelsError by backend.modelsError.collectAsState()
    val usage by account.usage.collectAsState()
    val liveLimits by backend.rateLimits.collectAsState()
    val providers by backend.providers.collectAsState()
    val accountState by account.state.collectAsState()
    val cardColor = claudeCardColor()
    val context = androidx.compose.ui.platform.LocalContext.current
    remember { ModelGroupPrefs.init(context) }
    val groupOverrides by ModelGroupPrefs.overrides(QuotaAgent.CLAUDE).collectAsState()
    val search = rememberTextFieldState()
    val query = search.text.toString()
    // the provider chip last picked; null until one is picked (the Claude plan is shown then)
    var providerFilter by remember { mutableStateOf(backend.pickerProvider()) }
    // plan limits as groups: "All models" (5h + 7d) and one per model with its own weekly share (Fable)
    val quotaGroups = remember(usage, liveLimits) { ClaudeQuotaGroups.groups(usage, liveLimits) }

    LaunchedEffect(Unit) {
        // the bridge's cached usage is fine when it was loaded a moment ago; after that, ask for fresh numbers
        val stale = System.currentTimeMillis() - account.usageUpdatedAt.value > 5 * 60_000L
        account.refreshUsage(force = stale)
        backend.refreshProviders()
    }

    // Claude's own models need the Claude login; the providers' models only their key
    val signedOut = accountState == ai.antigem.data.agent.claude.ClaudeStatus.SIGNED_OUT
    val allRows = when {
        signedOut || apiModelsOnly -> emptyList()
        models.isNotEmpty() -> models.map { Triple(it.value, it.displayName.ifBlank { it.value }, it.description) }
        else -> fallback.filter { ClaudeChatBackend.providerOf(it.id).isEmpty() }.map { Triple(it.id, it.displayName, it.description) }
    }
    val customSections = providers.filter { it.models.isNotEmpty() }
    val customCount = customSections.sumOf { it.models.size }

    // provider chips once a custom provider has models: All, the Claude plan, then each provider. The last one
    // picked comes back; one that is gone falls back to the Claude plan (All while signed out of Claude)
    val chips = if (customSections.isEmpty()) emptyList() else buildList {
        add(ai.antigem.ui.models.ProviderChip(FILTER_ALL, L.models.providerFilter.all, allRows.size + customCount))
        if (!apiModelsOnly) add(ai.antigem.ui.models.ProviderChip(FILTER_PLAN, L.common.claude, allRows.size, ClaudeChatBackend.providerOf(selected).isEmpty()))
        customSections.forEach { p ->
            add(ai.antigem.ui.models.ProviderChip("@${p.id}", p.name, p.models.size, ClaudeChatBackend.providerOf(selected) == p.id))
        }
    }
    val shownFilter = when {
        chips.isEmpty() -> FILTER_ALL
        chips.any { it.key == providerFilter } -> providerFilter!!
        signedOut || apiModelsOnly -> FILTER_ALL
        else -> FILTER_PLAN
    }
    // the Claude plan's models and its usage (5h / 7d, groups) show under All and Claude only
    val showPlan = !apiModelsOnly && (shownFilter == FILTER_ALL || shownFilter == FILTER_PLAN)
    val shownCustom = when (shownFilter) {
        FILTER_ALL -> customSections
        FILTER_PLAN -> emptyList()
        else -> customSections.filter { "@${it.id}" == shownFilter }
    }

    ModelPickerPanel(
        agent = AgentKind.CLAUDE, search = search,
        detail = when {
            allRows.size + customCount > 0 -> L.models.quotaGroupUi.countModels(allRows.size + customCount)
            refreshing -> L.claude.chatControls.loadingModels
            else -> L.claude.chatControls.noModelsLoaded
        },
        refreshing = refreshingModels || refreshingUsage,
        onRefresh = {
            // models and the plan limits shown above them (5h / 7d), then the sign-in: Claude lists its models
            // signed out too, so without it an expired login still showed them as usable
            backend.refreshInfo(force = true)
            account.refreshUsage(force = true, recheckSignIn = true)
        }
    ) {
        val term = query.trim()
        val rows = allRows.filter { (id, name, desc) ->
            term.isEmpty() || id.contains(term, true) || name.contains(term, true) || desc.contains(term, true)
        }
        val matches = shownCustom.mapNotNull { provider ->
            val found = provider.models.filter { m ->
                term.isEmpty() || provider.name.contains(term, true) || m.id.contains(term, true) || m.name?.contains(term, true) == true
            }
            if (found.isEmpty()) null else provider to found
        }
        val filters: (@Composable () -> Unit)? = if (chips.isEmpty()) null else ({
            ai.antigem.ui.models.ProviderFilterRow(chips, shownFilter, ClaudeAccent, Modifier.padding(bottom = 8.dp)) {
                providerFilter = it
                backend.setPickerProvider(it)
            }
        })
        val planGroups = quotaGroups.takeIf { rows.isNotEmpty() }.orEmpty()
        val includePlan = showPlan && (term.isEmpty() || rows.isNotEmpty())
        val byGroup = rows.groupBy { (value, name, _) ->
            ClaudeQuotaGroups.groupOf(value, name, planGroups, groupOverrides)?.id
        }
        val planSections = if (!includePlan) emptyList() else if (planGroups.isEmpty()) {
            listOf(null to rows)
        } else {
            planGroups.mapNotNull { group ->
                byGroup[group.id]?.let { group to it }
            } + listOfNotNull(byGroup[null]?.let { null to it })
        }
        val planIds = planSections.map { (_, list) -> list.map { it.first } }
        val customIds = matches.map { (provider, list) -> list.map { "@${provider.id}/${it.id}" } }
        val selectedRow = selectedModelRow(planIds + customIds) { it == selected }
        val plan = quotaGroups.firstOrNull { it.id == ClaudeQuotaGroups.ALL }
        val usageSummary = plan?.takeIf { showPlan && !signedOut }?.let {
            ModelUsage(L.common.claude + " · " + it.title, it.headerWindows)
        }

        @Composable
        fun ModelRow(
            value: String,
            name: String,
            desc: String,
            warnDesc: Boolean = false,
            accent: Color = ClaudeAccent
        ) {
            val isSel = value == selected
            Surface(
                onClick = {
                    if (isRunning) {
                        android.widget.Toast.makeText(
                            context,
                            L.models.modelSelectorBottom.waitForReply,
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        backend.selectModel(value)
                        confirmChoice()
                        onDismiss()
                    }
                },
                shape = RoundedCornerShape(14.dp),
                color = if (isSel) accent.copy(alpha = .11f) else Color.Transparent,
                border = if (isSel) BorderStroke(1.dp, accent.copy(alpha = .32f)) else null,
                // TalkBack: "Selected" / "Not selected"
                modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                    .semantics { this.selected = isSel }
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold, fontSize = 14.sp)
                            if (desc.isNotBlank()) {
                                Text(
                                    desc, fontSize = 12.sp, lineHeight = 16.sp,
                                    color = if (warnDesc) ai.antigem.theme.QuotaAmber else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                )
                            }
                        }
                        if (isSel) {
                            Spacer(Modifier.width(8.dp))
                            ai.antigem.ui.models.ActiveModelBadge(accent)
                        }
                    }
                }
            }
        }

        ModelResults(selectedRow, query, shownFilter, filters, usageSummary) {
            if (term.isNotEmpty() && (!showPlan || rows.isEmpty()) && matches.isEmpty()) {
                item { ai.antigem.ui.models.NoModelMatches() }
            }
            planSections.forEach { (group, groupRows) ->
                val accent = if (group == null) ClaudeAccent else claudeGroupColor(planGroups.indexOf(group))
                item {
                    if (group != null) {
                        // The plan's 5h and 7d allowance is already shown above search results.
                        val extra = if (group.id == ClaudeQuotaGroups.ALL) emptyList() else group.weekly.take(1)
                        ai.antigem.ui.models.QuotaGroupHeader(group.title, accent, groupRows.size, extra)
                    } else {
                        SheetSectionLabel(
                            if (customSections.isEmpty()) L.claude.chatControls.model else L.common.claude,
                            trailing = if (customSections.isEmpty()) null else L.claude.chatControls.yourClaudePlan
                        )
                    }
                    if (signedOut) {
                        Text(
                            L.claude.chatControls.signInToClaudeCodeSettings,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    } else if (rows.isEmpty()) {
                        Surface(shape = RoundedCornerShape(14.dp), color = cardColor, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (refreshing) {
                                    androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                                    Spacer(Modifier.height(10.dp))
                                    Text(L.claude.chatControls.loadingClaudesModels, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(L.claude.chatControls.claudeCodeIsStartingToList, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                } else {
                                    Text(L.claude.chatControls.noModelsLoaded2, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        modelsError ?: L.claude.chatControls.claudeCodeHasNotListedIts,
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    TextButton(onClick = { backend.refreshInfo(force = true) }) { Text(L.common.tryAgain, color = ClaudeAccent) }
                                }
                            }
                        }
                    }
                }
                items(groupRows, key = { "plan:${it.first}" }) { (value, name, desc) ->
                    ModelRow(value, name, desc, accent = accent)
                }
            }
            matches.forEach { (p, found) ->
                item { SheetSectionLabel(p.name, trailing = L.claude.chatControls.customProvider) }
                items(found, key = { "@${p.id}/${it.id}" }) { m ->
                    val ctxLabel = m.contextLabel(p)
                    ModelRow(
                        "@${p.id}/${m.id}",
                        m.name?.takeIf { it.isNotBlank() } ?: m.id,
                        listOfNotNull(m.id.takeIf { !m.name.isNullOrBlank() },
                            ctxLabel ?: L.claude.chatControls.contextUnknown).joinToString(" · "),
                        warnDesc = ctxLabel == null
                    )
                }
            }
        }
    }
}

/** Context window usage of the open chat (the `/context` command). */
@Composable
fun ClaudeContextDropdown(expanded: Boolean, backend: ClaudeChatBackend, onDismiss: () -> Unit) {
    ContextDropdown(expanded, onDismiss, onRefresh = { backend.refreshContextUsage() }) {
        val ctx by backend.contextUsage.collectAsState()
        LaunchedEffect(backend) { backend.refreshContextUsage() }
        val c = ctx
        if (c == null) {
            Text(L.claude.chatControls.contextUsageShowsOnceThisChat, fontSize = 13.sp)
        } else {
            ContextMeter(
                L.claude.chatControls.compacttokensOfCompacttokens2TokensUsed(
                    compactTokens(c.totalTokens), compactTokens(c.maxTokens), c.percentage.toInt()
                ), c.percentage / 100.0
            )
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            c.categories.forEach { category ->
                ContextTokenRow(category.name, compactTokens(category.tokens))
            }
            Text(L.claude.chatControls.sendCompactToSummarizeTheConversation, fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** Plan limits and this chat's cost (the `/usage` command). */
@Composable
fun ClaudeUsageDialog(account: ClaudeAccountManager, backend: ClaudeChatBackend, onDismiss: () -> Unit) {
    val usage by account.usage.collectAsState()
    val status by account.status.collectAsState()
    val live by backend.rateLimits.collectAsState()
    val cost by backend.sessionCost.collectAsState()
    val selected by backend.selectedModelId.collectAsState()
    // usage and cost are shown for Claude's own models only (a provider's cost from the CLI is a guess)
    if (ClaudeChatBackend.providerOf(selected).isNotEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(L.claude.chatControls.usage, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    L.claude.chatControls.thisChatRunsOnModellabelA(backend.modelLabel(selected)),
                    fontSize = 13.sp
                )
            },
            confirmButton = { TextButton(onClick = onDismiss) { Text(L.common.close) } }
        )
        return
    }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        account.refreshUsage(force = true)
        delay(1_500)
        loading = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(L.claude.chatControls.usage, fontWeight = FontWeight.Bold)
                val plan = (usage?.subscription_type ?: status?.auth?.subscriptionType)?.let { ai.antigem.ui.agents.claudePlanLabel(it) }
                Text(
                    listOfNotNull(L.common.claudeCode, plan?.let { "$it plan" }).joinToString(" · "),
                    fontSize = 12.sp,
                    color = ClaudeAccent
                )
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val rl = usage?.rate_limits
                // live windows from the chat stream are fresher than the cached call
                val five = live["five_hour"]?.let { it.utilization to formatReset(null, it.resetsAt) }
                    ?: rl?.five_hour?.let { (it.utilization ?: 0.0) / 100.0 to formatReset(it.resets_at) }
                val week = live["seven_day"]?.let { it.utilization to formatReset(null, it.resetsAt) }
                    ?: rl?.seven_day?.let { (it.utilization ?: 0.0) / 100.0 to formatReset(it.resets_at) }
                when {
                    five != null || week != null -> {
                        five?.let { UsageBar(L.claude.chatControls.currentSession5Hour, it.first, it.second) }
                        week?.let { UsageBar(L.claude.chatControls.thisWeekAllModels, it.first, it.second) }
                        // a model's own weekly share (Fable on Max), on top of the all-models limit
                        ClaudeQuotaGroups.scopedLimits(rl).forEach { UsageBar("This week (${it.name})", it.used, formatReset(it.resetsAt)) }
                    }
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = ClaudeAccent)
                        Spacer(Modifier.width(10.dp))
                        Text(L.claude.chatControls.loadingPlanUsage, fontSize = 13.sp)
                    }
                    usage != null && !usage!!.rate_limits_available ->
                        Text(L.claude.chatControls.planLimitsDoNotApplyTo, fontSize = 13.sp)
                    else -> Text(L.claude.chatControls.planUsageIsNotAvailableRight, fontSize = 13.sp)
                }
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(L.claude.chatControls.thisChat, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                    Text(if (cost > 0) String.format(java.util.Locale.US, "$%.2f", cost) else "–", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    L.claude.chatControls.costIsWhatThisChatWould,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                )
            }
        },
        confirmButton = { TextButton(onClick = { account.refreshUsage(force = true) }) { Text(L.common.refresh) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.close) } }
    )
}

/**
 * Asked before a chat with messages moves to another provider: the process restarts and the whole conversation is
 * sent again without cache. A new chat is the recommended way; switching anyway unlocks after a short delay.
 */
@Composable
fun ClaudeProviderSwitchDialog(backend: ClaudeChatBackend) {
    val sw by backend.pendingProviderSwitch.collectAsState()
    val pending = sw ?: return
    val running by backend.isCurrentChatActivelyRunning.collectAsState()
    var wait by remember(pending) { mutableStateOf(3) }
    LaunchedEffect(pending) {
        while (wait > 0) {
            delay(1_000)
            wait--
        }
    }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    AlertDialog(
        onDismissRequest = { backend.cancelProviderSwitch() },
        title = { Text(L.claude.chatControls.switchProviderInThisChat, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(L.claude.chatControls.thisChatRunsOnFromlabelMoving(pending.fromLabel, pending.toLabel), fontSize = 13.5.sp)
                Text(L.claude.chatControls.claudeCodeIsStoppedAndStarted, fontSize = 13.sp, color = muted)
                Text(
                    L.claude.chatControls.theWholeConversationValueIsSent((pending.resendTokens?.let { L.claude.chatControls.aboutCompacttokensTokens(compactTokens(it)) } ?: "")),
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = QuotaRed
                )
                Text(L.claude.chatControls.thinkingEffortAndAutoModeMay, fontSize = 13.sp, color = muted)
                Text(L.claude.chatControls.startingANewChatIsUsually, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Button(
                    onClick = { backend.startNewChatWithPendingModel() },
                    colors = ButtonDefaults.buttonColors(containerColor = ClaudeAccent)
                ) { Text(L.claude.chatControls.startANewChatWithIt) }
                TextButton(onClick = { backend.cancelProviderSwitch() }) { Text(L.common.cancel) }
                TextButton(onClick = { backend.confirmProviderSwitch() }, enabled = wait == 0) {
                    Text(
                        (if (running) L.claude.chatControls.switchAfterThisReply else L.claude.chatControls.switchAnyway) + if (wait > 0) " ($wait)" else "",
                        color = if (wait == 0) QuotaRed else QuotaRed.copy(alpha = 0.4f),
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    )
}


/** In place of the input in a subagent's chat: it can be read, not continued. */
@Composable
fun ReadOnlySubagentNote(agentType: String?, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AccountTree, null, tint = ClaudeAccent, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = L.claude.chatControls.valueReadOnlyItWorkedFor((agentType?.takeIf { it.isNotBlank() }?.let { "$it subagent" } ?: L.claude.chatControls.subagent)),
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
            )
        }
    }
}


/** One row of the subagents tree: the subagent, how deep it is, and how many it started itself. */
private data class SubagentTreeItem(val conv: ai.antigem.domain.model.Conversation, val depth: Int, val children: Int)

/**
 * The chat's subagents as the side bar shows them: each under the chat or subagent that started it, newest first at
 * every level.
 */
private fun subagentTree(agents: List<ai.antigem.domain.model.Conversation>): List<SubagentTreeItem> {
    val ids = agents.mapTo(HashSet()) { it.id }
    val byParent = agents.groupBy { a -> a.parentConversationId?.takeIf { it in ids } }
    val out = ArrayList<SubagentTreeItem>()
    fun walk(parent: String?, depth: Int) {
        byParent[parent].orEmpty().sortedByDescending { it.createdAt }.forEach { c ->
            out += SubagentTreeItem(c, depth, byParent[c.id]?.size ?: 0)
            walk(c.id, depth + 1)
        }
    }
    walk(null, 0)
    return out
}

@Composable
private fun SubagentsMenuHeader(total: Int, running: Int) {
    val green = ai.antigem.theme.AppColors.success
    val muted = MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.CallSplit, null, tint = ClaudeAccent, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(L.claude.chatControls.subagents, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(6.dp))
        Text(
            "$total", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(muted.copy(alpha = 0.08f)).padding(horizontal = 7.dp, vertical = 1.dp)
        )
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.clip(RoundedCornerShape(10.dp))
                .background(if (running > 0) green.copy(alpha = 0.14f) else muted.copy(alpha = 0.06f))
                .padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (running > 0) {
                Box(Modifier.size(6.dp).clip(androidx.compose.foundation.shape.CircleShape).background(green))
                Spacer(Modifier.width(5.dp))
            }
            Text(
                if (running > 0) L.claude.chatControls.runningRunning(running) else L.claude.chatControls.allDone,
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                color = if (running > 0) green else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SubagentTreeRow(row: SubagentTreeItem, onClick: () -> Unit) {
    val a = row.conv
    val green = ai.antigem.theme.AppColors.success
    val nested = row.depth > 0
    val guide = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val name = a.subagentRole?.takeIf { it.isNotBlank() } ?: a.title.ifBlank { L.claude.chatControls.subagent }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp)
            .a11yMinTouchTarget(LocalTalkBackOn.current)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            // the tree's guide lines: one per level above this row
            .drawBehind {
                for (i in 0 until row.depth) {
                    val x = (19 + i * 18).dp.toPx()
                    drawLine(guide, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), strokeWidth = 1.dp.toPx())
                }
            }
            .padding(start = (10 + row.depth * 18).dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (nested) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f) else ClaudeAccent.copy(alpha = 0.13f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (nested) Icons.AutoMirrored.Filled.CallSplit else Icons.Outlined.SmartToy, null,
                    tint = if (nested) MaterialTheme.colorScheme.onSurfaceVariant else ClaudeAccent,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (a.isRunning) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = (-2).dp).size(9.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(1.5.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape).background(green)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                a.subagentTypeName?.takeIf { it.isNotBlank() }?.let { type ->
                    Text(
                        type, fontSize = 10.5.sp, color = ClaudeAccent, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp).clip(RoundedCornerShape(6.dp))
                            .background(ClaudeAccent.copy(alpha = 0.12f)).padding(horizontal = 6.dp, vertical = 1.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    if (a.isRunning) L.claude.chatControls.running else L.claude.chatControls.done, fontSize = 11.sp,
                    fontWeight = if (a.isRunning) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (a.isRunning) green else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (row.children > 0) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.CallSplit, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(11.dp))
                    Text("${row.children}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(subagentAge(a.updatedAt), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f))
        Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(18.dp))
    }
}

/** "now", "5m", "3h", "2d" (like the side bar). */
private fun subagentAge(ts: Long): String {
    if (ts <= 0) return ""
    val mins = (System.currentTimeMillis() - ts).coerceAtLeast(0) / 60_000
    return when {
        mins < 1 -> "now"
        mins < 60 -> "${mins}m"
        mins < 60 * 24 -> "${mins / 60}h"
        else -> "${mins / (60 * 24)}d"
    }
}
