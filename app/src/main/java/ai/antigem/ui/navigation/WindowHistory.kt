package ai.antigem.ui.navigation

import ai.antigem.AppViewMode
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.settings.navigation.SettingsLaunch
import ai.antigem.ui.teams.TeamsEntry
import ai.antigem.ui.teams.TeamsHistory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The pane is the drawing behind a Settings visit. It does not own input until revealed. */
internal class WindowVisit(
    val id: Long,
    val pane: AppViewMode,
    launch: SettingsLaunch? = null,
    val fromDrawer: Boolean = false,
    val teams: TeamsEntry? = null,
) {
    var settings by mutableStateOf(launch)
    val teamsHistory = if (pane == AppViewMode.TEAMS && launch == null) TeamsHistory(teams, hasCaller = id != 1L) else null
    var chat: ChatTarget? = null
    var unsent: ai.antigem.domain.model.Conversation? = null
    var sharedDraft = false
    val conversations = mutableStateListOf<String>()
    var terminalSessionId: String? = null
    var drawerOpen = false
    var anchor: DrawerAnchor? = null
    val isSettings get() = settings != null
}

internal class WindowHistory(
    initial: AppViewMode,
    val floating: Boolean,
    restored: List<WindowVisit> = emptyList()
) {
    private val visits = mutableStateListOf<WindowVisit>().apply {
        addAll(restored.filter { supported(it.pane) })
        if (isEmpty()) add(WindowVisit(1, initial.takeIf(::supported) ?: AppViewMode.CHAT))
    }
    private var nextId = visits.maxOf { it.id } + 1
    val top get() = visits.last()
    val pane get() = top.pane
    val activeMode get() = pane.takeUnless { top.isSettings }
    val stack get() = visits.toList()
    val chatVisit get() = visits.lastOrNull { !it.isSettings && it.pane == AppViewMode.CHAT }
    val teamsVisit get() = visits.lastOrNull { !it.isSettings && it.pane == AppViewMode.TEAMS }
    val settingsVisits get() = visits.filter { it.isSettings }
    val hasCaller get() = visits.size > 1
    val nextVisitId get() = nextId
    val caller get() = visits.getOrNull(visits.lastIndex - 1)

    private fun supported(mode: AppViewMode) = !floating || when (mode) {
        AppViewMode.CHAT, AppViewMode.IDE, AppViewMode.TERMINAL, AppViewMode.BROWSER -> true
        else -> false
    }

    fun push(mode: AppViewMode, chat: ChatTarget? = null, teams: TeamsEntry? = null) {
        if (!supported(mode)) return
        if (activeMode == mode && (chat == null || chat == top.chat) && (teams == null || teams == top.teams)) return
        visits.add(WindowVisit(nextId++, mode, teams = teams).also { it.chat = chat })
    }

    fun settings(request: SettingsLaunch, fromDrawer: Boolean = false) {
        if (top.isSettings) {
            // A new link is delivered through the active editor's leave guard.
            top.settings = request
        } else {
            visits.add(WindowVisit(nextId++, pane, request, fromDrawer))
        }
    }

    /** Consume exactly the visit that initiated the action. A stale completion is inert. */
    fun pop(expected: Long): Boolean {
        if (top.id != expected || !hasCaller) return false
        visits.removeAt(visits.lastIndex)
        return true
    }

    fun removeNetwork() {
        if (visits.none { it.pane == AppViewMode.NETWORK }) return
        var underlying = AppViewMode.CHAT
        val kept = mutableListOf<WindowVisit>()
        for (visit in visits) {
            if (visit.pane != AppViewMode.NETWORK) {
                kept.add(visit)
                if (!visit.isSettings) underlying = visit.pane
            } else if (visit.isSettings) {
                if (kept.isEmpty()) kept.add(WindowVisit(nextId++, underlying))
                kept.add(WindowVisit(visit.id, underlying, visit.settings))
            }
        }
        if (kept.isEmpty()) kept.add(WindowVisit(nextId++, AppViewMode.CHAT))
        visits.clear()
        visits.addAll(kept)
    }
}
