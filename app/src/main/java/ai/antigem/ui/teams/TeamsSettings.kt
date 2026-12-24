package ai.antigem.ui.teams

import ai.antigem.data.teams.TeamCore
import ai.antigem.data.teams.attention.TeamNotifier
import ai.antigem.data.teams.growth.Growth
import ai.antigem.data.teams.safety.Budget
import ai.antigem.i18n.L
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.settings.LocalSettingsReady
import ai.antigem.ui.settings.SettingsRowGroup
import ai.antigem.ui.settings.SettingsRowItem
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.home.homeAccents
import ai.antigem.ui.settings.navigation.SettingsNavigation
import ai.antigem.ui.settings.navigation.SettingsVisit
import ai.antigem.ui.settings.search.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun TeamsSettingsContent(vm: ChatViewModel, visit: SettingsVisit, nav: SettingsNavigation, onOpenTeams: (() -> Unit)?) {
    val section = visit.route.section
    val startup by TeamCore.startupState.collectAsState()
    if (section == TEAMS_FRESH && startup == TeamCore.StartupState.READY) {
        FreshChatsPage(vm, nav)
        return
    }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = SettingsGap),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
        if (section == TEAMS) {
            SettingsPreview(L.settings.assistants.membersExample) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Person, null)
                    Icon(Icons.Outlined.PersonOutline, null)
                    Icon(Icons.Outlined.TaskAlt, null, tint = MaterialTheme.colorScheme.primary)
                    Text(L.settings.assistants.membersExample)
                }
            }
            if (onOpenTeams != null) SettingsRowGroup(listOf(
                SettingsRowItem(Icons.Outlined.Groups, homeAccents()[1], L.teams.settings.openTheTeamsPage, onClick = onOpenTeams)))
            Text(L.settings.assistants.membership, style = MaterialTheme.typography.bodySmall)
        }
        if (startup != TeamCore.StartupState.READY) {
            missingSearchItem(startup == TeamCore.StartupState.STORAGE_UNAVAILABLE)
            TeamCard {
                if (startup == TeamCore.StartupState.STORAGE_UNAVAILABLE) {
                    Text(L.teams.screen.storageUnavailable)
                    TextButton(onClick = TeamCore::retryStartup) { Text(L.common.retry) }
                } else Text(L.common.loading)
            }
            return@Column
        }
        when (section) {
            TEAMS -> DirectoryLinks(TEAMS_HISTORY to Icons.Outlined.History, TEAMS_FRESH to Icons.Outlined.ChatBubbleOutline,
                TEAMS_NOTIFICATIONS to Icons.Outlined.Notifications, TEAMS_BUDGET to Icons.Outlined.VerifiedUser,
                TEAMS_KNOWLEDGE to Icons.Outlined.Psychology, open = nav::open)
            TEAMS_HISTORY -> ChatsInHistory()
            TEAMS_NOTIFICATIONS -> TeamNotifications(nav::open)
            TEAMS_BUDGET -> BudgetAndPermissions()
            TEAMS_KNOWLEDGE -> MemberKnowledge()
            TEAMS_RULE, TEAMS_CARRY -> ModelRule(vm, visit, nav)
            else -> Unit
        }
    }
}

@Composable
internal fun TeamCard(content: @Composable ColumnScope.() -> Unit) {
    SettingsCardRow {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun ChatsInHistory() {
    val company by TeamCore.company.collectAsState()
    SettingsCardRow {
        SearchableSetting(SettingsSection.TEAMS_HISTORY, L.teams.settings.showTeamChatsInTheChat,
            hint = L.teams.settings.chatsMembersMakeThemselvesGroupsTasks, keywords = "list hide show") {
            SettingsSwitch(L.teams.settings.showTeamChatsInTheChat, company.showTeamChatsInList,
                { TeamCore.saveCompany(company.copy(showTeamChatsInList = it)) }, hint = L.teams.settings.chatsMembersMakeThemselvesGroupsTasks)
        }
    }
    SettingsPreview {
        @Composable fun line(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, null)
                Text(label)
            }
        }
        line(Icons.Outlined.Person, L.settings.assistants.memberChat)
        if (company.showTeamChatsInList) {
            line(Icons.Outlined.Groups, L.settings.assistants.groupChat)
            line(Icons.Outlined.TaskAlt, L.settings.assistants.workChat)
        }
    }
}

@Composable
private fun TeamNotifications(open: (SettingsSection) -> Unit) {
    val company by TeamCore.company.collectAsState()
    val q = company.quiet
    val morning = company.morning
    searchDependency(!q.ownHours, "teams.settings.myOwnQuietHours", L.teams.settings.myOwnQuietHours) {
        it == "teams.settings.fromHhMm" || it == "teams.settings.toHhMm"
    }
    searchDependency(!morning.on, "teams.settings.morningSummary", L.teams.settings.morningSummary) { it == "teams.settings.timeHhMm" }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.notifications,
            hint = L.teams.settings.smartRepliesAndResultsYouAsked, keywords = "alerts notify") {
            SettingsChoice(L.teams.settings.notifications, company.notifyMode,
                listOf("smart" to L.teams.settings.smart, "needs_you" to L.teams.settings.onlyWhenWorkWaitsOnMe, "off" to L.teams.settings.off)) {
                TeamCore.saveCompany(company.copy(notifyMode = it))
            }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.quietWhileDoNotDisturbIs, keywords = "dnd silent") {
            SettingsSwitch(L.teams.settings.quietWhileDoNotDisturbIs, q.followDnd,
                { TeamCore.saveCompany(company.copy(quiet = q.copy(followDnd = it))) })
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.myOwnQuietHours, keywords = "schedule night silent") {
            SettingsSwitch(L.teams.settings.myOwnQuietHours, q.ownHours,
                { TeamCore.saveCompany(company.copy(quiet = q.copy(ownHours = it))) })
        }
        if (q.ownHours) {
            SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.fromHhMm) {
                TimeField(L.teams.settings.fromHhMm, q.from) { TeamCore.saveCompany(company.copy(quiet = q.copy(from = it))) }
            }
            SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.toHhMm) {
                TimeField(L.teams.settings.toHhMm, q.to) { TeamCore.saveCompany(company.copy(quiet = q.copy(to = it))) }
            }
            if (q.from > q.to) Text(L.settings.assistants.overnight, Modifier.padding(16.dp))
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.stillTellMeWhenWorkWaits,
            hint = L.teams.settings.duringQuietHoursEverythingElseWaits, keywords = "blocked approval") {
            SettingsSwitch(L.teams.settings.stillTellMeWhenWorkWaits, q.stillBlocked,
                { TeamCore.saveCompany(company.copy(quiet = q.copy(stillBlocked = it))) }, hint = L.teams.settings.duringQuietHoursEverythingElseWaits)
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.morningSummary,
            hint = L.teams.settings.oneQuietNotificationAtThisTime, keywords = "daily digest") {
            SettingsSwitch(L.teams.settings.morningSummary, morning.on,
                { TeamCore.saveCompany(company.copy(morning = morning.copy(on = it))) }, hint = L.teams.settings.oneQuietNotificationAtThisTime)
        }
        if (morning.on) SearchableSetting(SettingsSection.TEAMS_NOTIFICATIONS, L.teams.settings.timeHhMm) {
            TimeField(L.teams.settings.timeHhMm, morning.at) { TeamCore.saveCompany(company.copy(morning = morning.copy(at = it))) }
        }
    }
    val active = LocalSettingsReady.current && LocalSettingsSearchNav.current != null
    val quiet by produceState(TeamNotifier.isQuiet(), q, active) {
        while (active) {
            value = TeamNotifier.isQuiet()
            delay(60_000 - System.currentTimeMillis() % 60_000)
        }
    }
    SettingsPreview {
        Text(when {
            company.notifyMode == "off" -> L.settings.assistants.silent
            quiet && !q.stillBlocked -> L.settings.assistants.held
            quiet || company.notifyMode == "needs_you" -> L.settings.assistants.blockedOnly
            else -> L.settings.assistants.notifyExample
        })
    }
    DirectoryLinks(NOTIFICATIONS to Icons.Outlined.Notifications, open = open)
}

private val clockTime = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")

@Composable
private fun TimeField(label: String, value: String, save: (String) -> Unit) {
    var text by rememberSaveable(value) { mutableStateOf(value) }
    SettingsField(label, text, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        error = if (clockTime.matches(text)) null else L.settings.assistants.invalidTime(value)) {
        text = it
        if (clockTime.matches(it) && it != value) save(it)
    }
}

@Composable
private fun BudgetAndPermissions() {
    val company by TeamCore.company.collectAsState()
    val version by TeamCore.version.collectAsState()
    val used = remember(version) { runCatching { Budget.usedToday() }.getOrNull() }
    TeamCard {
        Text(L.teams.settings.dailyBudget, Modifier.searchableSetting(SettingsSection.TEAMS_BUDGET, L.teams.settings.dailyBudget,
            hint = L.teams.settings.whenItIsUsedMembersStop, keywords = "turns limit cost day"), style = MaterialTheme.typography.titleMedium)
        used?.let { (total, work) ->
            Text(L.teams.settings.todayFirstMemberTurnsSecondOf(total, work))
            Text(if (company.dayTurnCap <= 0 || company.capRaisedOn == Budget.today()) L.settings.assistants.unlimited
                else L.settings.assistants.remaining((company.dayTurnCap - work).coerceAtLeast(0)))
        }
        SearchableSetting(SettingsSection.TEAMS_BUDGET, L.teams.settings.turnsADayForWorkMembers) {
            TeamNumber(L.teams.settings.turnsADayForWorkMembers, company.dayTurnCap) {
                TeamCore.saveCompany(company.copy(dayTurnCap = it))
            }
        }
        Text(L.teams.settings.whenItIsUsedMembersStop, style = MaterialTheme.typography.bodySmall)
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TEAMS_BUDGET, L.teams.settings.fewerQuestionsForAWhile,
            hint = L.teams.settings.neverAboveAMembersHighestLevel, keywords = "approval autonomy permission") {
            SettingsChoice(L.teams.settings.fewerQuestionsForAWhile, company.raiseTo,
                listOf(null to L.teams.settings.eachMembersOwnLevel, "auto" to L.teams.settings.autoForEveryone,
                    "full" to L.teams.settings.fullForEveryone)) { TeamCore.saveCompany(company.copy(raiseTo = it)) }
        }
        Text(L.teams.settings.neverAboveAMembersHighestLevel,
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
    }
    val rules = remember(version) { TeamCore.db.allowRules() }
    TeamCard {
        Text(L.teams.settings.alwaysAllowed, Modifier.searchableSetting(SettingsSection.TEAMS_BUDGET, L.teams.settings.alwaysAllowed),
            style = MaterialTheme.typography.titleMedium)
        Text(if (rules.isEmpty()) L.settings.assistants.noRules else L.settings.assistants.allowedRules)
        rules.forEach { (id, key) ->
            RemovableLine(L.settings.shell.agentPage(TeamCore.member(id)?.name ?: L.claude.settings.unknown, key),
                L.settings.assistants.removePermission) {
                TeamCore.db.removeAllow(id, key)
                TeamCore.bump()
            }
        }
    }
}

@Composable
private fun MemberKnowledge() {
    val version by TeamCore.version.collectAsState()
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Growth.MemoryImport?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val lines = remember(version) { Growth.youLines() }
    TeamCard {
        Text(L.teams.settings.whatMembersKnowAboutYou, Modifier.searchableSetting(SettingsSection.TEAMS_KNOWLEDGE,
            L.teams.settings.whatMembersKnowAboutYou, keywords = "profile facts growth"), style = MaterialTheme.typography.titleMedium)
        Text(L.teams.settings.copiesYourGlobalAgentMemoryNotes)
        TextButton(modifier = Modifier.searchableSetting(SettingsSection.TEAMS_KNOWLEDGE, L.teams.settings.importFromAgentMemory,
            hint = L.teams.settings.copiesYourGlobalAgentMemoryNotes, keywords = "growth notes copy"),
            enabled = !importing, onClick = {
                importing = true
                result = null
                scope.launch {
                    Growth.previewAgentMemory().onSuccess {
                        if (it.lines.isEmpty()) result = L.teams.settings.nothingNewToImport else preview = it
                    }.onFailure { result = L.teams.settings.importFailedError(it.message.orEmpty()) }
                    importing = false
                }
            }) {
            Text(if (importing) L.common.loading else L.teams.settings.importFromAgentMemory)
        }
        result?.let { Text(it) }
    }
    TeamCard {
        if (lines.isEmpty()) Text(L.teams.settings.nothingYetMembersAddLinesWhen)
        lines.forEach { line ->
            key(line) {
                RemovableLine(line.removePrefix("- "), L.settings.assistants.removeNote) { Growth.removeYouLine(line) }
            }
        }
    }
    preview?.let { plan ->
        AlertDialog(onDismissRequest = { preview = null }, title = { Text(L.teams.settings.importFromAgentMemory) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(L.settings.assistants.importScope)
                    Text(L.settings.assistants.importCount(plan.lines.size, plan.skipped))
                    val excerpts = remember(plan) { plan.lines.values.toList() }
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 200.dp)) {
                        items(excerpts.size) { index -> Text(excerpts[index]) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                preview = null
                result = Growth.importAgentMemory(plan).fold(
                    { if (it > 0) L.teams.settings.importedCountNotes(it) else L.teams.settings.nothingNewToImport },
                    { L.teams.settings.importFailedError(it.message.orEmpty()) })
            }) { Text(L.teams.settings.importFromAgentMemory) } },
            dismissButton = { TextButton(onClick = { preview = null }) { Text(L.common.cancel) } })
    }
}

@Composable
private fun RemovableLine(line: String, consequence: String, remove: () -> Unit) {
    var confirm by remember(line) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(line, Modifier.weight(1f))
        TextButton(onClick = { confirm = true }) { Text(L.common.remove) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(consequence) }, text = { Text(line) },
        confirmButton = { TextButton(onClick = { confirm = false; remove() }) { Text(L.common.remove) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(L.common.cancel) } })
}
