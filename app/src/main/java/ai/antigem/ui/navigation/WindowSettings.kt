package ai.antigem.ui.navigation

import ai.antigem.data.power.WorkPower
import ai.antigem.AppViewMode
import ai.antigem.theme.EtaSurface
import ai.antigem.theme.LocalBaseScheme
import ai.antigem.ui.chat.*
import ai.antigem.ui.components.NetworkInspectorDialog
import ai.antigem.ui.components.hiddenWhileOffscreen
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.terminal.LocalUpdateView
import ai.antigem.ui.settings.terminal.TermuxUpdateHost
import ai.antigem.ui.settings.terminal.UpdateView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

internal val LocalDrawerSlide = compositionLocalOf<HistorySettingsSlide?> { null }

@Composable
internal fun WindowContent(
    nav: WindowNavigation,
    vm: ChatViewModel,
    covered: Boolean,
    content: @Composable () -> Unit
) {
    WindowPower(vm)
    WindowBack(nav, covered)
    ChatSettingsRequests(vm, !covered, nav.history.floating) { nav.settings(it) }
    // Suspend without an exit when another pane is pushed over Settings.
    val entry = nav.history.top
    var owner by remember { mutableStateOf<Long?>(null) }
    if (entry.isSettings) SideEffect { owner = entry.id }
    val suspended = !entry.isSettings && nav.history.settingsVisits.any { it.id == owner }
    val slide = key(suspended) { historySettingsSlide(entry.isSettings) }.takeUnless { suspended }
    CompositionLocalProvider(
        LocalWindowNavigation provides nav,
        LocalUpdateView provides androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(UpdateView.CLOSED) },
        LocalDrawerSlide provides slide,
        content = content
    )
}

/** Above the retained panes and below the overview. The spare slot is also the drawer's
 * idle preparation slot. A suspended caller remains measured but is never placed. */
@Composable
internal fun WindowSettingsLayer(vm: ChatViewModel, covered: Boolean) {
    val nav = LocalWindowNavigation.current
    val sessions = nav.history.settingsVisits
    // Keep the foreground and closest suspended visit. Deeper sessions retain saveable
    // state and their in-memory editor drafts without running their whole composition.
    val saved = rememberSaveableStateHolder()
    val runtime = androidx.lifecycle.viewmodel.compose.viewModel<ai.antigem.ui.settings.connections.RuntimeEditors>()
    val terminalDrafts = runtime.terminals
    SideEffect {
        runtime.sessions.keys.retainAll(sessions.map { it.id }.toSet() + nav.history.nextVisitId)
        runtime.teamRules.keys.retainAll(sessions.map { it.id }.toSet() + nav.history.nextVisitId)
        terminalDrafts.keys.retainAll(sessions.map { it.id }.toSet() + nav.history.nextVisitId)
    }
    for (index in (sessions.size - 2).coerceAtLeast(0)..sessions.size) key(index) {
        val session = sessions.getOrNull(index)
        val foreground = session != null && session.id == nav.visitId
        val suspended = session != null && !foreground
        val spare = session == null && !nav.history.top.isSettings
        val slide = when {
            suspended -> remember {
                HistorySettingsSlide(mutableStateOf(1f), 1f, true)
            }
            foreground || spare -> LocalDrawerSlide.current
            else -> null
        }
        val active = foreground && !covered
        var install by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        var inspector by remember { mutableStateOf(false) }
        if (session == null) SideEffect {
            install = false
            inspector = false
        }
        val pane = nav.drawer.takeIf { spare && nav.history.activeMode == AppViewMode.CHAT && nav.prepareHome && !covered }
        val ownerId = session?.id
        // Keep the exiting content through its last frame. A rapid reopen gets a fresh local root.
        var slotId by remember { mutableLongStateOf(ownerId ?: nav.history.nextVisitId) }
        val contentId = ownerId ?: if (slide == null) nav.history.nextVisitId else slotId
        // A direct shortcut may arrive while the drawer has premeasured Home. Its root must be the shortcut.
        var direct by remember { mutableStateOf(false) }
        val directRoot = if (session != null) !session.fromDrawer else slide != null && direct
        SideEffect { direct = directRoot }
        if (ownerId != null && ownerId != slotId) SideEffect { slotId = ownerId }
        val openTerminal = {
            if (active && ownerId == nav.visitId) nav.open(AppViewMode.TERMINAL)
        }
        BackBranch(active || (spare && slide != null && !covered)) {
            Box(Modifier.fillMaxSize().settingsLayer(nav, session).hiddenWhileOffscreen(active).layout { measurable, constraints ->
                val page = measurable.measure(constraints)
                layout(page.width, page.height) {
                    if (!suspended || (session?.id == nav.history.caller?.id && nav.preview.offset(nav.visitId) != 0f)) {
                        page.place(0, 0)
                    }
                }
            }) {
                ChatSettingsOverlay(visible = session != null, slide = slide, pane = pane) {
                    CompositionLocalProvider(
                        LocalSettingsReady provides (active && LocalSettingsReady.current),
                        ai.antigem.ui.components.LocalCoveredForTalkBack provides !active,
                        LocalSettingsPresented provides active
                    ) {
                        EtaSurface(LocalBaseScheme.current) {
                            DisposableEffect(contentId) {
                                onDispose {
                                    if (nav.history.settingsVisits.none { it.id == contentId }) saved.removeState(contentId)
                                }
                            }
                            saved.SaveableStateProvider(contentId) {
                                key(directRoot) {
                                    ChatSettingsContent(
                                        floating = nav.history.floating,
                                        vm = vm,
                                        serverDrafts = remember(contentId) { runtime.sessions.getOrPut(contentId) { mutableStateMapOf() } },
                                        teamRules = remember(contentId) { runtime.teamRules.getOrPut(contentId) { mutableStateMapOf() } },
                                        terminalDrafts = remember(contentId) { terminalDrafts.getOrPut(contentId) { mutableStateMapOf() } },
                                        windowVisible = active,
                                        launch = session?.settings,
                                        agentStatuses = nav.agentStatuses,
                                        localInstalled = nav.installed,
                                        chatFontScale = nav.chatScale,
                                        onInstallLocalTools = { if (active) install = true },
                                        onOpenTerminal = openTerminal,
                                        onOpenTeams = if (nav.history.floating) null else ({
                                            if (active && ownerId == nav.visitId) nav.open(AppViewMode.TEAMS)
                                        }),
                                        onOpenNetworkInspector = { if (active) inspector = true },
                                        onDismiss = { if (ownerId != null && active) nav.back(ownerId) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (active && install) LocalToolsInstallDialog(
            fromSettings = true,
            authPreferences = vm.authPreferences,
            onOpenTerminal = openTerminal,
            onDismiss = { install = false }
        )
        if (active && inspector) NetworkInspectorDialog(onDismiss = { inspector = false })
    }
    if (!covered) TermuxUpdateHost(vm.authPreferences)
}


/** A view owns its own keepScreenOn flag, so one pane cannot clear another pane's request. */
@Composable
private fun WindowPower(vm: ChatViewModel) {
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val token = Any()
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> WorkPower.window(token, true)
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> WorkPower.window(token, false)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            WorkPower.window(token, false)
        }
    }
    val reasons by vm.screenAwakeReasons.collectAsState()
    ai.antigem.ui.components.KeepScreenOn(reasons.isNotEmpty())
}
