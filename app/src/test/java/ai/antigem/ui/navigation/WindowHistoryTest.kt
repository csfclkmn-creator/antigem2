package ai.antigem.ui.navigation

import ai.antigem.AppViewMode
import ai.antigem.AppViewMode.*
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.navigation.SettingsLaunch
import ai.antigem.ui.teams.TeamsEntry
import ai.antigem.ui.teams.TeamsHistory
import ai.antigem.ui.teams.TeamsRoute
import org.junit.Assert.*
import org.junit.Test

class WindowHistoryTest {
    private val main = WindowHistory(CHAT, floating = false)
    private val bubble = WindowHistory(CHAT, floating = true)

    private fun WindowHistory.expectBack(mode: AppViewMode) {
        assertTrue(pop(top.id))
        assertEquals(mode, activeMode)
    }

    @Test fun everyCallerIsRestoredExactlyOnce() {
        main.push(IDE)
        main.push(FILES)
        main.push(NOTES)
        val notes = main.top.id
        main.expectBack(FILES)
        assertFalse(main.pop(notes))
        main.expectBack(IDE)
        main.expectBack(CHAT)
        assertFalse(main.pop(main.top.id))
    }

    @Test fun browserIsAValidCallerIncludingWhenRevisited() {
        main.push(BROWSER)
        val first = main.top
        for (mode in listOf(NOTES, IDE, TERMINAL, FILES, TEAMS, PRIVATE_SPACE)) {
            main.push(mode)
            main.push(mode)
            main.expectBack(BROWSER)
            assertSame(first, main.top)
        }
        main.push(IDE)
        main.push(BROWSER)
        assertNotEquals(first.id, main.top.id)
        main.expectBack(IDE)
        main.expectBack(BROWSER)
    }

    @Test fun floatingUsesItsOwnSupportedHistory() {
        main.push(FILES)
        bubble.push(IDE)
        bubble.push(NETWORK)
        bubble.push(TEAMS)
        bubble.push(TERMINAL)
        bubble.expectBack(IDE)
        bubble.push(BROWSER)
        bubble.expectBack(IDE)
        bubble.expectBack(CHAT)
        assertEquals(FILES, main.activeMode)
    }

    @Test fun drawerSettingsSurviveTeamsAndADistinctChat() {
        main.top.chat = ChatTarget("old", AgentKind.CLAUDE)
        main.top.drawerOpen = true
        val previous = main.top
        main.settings(SettingsLaunch(SettingsSection.MAIN), fromDrawer = true)
        val settings = main.top
        main.push(TEAMS)
        val teams = main.top
        main.push(CHAT, chat = ChatTarget("dm", AgentKind.CODEX))
        assertEquals("dm", main.chatVisit?.chat?.id)
        main.expectBack(TEAMS)
        assertSame(teams, main.top)
        assertTrue(main.pop(teams.id))
        assertSame(settings, main.top)
        assertTrue(main.top.fromDrawer)
        assertNull(main.activeMode)
        main.expectBack(CHAT)
        assertSame(previous, main.top)
        assertTrue(main.top.drawerOpen)
        assertEquals("old", main.top.chat?.id)
    }

    @Test fun nestedTerminalGearDoesNotDismissItsCaller() {
        for (window in listOf(main, bubble)) {
            window.push(TERMINAL)
            val first = window.top
            window.settings(SettingsLaunch(SettingsSection.TERMINAL))
            val outer = window.top
            window.push(TERMINAL)
            assertNotEquals(first.id, window.top.id)
            window.settings(SettingsLaunch(SettingsSection.TERMINAL))
            assertEquals(2, window.settingsVisits.size)
            assertFalse(window.pop(outer.id))
            window.expectBack(TERMINAL)
            assertTrue(window.pop(window.top.id))
            assertSame(outer, window.top)
            window.expectBack(TERMINAL)
            assertSame(first, window.top)
        }
    }

    @Test fun disabledNetworkCannotBeRevealedUnderSettings() {
        main.push(IDE)
        main.push(NETWORK)
        main.settings(SettingsLaunch(SettingsSection.NETWORK_INTERCEPTOR))
        val id = main.top.id
        main.removeNetwork()
        assertEquals(id, main.top.id)
        assertTrue(main.top.isSettings)
        main.expectBack(IDE)
    }

    @Test fun externalTeamsRequestsDoNotAppendToHiddenRoutes() {
        main.push(TEAMS)
        val old = requireNotNull(main.top.teamsHistory)
        old.push(old.top.id, TeamsRoute.TeamRoute("old-team"))
        main.push(CHAT)
        for (kind in TeamsEntry.Kind.entries) {
            main.push(TEAMS, teams = TeamsEntry(kind, "target"))
            val fresh = requireNotNull(main.top.teamsHistory)
            assertFalse(fresh.canPop)
            assertEquals(kind == TeamsEntry.Kind.NEEDS, fresh.needs)
            fresh.pop(fresh.top.id) { main.expectBack(CHAT) }
        }
        main.expectBack(TEAMS)
        assertEquals(TeamsRoute.TeamRoute("old-team"), old.top.route)
    }

    @Test fun taskReturnsToTheSameTeamAndDuplicatePopIsInert() {
        val local = TeamsHistory(null, hasCaller = true)
        local.push(local.top.id, TeamsRoute.TeamRoute("team"))
        val team = local.top
        local.push(team.id, TeamsRoute.TaskRoute("task"))
        val task = local.top
        repeat(2) { local.pop(task.id) { fail("Unexpected window exit") } }
        assertSame(team, local.top)
    }

    @Test fun coldDetailHasHomeAsFallback() {
        val local = TeamsHistory(TeamsEntry(TeamsEntry.Kind.MEMBER, "member"), hasCaller = false)
        local.pop(local.top.id) { fail("Missing Home") }
        assertEquals(TeamsRoute.Home, local.top.route)
    }
}
