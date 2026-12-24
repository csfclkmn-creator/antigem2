package ai.antigem.ui.settings.chat

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.theme.ModernUi
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.AgentIconRow
import ai.antigem.ui.components.CompactAgentPickerSample
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.text.font.FontWeight
import ai.antigem.ui.drawer.FilterHeading
import ai.antigem.ui.drawer.HistoryFilterIcons
import ai.antigem.ui.drawer.HistorySection
import ai.antigem.ui.drawer.HistorySource
import ai.antigem.ui.drawer.SessionMarker
import ai.antigem.ui.drawer.SessionTitle
import ai.antigem.ui.drawer.selectedSessionColor
import ai.antigem.ui.drawer.subtitle
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalChatScheme
import ai.antigem.ui.components.ControlChipsPreview
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import ai.antigem.ui.components.ChatActionIcon
import ai.antigem.ui.components.NewChatIconSize
import ai.antigem.ui.components.ChatActionSlot
import ai.antigem.ui.components.UsageMetric
import androidx.compose.ui.semantics.*
import ai.antigem.domain.model.AgentKind
import ai.antigem.data.preferences.ReplyCostSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.sp
import ai.antigem.ui.components.LocalTalkBackOn
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChatNavigationPage(
    floating: Boolean,
    telemetry: Boolean,
    section: SettingsSection,
    chatHeaderItems: List<String>,
    onSetChatHeaderItems: (List<String>) -> Unit,
    groupAgentSteps: Boolean,
    onToggleGroupAgentSteps: (Boolean) -> Unit,
    groupStepsMin: Int,
    onSetGroupStepsMin: (Int) -> Unit,
    showMessageStats: Boolean,
    onToggleShowMessageStats: (Boolean) -> Unit
) {
    if (section == AGENT_STEPS) {
        ai.antigem.ui.settings.search.searchDependency(!groupAgentSteps,
            "settings.dialog.groupAgentSteps", L.settings.dialog.groupAgentSteps) { it == "settings.dialog.foldAfterStepsInARow" }
    }
    if (section == AGENT_STEPS) ai.antigem.ui.settings.search.searchDependency(!groupAgentSteps || groupStepsMin > 3,
        "settings.dialog.groupAgentSteps", L.settings.dialog.groupAgentSteps) { it == "settings.alpha.tryExpand" }
    if (section == CHAT_LINKS) {
        LinkSettings()
        return
    }
    val cost = section == MESSAGE_DETAILS && ReplyCostSetting.show.homeValue()
    SettingsForm {
        if (section == MESSAGE_DETAILS) part("reply", "sample") {
            SettingsPreview {
                Text(L.settings.eta.answer)
                if (showMessageStats) {
                    val duration = ai.antigem.ui.components.formatDuration(2000L)
                    val price = if (cost) ai.antigem.ui.components.formatCost(.003) else null
                    val description = listOfNotNull(L.components.a11y.tokenUsage(96, 32),
                        L.components.tokenUsageDetails.cacheRead + " 48", duration, price).joinToString(", ")
                    FlowRow(Modifier.clearAndSetSemantics { contentDescription = description },
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UsageMetric(Icons.Outlined.ArrowDownward, "96")
                        UsageMetric(Icons.Outlined.ArrowUpward, "32")
                        UsageMetric(Icons.Outlined.Bolt, "48")
                        UsageMetric(Icons.Outlined.Schedule, duration)
                        if (price != null) Text(price, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (section == AGENT_STEPS) part("actions", "sample", "settings.alpha.tryExpand") {
            SettingsCardRow {
                SettingsGroupLabel(L.settings.alpha.preview)
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val actions = listOf(L.settings.personal.read, L.settings.personal.find, L.settings.personal.write)
                    val folded = groupAgentSteps && groupStepsMin <= actions.size
                    var expanded by remember(groupAgentSteps, groupStepsMin) { mutableStateOf(false) }
                    if (folded) Text(L.settings.personal.threeSteps)
                    if (!folded || expanded) actions.forEach { Text(it) }
                    if (folded) SearchableSetting(SettingsSection.AGENT_STEPS, L.settings.alpha.tryExpand) {
                        TextButton({ expanded = !expanded }) { Text(if (expanded) L.settings.alpha.collapse else L.settings.alpha.tryExpand) }
                    } else if (groupAgentSteps) Text(L.settings.alpha.folds(groupStepsMin), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (section == CHAT_HEADER) part("headerSample", "preview") {
            SettingsPreview { HeaderSample(chatHeaderItems, floating, telemetry) }
        }
        if (section == AGENT_PICKER) part("picker", "choices", "settings.modern.picker", "settings.modern.pickerColors") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.AGENT_PICKER, L.settings.modern.picker, keywords = "compact switch agents icon row") {
                    Column(Modifier.fillMaxWidth().selectableGroup()) {
                        AgentPickerChoice(compact = true)
                        SettingsRule()
                        AgentPickerChoice(compact = false)
                    }
                }
                SettingsRule()
                SearchableSetting(SettingsSection.AGENT_PICKER, L.settings.modern.pickerColors,
                    keywords = "new chat agent picker icon row logos monochrome color black white grayscale") {
                    SettingsChoice(
                        L.settings.modern.pickerColors, ModernUi.monochromePicker,
                        listOf(true to L.settings.modern.mono, false to L.settings.modern.color),
                        ModernUi::useMonochromePicker
                    )
                }
            }
        }
        if (section == AGENT_PICKER) part("chips", "switch", "settings.modern.chatChips") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.AGENT_PICKER, L.settings.modern.chatChips,
                    keywords = "composer quick actions reasoning thinking level effort context permissions sliders") {
                    SettingsSwitch(L.settings.modern.chatChips, ModernUi.controlChips, ModernUi::showControlChips)
                }
            }
        }
        if (section == AGENT_PICKER) part("chipsSample", "preview") {
            SettingsPreview { EtaSurface(LocalChatScheme.current) { ControlChipsPreview(ModernUi.controlChips) } }
        }
        if (section == CHAT_SIDEBAR) part("sidebarPreview", "preview") {
            SettingsPreview { EtaSurface(LocalChatScheme.current) { SidebarSample() } }
        }
        if (section == CHAT_SIDEBAR) part("sidebar", "choices", "settings.modern.filterRow",
            "settings.modern.chatIcons", "settings.modern.chatNames", "settings.modern.chatProjects", "settings.modern.chatTimes") {
            val details = ModernUi.details
            SettingsCardRow {
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.filterRow,
                    keywords = "quick filters switch agents monochrome icons row all chats") {
                    SettingsSwitch(L.settings.modern.filterRow, ModernUi.filterRow, ModernUi::showFilterRow)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatIcons,
                    keywords = "sessions history markers logos monochrome black white agent labels") {
                    SettingsSwitch(L.settings.modern.chatIcons, details.icons, { ModernUi.showDetails(details.copy(icons = it)) })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatNames,
                    keywords = "sessions history markers short names agent labels") {
                    SettingsSwitch(L.settings.modern.chatNames, details.names, { ModernUi.showDetails(details.copy(names = it)) })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatProjects,
                    keywords = "sessions history folders workspace subtitle") {
                    SettingsSwitch(L.settings.modern.chatProjects, details.projects, { ModernUi.showDetails(details.copy(projects = it)) })
                }
                SettingsRule()
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.chatTimes,
                    keywords = "sessions history dates timestamps last message updated") {
                    SettingsSwitch(L.settings.modern.chatTimes, details.times, { ModernUi.showDetails(details.copy(times = it)) })
                }
            }
        }
        if (section == CHAT_SIDEBAR) part("filterMenu", "choice", "settings.modern.filterIcons") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.CHAT_SIDEBAR, L.settings.modern.filterIcons, keywords = "sidebar agent filters dropdown color monochrome black white grayscale logos") {
                    SettingsChoice(
                        L.settings.modern.filterIcons, ModernUi.monochromeFilters,
                        listOf(false to L.settings.modern.color, true to L.settings.modern.mono),
                        ModernUi::useMonochromeFilters
                    )
                }
            }
        }
        if (section == AGENT_STEPS) part("steps", "switch", "settings.dialog.groupAgentSteps", "settings.dialog.foldAfterStepsInARow") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.AGENT_STEPS, L.settings.dialog.groupAgentSteps,
                    hint = L.settings.dialog.runsOfThinkingAndToolCalls, keywords = "fold collapse tool calls pill", jarvis = "group_agent_steps") {
                    SettingsSwitch(L.settings.dialog.groupAgentSteps, groupAgentSteps, onToggleGroupAgentSteps)
                }
                if (groupAgentSteps) {
                    SettingsRule()
                    SearchableSetting(SettingsSection.AGENT_STEPS, L.settings.dialog.foldAfterStepsInARow,
                        keywords = "group agent minimum pill", jarvis = "group_steps_min") {
                        SettingsChoice(L.settings.dialog.foldAfterStepsInARow, groupStepsMin,
                            (0..6).map { it to when (it) { 0 -> L.settings.alpha.zero; 1 -> L.settings.alpha.single; else -> L.settings.alpha.folds(it) } }, onSetGroupStepsMin)
                    }
                }
            }
        }
        if (section == MESSAGE_DETAILS) part("stats", "switch", "settings.dialog.showMessageStats", "settings.dialog.showReplyCost") {
            SettingsCardRow {
                SearchableSetting(SettingsSection.MESSAGE_DETAILS, L.settings.dialog.showMessageStats,
                    hint = L.settings.dialog.tokenCountsCachePercentageAndTime, keywords = "tokens usage time", jarvis = "show_message_stats") {
                    SettingsSwitch(L.settings.dialog.showMessageStats, showMessageStats, onToggleShowMessageStats)
                }
                SettingsRule()
                SearchableSetting(SettingsSection.MESSAGE_DETAILS, L.settings.dialog.showReplyCost,
                    hint = L.settings.dialog.whatEachReplyCostWhenTheAgent, keywords = "price money dollars reply") {
                    SettingsSwitch(L.settings.dialog.showReplyCost, cost,
                        ReplyCostSetting::set, enabled = showMessageStats,
                        hint = if (showMessageStats) L.settings.dialog.whatEachReplyCostWhenTheAgent else L.settings.personal.cost)
                }
            }
        }
        if (section == CHAT_HEADER) part("header", "icons", "settings.dialog.chatHeaderIcons",
            "settings.dialog.newChat", "settings.dialog.ideCodeEditor", "common.terminal", "settings.dialog.webBrowser",
            "common.notesToDos", "settings.dialog.filesFileExplorer", "settings.dialog.runBuildRunCommands") {
            // Chat Header Icons Card: shortcut buttons in the chat's top bar, next to the project
            ChatHeaderIconsCard(
                items = chatHeaderItems,
                onSetItems = onSetChatHeaderItems
            )
        }
    }
}

@Composable
private fun LinkSettings() {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    val scope = rememberCoroutineScope()
    val mode by prefs.chatLinkOpenMode.collectAsState(initial = prefs.getChatLinkOpenModeSync())
    val choices = listOf("ASK" to L.settings.dialog.chatLinksAsk,
        "IN_APP" to L.settings.dialog.chatLinksInApp, "EXTERNAL" to L.settings.dialog.chatLinksExternal)
    val selected = mode.uppercase()
    SettingsForm {
        part("domain", "sample") {
            SettingsPreview {
                val colors = MaterialTheme.colorScheme
                Row(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(12.dp)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(when (selected) {
                        "IN_APP" -> Icons.Outlined.Web
                        "EXTERNAL" -> Icons.Outlined.OpenInNew
                        else -> Icons.Outlined.HelpOutline
                    }, null, tint = colors.primary)
                    Column(Modifier.weight(1f)) {
                        Text(L.settings.alpha.domain, style = MaterialTheme.typography.titleMedium)
                        Text(choices.find { it.first == selected }?.second ?: L.settings.dialog.chatLinksAsk,
                            style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        part("links", "choice", "settings.dialog.chatLinksOpenIn") {
            SearchableSetting(SettingsSection.CHAT_LINKS, L.settings.dialog.chatLinksOpenIn,
                hint = L.settings.dialog.chatLinksOpenInHint, keywords = "browser url localhost link default") {
                Column {
                    SettingsGroupLabel(L.settings.dialog.chatLinksOpenIn)
                    SettingsCardRow {
                        choices.forEachIndexed { index, (id, label) ->
                            if (index > 0) SettingsRule()
                            CheckedSetting(label, id == selected) {
                                scope.launch { prefs.saveChatLinkOpenMode(id) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Both examples stay visible so the row color can be previewed before changing layouts. */
@Composable
private fun AgentPickerChoice(compact: Boolean) {
    val selected = ModernUi.compact == compact
    val label = if (compact) L.settings.modern.compact else L.settings.modern.row
    Column(
        Modifier.fillMaxWidth().settingsFocusRing()
            .selectable(selected, role = Role.RadioButton) { ModernUi.useCompactPicker(compact) }
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            RadioButton(selected, onClick = null)
        }
        EtaSurface(LocalChatScheme.current) {
            Box(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface, RoundedCornerShape(14.dp))
                    .padding(vertical = 6.dp).clearAndSetSemantics {},
                contentAlignment = Alignment.Center
            ) {
                if (compact) {
                    CompactAgentPickerSample(AgentKind.CLAUDE)
                } else {
                    val agents = listOf(AgentKind.AGY, AgentKind.CLAUDE, AgentKind.OPENCODE, AgentKind.CODEX)
                    AgentIconRow(
                        visibleAgents = agents,
                        selected = AgentKind.CLAUDE,
                        monochrome = ModernUi.monochromePicker,
                        statusColors = agents.associateWith { ai.antigem.theme.AppColors.success }
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarSample() {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FilterHeading(L.drawer.chatHistoryDrawer.allChats, true, Modifier.weight(1f))
            FilterHeading(L.common.allProjects, false, Modifier.weight(1f))
        }
        if (ModernUi.filterRow) {
            HistoryFilterIcons(listOf(HistorySource.All, HistorySource.Agent(AgentKind.AGY),
                HistorySource.Agent(AgentKind.CLAUDE), HistorySource.Agent(AgentKind.OPENCODE),
                HistorySource.Agent(AgentKind.CODEX)), HistorySource.All)
        }
        HistorySection(L.drawer.chatHistoryDrawer.today, first = true)
        SessionSample(team = false, selected = true)
        Spacer(Modifier.height(2.dp))
        SessionSample(team = true)
    }
}

@Composable
private fun SessionSample(team: Boolean, selected: Boolean = false) {
    val details = ModernUi.details
    val minutes = if (team) 12 else 2
    val time = ai.antigem.ui.drawer.formatRelativeTime(1L, 1L + minutes * 60_000L)
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp)
        .then(if (selected) Modifier.background(selectedSessionColor(), RoundedCornerShape(14.dp)) else Modifier)
        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SessionTitle(if (team) L.settings.personal.sampleOther else L.settings.personal.sampleTitle,
            selected, details.subtitle(if (team) null else L.settings.eta.sampleProject, time))
        if (team) {
            SessionMarker(details, team = L.teams.drawer.teamLabel)
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
            }
        } else SessionMarker(details, AgentKind.CLAUDE)
    }
}

@Composable
private fun HeaderSample(items: List<String>, floating: Boolean, telemetry: Boolean) {
    val density = LocalDensity.current
    val insets = ai.antigem.ui.chat.chatDrawingInsets()
    val direction = LocalLayoutDirection.current
    val pixels = LocalWindowInfo.current.containerSize.width - insets.getLeft(density, direction) - insets.getRight(density, direction)
    val width = with(density) { pixels.toDp() } - GlassTopAppBarDefaults.HorizontalPadding * 2
    val center = with(density) { 112.sp.toDp().coerceAtLeast(112.dp) }
    val shortcuts = ai.antigem.ui.chat.eligibleHeaderItems(items, !floating, !floating, floating)
    val layout = ai.antigem.ui.chat.headerLayout(shortcuts, floating, telemetry, width, center, LocalTalkBackOn.current)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = (maxWidth / width.coerceAtLeast(1.dp)).coerceIn(.15f, 1f)
        val slot = Modifier.size(ChatActionSlot * scale)
        val icon = slot.padding((ChatActionSlot - ChatActionIcon) / 2 * scale)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Menu, L.chat.screen.openDrawer, icon)
            Column(Modifier.weight(1f)) {
                Text(L.settings.personal.sampleTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    AgentLogo(AgentKind.CLAUDE, Modifier.size(16.dp))
                    Text(L.settings.eta.sampleProject, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            layout.visible.forEach { id ->
                val glyph = if (id == "newchat") slot.padding((ChatActionSlot - NewChatIconSize) / 2 * scale) else icon
                Icon(headerShortcutIcon(id), shortcutLabel(id), glyph)
            }
        }
    }
    val legend = layout.hidden
    if (legend.isNotEmpty()) Text(L.settings.alpha.overflow + " · " + legend.joinToString { shortcutLabel(it) },
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun LayoutKey(section: SettingsSection, items: List<String>, floating: Boolean, telemetry: Boolean,
    handle: String, pages: List<String>, orientation: String) {
    val edge = rememberFloatingSwitcherStyle() == "RIGHT_EDGE"
    val network by ai.antigem.data.netcap.NetcapFeature.active.collectAsState()
    SettingsPreview(label = if (section == FLOATING_PILLS) L.settings.personal.pillSetup else L.settings.alpha.layout) {
        if (section == CHAT_NAVIGATION) {
            HeaderSample(items, floating, telemetry)
            SettingsRule(0.dp)
            SessionSample(false)
            JumpDiagram(1f, handle, edge)
        } else PillExample(section, handle, pages.filter { it != "network" || network }, edge, orientation)
    }
}
