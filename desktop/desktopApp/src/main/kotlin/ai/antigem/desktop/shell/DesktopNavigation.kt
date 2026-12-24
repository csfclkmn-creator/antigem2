package ai.antigem.desktop.shell

import ai.antigem.AppViewMode
import ai.antigem.data.agent.PinnedChatsStore
import ai.antigem.data.remote.HostFileUri
import ai.antigem.desktop.profile.Access
import ai.antigem.desktop.profile.DesktopHistoryPrefs
import ai.antigem.desktop.profile.Preferences
import ai.antigem.desktop.profile.ProfileRef
import ai.antigem.desktop.transport.Project
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.ui.drawer.HistoryListState
import ai.antigem.ui.navigation.AppDeepLink
import ai.antigem.ui.navigation.ChatTarget
import ai.antigem.ui.navigation.DesktopDeepLinkDecision
import ai.antigem.ui.navigation.DesktopDeepLinkPolicy
import ai.antigem.ui.navigation.HistoryListAnchor
import ai.antigem.ui.navigation.NavigationEntry
import ai.antigem.ui.navigation.NavigationStack
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Pending user action paused behind the unsaved-buffer guard (workspace switch, disconnect, or deep link).
 */
internal data class PendingGuardedAction(
    val label: String,
    val execute: (discardDraft: Boolean) -> Unit,
)

/**
 * Single window-scoped navigation, sidebar, layout and history controller.
 *
 * Hoisted above Compact / Split / Wide layout switches so resizing or monitor moves
 * never recreate models, drop focus, or lose active selection, filters or drafts.
 */
@Stable
internal class DesktopNavigationController(
    private val scope: CoroutineScope,
    private val preferences: Preferences,
    private val workspace: WorkspaceController,
    initialPlacement: Placement,
    val enabledModes: Set<AppViewMode> = DEFAULT_ENABLED_MODES,
    val enabledAgents: Set<AgentKind> = DEFAULT_ENABLED_AGENTS,
    val enabledSettingsSections: Set<String> = DEFAULT_SETTINGS_SECTIONS,
) {
    private val sanitized = initialPlacement.sanitized(enabledModes, enabledSettingsSections, enabledAgents)

    val stack: NavigationStack = NavigationStack(
        initial = AppViewMode.CHAT,
        supported = { it in enabledModes && it != AppViewMode.BROWSER },
        restored = NavigationStack.restoreEntries(
            records = sanitized.placement.navigation,
            enabledModes = enabledModes,
            enabledSettingsSections = enabledSettingsSections,
            enabledAgents = enabledAgents,
        ).entries,
    )

    val historyList: HistoryListState = HistoryListState(LazyListState())
    var searchList by mutableStateOf<HistoryListState?>(null)

    var compactDrawerOpen by mutableStateOf(stack.top.drawerOpen)
    var groupByWorkspace by mutableStateOf(sanitized.placement.groupByWorkspace)
    var showArchived by mutableStateOf(sanitized.placement.showArchived)
    var activeWorkspacePath by mutableStateOf(sanitized.placement.selectedWorkspacePath)
    var layoutResetNotice by mutableStateOf(if (sanitized.layoutReset) L.desktopNav.layoutResetNotice else null)
    var deepLinkNotice by mutableStateOf<String?>(null)
    var pendingGuard by mutableStateOf<PendingGuardedAction?>(null)
    var pendingDeepLinkChat by mutableStateOf<ChatTarget?>(null)
    var pendingDeepLinkNewChat by mutableStateOf(false)
    var focusChatRequest by mutableStateOf(0)
        private set

    private val panelsByWorkspace = mutableStateMapOf<String, WorkspacePanelState>().apply {
        putAll(sanitized.placement.workspacePanels)
    }

    private var activeProfileRef: ProfileRef? = null
    private var historyPrefsRevision: String? = null
    private var historyPersistJob: Job? = null

    val pinnedStore: PinnedChatsStore = PinnedChatsStore(
        onPersist = { persistHistoryPrefs() }
    )

    val top: NavigationEntry get() = stack.top
    val visitId: Long get() = stack.top.id
    val hasCaller: Boolean get() = stack.hasCaller
    val isSettingsOpen: Boolean get() = stack.top.isSettings
    val activeSettingsSection: String? get() = stack.top.settingsSection

    private val settingsSubpages = mutableStateMapOf<Long, List<String>>()

    val activeWorkspaceKey: String
        get() = activeWorkspacePath?.takeIf { it.isNotBlank() }?.let { HostFileUri.folderKey(it) }
            ?: Placement.DEFAULT_WORKSPACE_KEY

    fun panelState(workspaceKey: String = activeWorkspaceKey): WorkspacePanelState =
        (panelsByWorkspace[workspaceKey] ?: WorkspacePanelState()).clamped()

    fun updatePanel(workspaceKey: String = activeWorkspaceKey, transform: (WorkspacePanelState) -> WorkspacePanelState) {
        val next = transform(panelState(workspaceKey)).clamped()
        panelsByWorkspace[workspaceKey] = next
        while (panelsByWorkspace.size > Placement.MAX_WORKSPACE_PANELS) {
            val oldest = panelsByWorkspace.keys.firstOrNull { it != workspaceKey } ?: break
            panelsByWorkspace.remove(oldest)
        }
    }

    fun toggleSidebar(layout: DesktopLayoutMode) {
        if (layout == DesktopLayoutMode.COMPACT) {
            compactDrawerOpen = !compactDrawerOpen
            if (!compactDrawerOpen) {
                closeSearch()
                focusChatRequest++
            }
        } else {
            updatePanel { it.copy(sidebarExpanded = !it.sidebarExpanded) }
        }
    }

    fun closeCompactDrawer() {
        if (compactDrawerOpen) {
            compactDrawerOpen = false
            closeSearch()
            focusChatRequest++
        }
    }

    fun resizeSidebar(widthDp: Int, workspaceKey: String = activeWorkspaceKey) {
        updatePanel(workspaceKey) { it.copy(sidebarWidthDp = widthDp) }
    }

    fun toggleInspector(workspaceKey: String = activeWorkspaceKey) {
        updatePanel(workspaceKey) { it.copy(inspectorExpanded = !it.inspectorExpanded) }
    }

    fun resizeInspector(widthDp: Int, workspaceKey: String = activeWorkspaceKey) {
        updatePanel(workspaceKey) { it.copy(inspectorWidthDp = widthDp) }
    }

    fun startSearch() {
        if (searchList == null) searchList = historyList.search()
    }

    fun closeSearch() {
        if (searchList != null) searchList = null
    }

    fun setGroupByWorkspacePref(enabled: Boolean) {
        if (groupByWorkspace == enabled) return
        groupByWorkspace = enabled
        persistHistoryPrefs()
    }

    fun setShowArchivedPref(enabled: Boolean) {
        if (showArchived == enabled) return
        showArchived = enabled
        persistHistoryPrefs()
    }

    /** Load profile-scoped pinned IDs and history display preferences on profile selection. */
    fun bindProfile(ref: ProfileRef?) {
        if (activeProfileRef == ref) return
        activeProfileRef = ref
        historyPrefsRevision = null
        if (ref == null) {
            pinnedStore.replaceAll(emptySet(), persist = false)
            return
        }
        scope.launch {
            when (val loaded = preferences.history(ref).read()) {
                is Access.Ready -> {
                    if (activeProfileRef != ref) return@launch
                    historyPrefsRevision = loaded.value.revision
                    val prefs = loaded.value.preferences
                    pinnedStore.replaceAll(prefs.pinnedIds, persist = false)
                    groupByWorkspace = prefs.groupByWorkspace
                    showArchived = prefs.showArchived
                }
                Access.Problem.MISSING -> {
                    if (activeProfileRef != ref) return@launch
                    historyPrefsRevision = null
                    pinnedStore.replaceAll(emptySet(), persist = false)
                }
                is Access.Problem -> Unit
            }
        }
    }

    private fun persistHistoryPrefs() {
        val ref = activeProfileRef ?: return
        val snapshot = DesktopHistoryPrefs(
            pinnedIds = pinnedStore.ids.value,
            groupByWorkspace = groupByWorkspace,
            showArchived = showArchived,
        )
        historyPersistJob?.cancel()
        historyPersistJob = scope.launch {
            val file = preferences.history(ref)
            when (val saved = file.save(historyPrefsRevision, snapshot)) {
                is Access.Ready -> historyPrefsRevision = saved.value.revision
                Access.Problem.STALE -> {
                    // Another window modified history.prefs concurrently: reload, merge pins, retry once.
                    val latest = file.read()
                    if (latest is Access.Ready && activeProfileRef == ref) {
                        val merged = snapshot.copy(pinnedIds = latest.value.preferences.pinnedIds + snapshot.pinnedIds)
                        when (val retried = file.save(latest.value.revision, merged)) {
                            is Access.Ready -> {
                                historyPrefsRevision = retried.value.revision
                                pinnedStore.replaceAll(merged.pinnedIds, persist = false)
                            }
                            else -> Unit
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    private fun captureCurrentVisit() {
        val current = stack.top
        if (!current.isSettings && current.pane == AppViewMode.CHAT) {
            current.drawerOpen = compactDrawerOpen
            current.anchor = HistoryListAnchor(historyList, searchList)
            current.workspacePath = activeWorkspacePath
            val conv = workspace.codex.state.value.currentConversation
            if (conv != null) {
                current.chat = ChatTarget(conv.id, conv.agent)
            }
        }
    }

    fun openSettings(section: String = SETTINGS_MAIN, fromDrawer: Boolean = false) {
        val valid = section.uppercase().takeIf { it in enabledSettingsSections } ?: SETTINGS_MAIN
        val wasSettings = stack.top.isSettings
        if (!wasSettings) captureCurrentVisit()
        stack.settings(valid, fromDrawer)
        val id = stack.top.id
        val currentPath = settingsSubpages[id].orEmpty()
        settingsSubpages[id] = if (!wasSettings || currentPath.isEmpty()) {
            listOf(valid)
        } else if (currentPath.lastOrNull() == valid) {
            currentPath
        } else {
            currentPath + valid
        }
    }

    /** Dismisses the entire active Settings visit immediately (Done button), returning to the exact caller. */
    fun closeSettings(expectedVisitId: Long = visitId): Boolean {
        if (!stack.top.isSettings || visitId != expectedVisitId) return false
        settingsSubpages.remove(expectedVisitId)
        return popVisit(expectedVisitId)
    }

    fun openConnections(fromDrawer: Boolean = false) {
        openSettings(SETTINGS_CONNECTIONS, fromDrawer)
    }

    fun openChat(target: ChatTarget? = null, workspacePath: String? = null) {
        if (stack.activeMode == AppViewMode.CHAT && target != null) {
            val cur = workspace.codex.state.value.currentConversation
            if (cur?.id == target.id && cur.agent == target.agent) {
                closeCompactDrawer()
                return
            }
        }
        captureCurrentVisit()
        val pushed = stack.push(AppViewMode.CHAT, target, workspacePath ?: activeWorkspacePath)
        if (!pushed && stack.top.isSettings) {
            stack.push(AppViewMode.CHAT, target, workspacePath ?: activeWorkspacePath)
        }
        closeCompactDrawer()
        if (target != null) {
            if (workspace.codex.state.value.sessionReady) {
                workspace.codex.selectConversation(target.id)
            } else {
                pendingDeepLinkChat = target
            }
        }
        focusChatRequest++
    }

    /** Pops a Settings subpage if present, or pops exactly [expectedVisitId] and restores the exact caller. */
    fun back(expectedVisitId: Long = visitId): Boolean {
        if (visitId != expectedVisitId) return false
        if (stack.top.isSettings) {
            val path = settingsSubpages[expectedVisitId].orEmpty()
            if (path.size > 1) {
                val next = path.dropLast(1)
                settingsSubpages[expectedVisitId] = next
                stack.top.settingsSection = next.last()
                return true
            }
            settingsSubpages.remove(expectedVisitId)
        }
        return popVisit(expectedVisitId)
    }

    private fun popVisit(expectedVisitId: Long): Boolean {
        if (visitId != expectedVisitId || !stack.hasCaller) return false
        captureCurrentVisit()
        if (!stack.pop(expectedVisitId)) return false
        val restored = stack.top
        if (!restored.isSettings && restored.pane == AppViewMode.CHAT) {
            restored.anchor?.restore(historyList, searchList) { searchList = it }
            compactDrawerOpen = restored.drawerOpen
            restored.chat?.let { target ->
                val current = workspace.codex.state.value.currentConversation
                if (workspace.codex.state.value.sessionReady && current?.id != target.id) {
                    workspace.codex.selectConversation(target.id)
                }
            }
            if (!restored.drawerOpen) focusChatRequest++
        }
        return true
    }

    /** Guarded workspace switch: warns if the active chat has an unsaved buffer or pending attachment/queue. */
    fun requestWorkspaceSwitch(project: Project?, force: Boolean = false) {
        val nextPath = project?.path?.takeIf { it.isNotBlank() }
        if (activeWorkspacePath == nextPath && workspace.codex.state.value.selectedWorkspace?.path == nextPath) return
        val apply: (Boolean) -> Unit = { discard ->
            if (discard) workspace.codex.discardCurrentDraft()
            activeWorkspacePath = nextPath
            if (workspace.codex.state.value.open) {
                workspace.codex.selectWorkspace(project)
            }
            focusChatRequest++
        }
        if (!force && workspace.codex.hasUnsavedBuffer()) {
            pendingGuard = PendingGuardedAction(
                label = project?.name ?: L.desktopCodex.noWorkspace,
                execute = apply,
            )
        } else {
            apply(false)
        }
    }

    /** Guarded disconnect / profile switch so unsent buffers are never silently dropped. */
    fun requestGuardedAction(label: String, force: Boolean = false, action: (discardDraft: Boolean) -> Unit) {
        if (!force && workspace.codex.hasUnsavedBuffer()) {
            pendingGuard = PendingGuardedAction(label, action)
        } else {
            action(false)
        }
    }

    fun confirmGuard(discardDraft: Boolean) {
        val pending = pendingGuard ?: return
        pendingGuard = null
        pending.execute(discardDraft)
    }

    fun cancelGuard() {
        pendingGuard = null
    }

    /** Sync active workspace when Codex resolves or falls back from a deleted project. */
    fun syncWorkspaceFromSession(selectedWorkspace: Project?) {
        val path = selectedWorkspace?.path?.takeIf { it.isNotBlank() }
        if (workspace.codex.state.value.sessionReady && activeWorkspacePath != path) {
            activeWorkspacePath = path
        }
    }

    /** Deliver queued deep-link chat/new-chat once Codex session becomes ready. */
    fun flushPendingDeepLinks() {
        if (!workspace.codex.state.value.sessionReady) return
        val target = pendingDeepLinkChat
        if (target != null) {
            pendingDeepLinkChat = null
            workspace.codex.selectConversation(target.id)
        } else if (pendingDeepLinkNewChat) {
            pendingDeepLinkNewChat = false
            workspace.codex.newChat()
        }
    }

    /**
     * Evaluates and routes an incoming `antigem://` deep link using [DesktopDeepLinkPolicy].
     * Permanently rejects Browser and Mini Apps destinations.
     */
    fun handleDeepLink(rawUri: String): Boolean {
        return when (val decision = DesktopDeepLinkPolicy.evaluate(rawUri, enabledModes, enabledAgents, enabledSettingsSections)) {
            is DesktopDeepLinkDecision.Reject -> {
                deepLinkNotice = when (decision.reason) {
                    DesktopDeepLinkDecision.Reason.BROWSER_EXCLUDED -> L.desktopNav.deepLinkBrowserBlocked
                    DesktopDeepLinkDecision.Reason.MINI_APPS_EXCLUDED -> L.desktopNav.deepLinkMiniAppsBlocked
                    else -> L.desktopNav.deepLinkUnsupported
                }
                false
            }
            is DesktopDeepLinkDecision.Accept -> {
                deepLinkNotice = null
                when (val link = decision.link) {
                    is AppDeepLink.Chat -> openChat(ChatTarget(link.id, link.agent))
                    is AppDeepLink.Reply -> openChat(ChatTarget(link.id, link.agent))
                    is AppDeepLink.NewChat -> {
                        captureCurrentVisit()
                        stack.push(AppViewMode.CHAT)
                        closeCompactDrawer()
                        if (workspace.codex.state.value.sessionReady) {
                            workspace.codex.newChat()
                        } else {
                            pendingDeepLinkNewChat = true
                        }
                    }
                    is AppDeepLink.OpenPage -> {
                        val mode = AppViewMode.entries.find { it.name == link.modeName } ?: return false
                        if (mode == AppViewMode.CHAT) openChat() else {
                            captureCurrentVisit()
                            stack.push(mode)
                        }
                    }
                    is AppDeepLink.Settings -> openSettings(link.section ?: SETTINGS_MAIN, fromDrawer = false)
                    else -> return false
                }
                true
            }
        }
    }

    fun dismissNotices() {
        layoutResetNotice = null
        deepLinkNotice = null
    }

    /** Export only validated identifiers and per-workspace panel bounds into [Placement]. */
    fun applyToPlacement(base: Placement): Placement = base.copy(
        workspacePanels = panelsByWorkspace.toMap(),
        navigation = stack.toSavedRecords(),
        selectedWorkspacePath = activeWorkspacePath,
        groupByWorkspace = groupByWorkspace,
        showArchived = showArchived,
    )

    companion object {
        const val SETTINGS_MAIN = "MAIN"
        const val SETTINGS_APPEARANCE = "APPEARANCE"
        const val SETTINGS_CONNECTIONS = "CONNECTIONS"
        const val SETTINGS_CODEX = "CODEX"

        val DEFAULT_ENABLED_MODES: Set<AppViewMode> = setOf(AppViewMode.CHAT)
        val DEFAULT_ENABLED_AGENTS: Set<AgentKind> = setOf(AgentKind.CODEX)
        val DEFAULT_SETTINGS_SECTIONS: Set<String> = setOf(
            SETTINGS_MAIN,
            SETTINGS_APPEARANCE,
            SETTINGS_CONNECTIONS,
            SETTINGS_CODEX,
        )
    }
}
