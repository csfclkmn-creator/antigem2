package ai.antigem.ui.settings.navigation

import ai.antigem.ui.navigation.restoreRoute
import ai.antigem.ui.navigation.saveRoute
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SettingsSearchNav
import ai.antigem.ui.settings.search.SearchTarget
import ai.antigem.ui.settings.chain
import android.os.Bundle
import androidx.compose.runtime.*

internal data class SettingsVisit(val id: Long, val route: SettingsRoute, val editor: Long = id)
internal val SettingsSection.serverEditor get() = this == SettingsSection.SERVERS ||
    (parent == SettingsSection.SERVERS && this != SettingsSection.UBUNTU_CHROOT)

/** The first page is the entry boundary, even when opened directly at an agent subpage.
 * A result marks one edge in this history. Links below it may cross section hierarchies. */
internal class SettingsNavigation(
    initial: SettingsRoute,
    searchVisible: MutableState<Boolean>,
    private val allowed: (SettingsSection) -> Boolean,
    private val unavailable: () -> Unit,
    private val dismiss: () -> Unit,
) {
    val search = SettingsSearchNav()
    private val pages = mutableStateListOf(SettingsVisit(1, initial))
    private var next = 2L
    val visit get() = pages.last()
    val current get() = visit.route
    val atRoot get() = pages.size == 1
    var searchOpen by searchVisible
        private set
    private var resultId: Long? = null
    private var delivered: SettingsLaunch? = null
    private var pendingLeave by mutableStateOf<(() -> Unit)?>(null)
    val confirmingLeave get() = pendingLeave != null
    var drafts: MutableMap<Long, ai.antigem.ui.settings.connections.ServerDraft> = mutableStateMapOf()
    val serversUnsaved get() = current.section.serverEditor && drafts[visit.editor]?.dirty == true
    var terminals: MutableMap<Long, ai.antigem.ui.settings.terminal.TerminalDraft> = mutableStateMapOf()
    val terminalDraft get() = terminals[visit.id]
    // Keep only the live editor callbacks here. No draft content enters a route or saved Bundle.
    val agentEdits = mutableStateMapOf<Long, () -> Unit>()
    val agentUnsaved get() = agentEdits.containsKey(visit.id)
    var teamRules: MutableMap<Long, ai.antigem.ui.teams.TeamRuleDraft> = mutableStateMapOf()
    val teamUnsaved get() = teamRules[visit.editor]?.dirty == true

    fun openRule(draft: ai.antigem.ui.teams.TeamRuleDraft) {
        if (current.section != SettingsSection.TEAMS_FRESH || searchOpen || confirmingLeave) return
        open(SettingsSection.TEAMS_RULE)
        if (current.section == SettingsSection.TEAMS_RULE) teamRules[visit.editor] = draft
    }

    fun carryOver() {
        if (current.section != SettingsSection.TEAMS_RULE || searchOpen || confirmingLeave) return
        search.clear()
        pages.add(SettingsVisit(next++, SettingsRoute.of(SettingsSection.TEAMS_CARRY), visit.editor))
    }

    val unsaved get() = teamUnsaved || serversUnsaved || terminalDraft?.dirty == true || agentUnsaved
    val saving get() = (current.section.serverEditor && drafts[visit.editor]?.saving == true) ||
        terminalDraft?.saving == true
    fun serverPage(section: SettingsSection) {
        if (!current.section.serverEditor || !section.serverEditor || !allowed(section) ||
            saving || confirmingLeave || searchOpen || current.section == section) return
        search.clear()
        val owner = visit.editor
        val previous = pages.indexOfLast { it.editor == owner && it.route.section == section }
        if (previous >= 0) while (pages.lastIndex > previous) pages.removeAt(pages.lastIndex)
        else pages.add(SettingsVisit(next++, SettingsRoute.of(section), owner))
    }

    fun guardedAction(action: () -> Unit) = leave(action)

    fun caller(id: Long) = pages.getOrNull(pages.indexOfFirst { it.id == id } - 1)?.route?.section

    fun contains(id: Long) = pages.any { it.id == id }

    private fun leave(action: () -> Unit) {
        if (confirmingLeave || saving) return
        if (unsaved) {
            val id = visit.id
            pendingLeave = { if (visit.id == id) action() }
        } else action()
    }

    fun keepEditing() { pendingLeave = null }

    fun discard() {
        val action = pendingLeave ?: return
        pendingLeave = null
        agentEdits.remove(visit.id)?.invoke()
        teamRules.remove(visit.editor)
        terminalDraft?.discard()
        drafts.remove(visit.editor)
        action()
    }

    fun done() = leave(dismiss)

    fun open(section: SettingsSection) = open(SettingsRoute.of(section))

    /** A modal editor is still a live caller even when setup is already below it in history. */
    fun openPrerequisite(section: SettingsSection) {
        val route = SettingsRoute.of(section)
        if (current != route) navigate(route) { pages.add(SettingsVisit(next++, route)) }
    }

    fun open(route: SettingsRoute) {
        if (current == route) return
        navigate(route) {
            // A setup page may link back to its waiting caller. Do not grow a loop.
            val previous = pages.indexOfLast { it.route == route }
            val result = pages.indexOfFirst { it.id == resultId }
            if (previous >= 0 && previous >= result) {
                while (pages.lastIndex > previous) pages.removeAt(pages.lastIndex)
            } else pages.add(SettingsVisit(next++, route))
        }
    }

    private fun navigate(route: SettingsRoute, action: () -> Unit) {
        if (!allowed(route.section)) return unavailable()
        leave {
            if (!allowed(route.section)) unavailable()
            else {
                search.clear()
                action()
            }
        }
    }

    fun receive(request: SettingsLaunch) {
        if (request === delivered || confirmingLeave || saving) return
        delivered = request
        val route = request.route
        if (route == null || !allowed(route.section)) return unavailable()
        if (route == current) {
            if (searchOpen) closeSearch()
            return
        }
        navigate(route) {
            val resumeResults = searchOpen
            closeSearch()
            pages.add(SettingsVisit(next++, route))
            if (resumeResults) resultId = visit.id
        }
    }

    fun openSearch() {
        if (saving) return
        search.clear()
        search.backToResults = false
        resultId = null
        searchOpen = true
    }

    fun closeSearch() {
        search.backToResults = false
        searchOpen = false
    }

    fun openResult(route: SettingsRoute?, onOpened: () -> Unit) {
        if (!searchOpen || route == null || !allowed(route.section)) return unavailable()
        val caller = current
        val target = if (caller is SettingsRoute.Ubuntu && route is SettingsRoute.Ubuntu && caller.path != null)
            route.copy(path = caller.path) else route
        navigate(target) {
            val page = SettingsVisit(next++, target)
            pages.add(page)
            resultId = page.id
            searchOpen = false
            onOpened()
        }
    }

    fun back() {
        when {
            confirmingLeave -> keepEditing()
            searchOpen -> closeSearch()
            saving -> return
            atRoot -> done()
            (current.section.serverEditor || current.section == SettingsSection.TEAMS_CARRY) &&
                pages[pages.lastIndex - 1].editor == visit.editor -> {
                pages.removeAt(pages.lastIndex)
                search.clear()
            }
            else -> leave {
                val removed = pages.removeAt(pages.lastIndex)
                search.clear()
                if (removed.id == resultId) {
                    resultId = null
                    search.backToResults = true
                    searchOpen = true
                }
                invalidate()
            }
        }
    }

    fun missingEntity(id: Long) {
        if (visit.id != id || searchOpen || confirmingLeave) return
        val parent = SettingsRoute.of(current.section.parent)
        if (!atRoot && pages[pages.lastIndex - 1].route == parent) back()
        else {
            search.clear()
            pages[pages.lastIndex] = SettingsVisit(next++, parent)
            if (resultId == id) resultId = visit.id
        }
        unavailable()
    }

    fun invalidate() {
        if (allowed(current.section)) return
        keepEditing()
        search.clear()
        val fallback = current.section.chain().asReversed().firstOrNull(allowed)
        while (pages.size > 1 && !allowed(current.section)) {
            if (visit.id == resultId) {
                search.backToResults = true
                searchOpen = true
                resultId = null
            }
            pages.removeAt(pages.lastIndex)
        }
        if (!allowed(current.section)) pages[0] = SettingsVisit(next++, fallback?.let { SettingsRoute.of(it) } ?: SettingsRoute.Home)
        unavailable()
    }

    fun save(): Bundle = Bundle().apply {
        putBoolean("return", search.backToResults)
        putLong("title", search.titleVisit ?: -1L)
        search.target?.let {
            putString("target", it.id)
            putString("targetPage", it.page)
            putString("targetTitle", it.title)
            putString("targetRow", it.row)
            putString("targetDependency", it.dependency)
            putString("targetKeywords", it.keywords)
            putInt("generatedRow", it.generatedRow ?: -1)
        }
        putLong("next", next)
        putLong("result", resultId ?: -1)
        putLongArray("ids", pages.map { it.id }.toLongArray())
        for (page in pages) putBundle(page.id.toString(), page.route.saveRoute().apply { putLong("editor", page.editor) })
    }

    fun restore(snapshot: Bundle, launch: SettingsLaunch?) {
        val ids = snapshot.getLongArray("ids") ?: return
        val recovered = ids.asList().mapNotNull { id ->
            snapshot.getBundle(id.toString())?.restoreRoute()?.let { SettingsVisit(id, it, snapshot.getBundle(id.toString())?.getLong("editor", id) ?: id) }
        }
        if (recovered.isEmpty()) return
        pages.clear()
        pages.addAll(recovered)
        next = snapshot.getLong("next")
        resultId = snapshot.getLong("result").takeIf { contains(it) }
        search.backToResults = snapshot.getBoolean("return")
        search.titleVisit = snapshot.getLong("title", -1L).takeIf { it == visit.id }
        snapshot.getString("target")?.takeIf { visit.id == resultId }?.let {
            search.target = SearchTarget(current.section, it, snapshot.getString("targetPage"),
                snapshot.getString("targetTitle").orEmpty(), visit.id,
                row = snapshot.getString("targetRow") ?: it.substringAfter('/'),
                dependency = snapshot.getString("targetDependency"),
                generatedRow = snapshot.getInt("generatedRow", -1).takeIf { index -> index >= 0 },
                keywords = snapshot.getString("targetKeywords"))
        }
        delivered = launch
    }
}
