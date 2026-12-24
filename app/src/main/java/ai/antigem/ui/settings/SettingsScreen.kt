package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.navigation.SettingsLeaveDialog
import androidx.compose.material3.MaterialTheme
import ai.antigem.ui.settings.navigation.SettingsAvailability
import ai.antigem.ui.settings.navigation.SettingsLaunch
import ai.antigem.ui.settings.navigation.SettingsNavigation
import ai.antigem.ui.settings.navigation.SettingsRoute
import ai.antigem.ui.settings.search.*
import android.widget.Toast
import ai.antigem.ui.navigation.BackBranch
import android.os.Bundle
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext

/** One visit. The caller binds feature data, actions and any window-specific handoffs. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(
    launch: SettingsLaunch?,
    availability: SettingsAvailability,
    mcpNames: @Composable () -> List<String>,
    windowVisible: Boolean,
    onDismiss: () -> Unit,
    serverDrafts: MutableMap<Long, ai.antigem.ui.settings.connections.ServerDraft>? = null,
    terminalDrafts: MutableMap<Long, ai.antigem.ui.settings.terminal.TerminalDraft>? = null,
    teamRules: MutableMap<Long, ai.antigem.ui.teams.TeamRuleDraft>? = null,
    content: @Composable (ai.antigem.ui.settings.navigation.SettingsVisit, SettingsNavigation) -> Unit,
) {
    val context = LocalContext.current
    val presented = windowVisible && LocalSettingsPresented.current && launch != null
    val ready = LocalSettingsReady.current && presented
    val access by rememberUpdatedState(availability)
    val dismiss by rememberUpdatedState(onDismiss)
    val searchVisible = rememberSaveable { mutableStateOf(false) }
    // A direct backup link can show the local setup requirement without mounting any runner.
    fun canVisit(section: SettingsSection) = section == SettingsSection.BACKUPS || access.allows(section)
    val waitingForInstallState = launch?.route?.section == SettingsSection.BACKUPS &&
        !availability.remote && availability.localInstalled == null
    fun createNavigation() = SettingsNavigation(
            initial = launch?.route?.takeIf { waitingForInstallState || canVisit(it.section) } ?: SettingsRoute.Home,
            searchVisible = searchVisible,
            allowed = ::canVisit,
            unavailable = { Toast.makeText(context, L.settings.dialog.pageUnavailable, Toast.LENGTH_SHORT).show() },
            dismiss = { dismiss() }
        )
    val nav = rememberSaveable(saver = Saver<SettingsNavigation, Bundle>(
        save = { it.save() },
        restore = { saved -> createNavigation().apply { restore(saved, launch) } }
    )) { createNavigation() }
    if (serverDrafts != null) nav.drafts = serverDrafts
    if (teamRules != null) nav.teamRules = teamRules
    if (terminalDrafts != null) nav.terminals = terminalDrafts
    val pageStates = rememberSaveableStateHolder()
    // A cross-link may pop several visits, including pages already out of composition.
    val retainedIds = remember { mutableSetOf<Long>() }
    SideEffect {
        retainedIds.removeAll { id ->
            if (nav.contains(id)) false else {
                pageStates.removeState(id)
                true
            }
        }
        retainedIds.add(nav.visit.id)
    }
    LaunchedEffect(launch, presented, waitingForInstallState, nav.confirmingLeave, nav.saving) {
        if (presented && launch != null && !waitingForInstallState && !nav.confirmingLeave) nav.receive(launch)
    }
    val current = nav.current
    if (presented && !canVisit(current.section)) LaunchedEffect(current) { nav.invalidate() }
    if (presented && nav.confirmingLeave) SettingsLeaveDialog(nav)
    val window = ai.antigem.ui.navigation.LocalWindowNavigation.current
    val windowVisit = window.visitId
    val activeVisit = nav.visit
    val searching = nav.searchOpen
    val stillPresented by rememberUpdatedState(presented)
    PredictiveBackHandler(enabled = presented) { events ->
        window.preview.track(events, window.history, windowVisit, nav.atRoot && !searching && !nav.unsaved)
        if (stillPresented && windowVisit == window.visitId && activeVisit.id == nav.visit.id && searching == nav.searchOpen) nav.back()
    }

    val search = rememberSettingsSearchState()
    var settledId by remember { mutableLongStateOf(activeVisit.id) }
    val settled = ready && settledId == activeVisit.id
    var retry by remember { mutableIntStateOf(0) }
    val load = rememberSettingsIndex(availability, settled && searching, mcpNames, retry)
    val searchFocus = remember(activeVisit.id) { FocusRequester() }
    SearchReturnFocus(nav, presented, settled, searchFocus)
    val surface = MaterialTheme.colorScheme.surface
    Surface(Modifier.fillMaxSize(), color = surface) {
        SettingsPages(activeVisit) { page, stationary ->
            val foreground = activeVisit.id == page.id
            val active = presented && foreground && !searching && !nav.confirmingLeave
            if (foreground) SideEffect { settledId = if (stationary) page.id else -1L }
            fun ownsPage() = active && nav.visit.id == page.id && !nav.searchOpen
            BackBranch(active) {
                pageStates.SaveableStateProvider(page.id) {
                    CompositionLocalProvider(LocalSettingsSearchNav provides if (active) nav.search else null) {
                        SettingsScaffold(
                            title = page.route.title,
                            searchFocus = if (foreground) searchFocus else remember { FocusRequester() },
                            active = active, settled = stationary,
                            back = { if (ownsPage()) nav.back() },
                            close = { if (ownsPage()) nav.done() },
                            search = {
                                if (ownsPage()) {
                                    search.reset()
                                    nav.openSearch()
                                }
                            }
                        ) {
                            if (canVisit(page.route.section)) content(page, nav)
                            else if (waitingForInstallState) LegacySettingsBody {
                                androidx.compose.material3.Text(L.common.loading)
                            }
                        }
                    }
                }
            }
        }
        if (searching && presented) {
            SettingsSearchOverlay(nav, search, load, settled) { retry++ }
        }
    }
}
