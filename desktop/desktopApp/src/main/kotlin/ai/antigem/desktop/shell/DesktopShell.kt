// Unified responsive desktop shell. Header geometry and solid sidebar follow Mangi-11/Eta 0fbbd4b
// (AgentAppShell.kt, TopBarBackdrop.kt, ConversationPaneChrome.kt; GPL-3.0).
package ai.antigem.desktop.shell

import ai.antigem.desktop.profile.*
import ai.antigem.desktop.render.DesktopConversationExporter
import ai.antigem.desktop.session.DesktopCodexRegistration
import ai.antigem.desktop.transport.HubState
import ai.antigem.desktop.transport.Project
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.i18n.L.desktopAttach as T
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatType
import ai.antigem.ui.agents.AgentStatusDot
import ai.antigem.ui.chat.ChatHeaderFrame
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatHeaderBand
import ai.antigem.ui.components.ChatMenuDivider
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.LocalChatPage
import ai.antigem.ui.components.capturePage
import ai.antigem.ui.components.chatAnchor
import ai.antigem.ui.components.rememberChatAnchor
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.awt.Component
import java.awt.Cursor
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults

@Composable
internal fun DesktopShell(
    parent: Component?,
    controller: WorkspaceController,
    nav: DesktopNavigationController,
    preferences: Preferences,
    restored: Placement,
    warning: String?,
    appearance: DesktopAppearancePrefs = DesktopAppearancePrefs(),
    onAppearanceChange: (DesktopAppearancePrefs) -> Unit = {},
    selected: (ProfileRef, EndpointId) -> Unit,
    quit: () -> Unit,
) {
    val workspaceState by controller.state.collectAsState()
    val codexSnapshot by controller.codex.state.collectAsState()
    val pinnedIds by nav.pinnedStore.ids.collectAsState()
    val surface = MaterialTheme.colorScheme.surface
    val colors = MaterialTheme.colorScheme
    val pageBackdrop = LocalChatPage.current
    val selectionHost = LocalUiSelectionHost.current

    var showPromptsDialog by remember { mutableStateOf(false) }
    var headerRenameTarget by remember { mutableStateOf<Conversation?>(null) }
    var headerDeleteTarget by remember { mutableStateOf<Conversation?>(null) }

    // Bind profile-scoped history preferences (pins, grouping, archive) when a profile attaches or restores.
    val activeProfileRef = workspaceState.target?.reference
        ?: restored.profile?.let { ProfileRef(it, restored.peer) }
    LaunchedEffect(activeProfileRef) {
        nav.bindProfile(activeProfileRef)
    }

    // Automatically open the desktop Codex session once a local bridge attaches.
    LaunchedEffect(workspaceState.attached, workspaceState.peer, DesktopCodexRegistration.enabled) {
        if (workspaceState.attached && workspaceState.peer == null &&
            DesktopCodexRegistration.enabled && !controller.codex.state.value.open
        ) {
            val savedPath = nav.activeWorkspacePath
            val initialProject = savedPath?.takeIf { it.isNotBlank() }?.let {
                Project(name = it.substringAfterLast('/').ifBlank { it }, path = it)
            }
            controller.openCodex(initialProject)
        }
    }

    // Keep navigation's active workspace key and queued deep links synced with the live Codex session.
    LaunchedEffect(codexSnapshot.sessionReady, codexSnapshot.selectedWorkspace?.path) {
        nav.syncWorkspaceFromSession(codexSnapshot.selectedWorkspace)
        nav.flushPendingDeepLinks()
    }

    // Restore composer focus when closing compact drawer or returning to chat from Settings.
    LaunchedEffect(nav.focusChatRequest) {
        if (nav.focusChatRequest > 0 && !nav.isSettingsOpen) {
            controller.codex.state.value.input?.let { it.focusRequest++ }
        }
    }

    // Hoist movable panes above Compact / Split / Wide switches so resizing never duplicates models or loses state.
    val sidebarContent = remember(nav, controller, parent) {
        movableContentOf { isVisible: Boolean ->
            val ws by controller.state.collectAsState()
            val cs by controller.codex.state.collectAsState()
            DesktopHistorySidebar(
                nav = nav,
                workspaceState = ws,
                codexSnapshot = cs,
                codex = controller.codex,
                parent = parent,
                isOpen = isVisible,
                onConversationSelected = { id ->
                    if (nav.isSettingsOpen) nav.back(nav.visitId)
                    nav.closeCompactDrawer()
                    controller.codex.selectConversation(id)
                },
                onNewChat = {
                    if (nav.isSettingsOpen) nav.back(nav.visitId)
                    nav.closeCompactDrawer()
                    controller.codex.newChat()
                },
                onOpenSettings = {
                    nav.openSettings(DesktopNavigationController.SETTINGS_MAIN, fromDrawer = true)
                },
                onOpenConnections = {
                    nav.openConnections(fromDrawer = true)
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    val latestRestored = rememberUpdatedState(restored)
    val latestAppearance = rememberUpdatedState(appearance)
    val latestOnAppearanceChange = rememberUpdatedState(onAppearanceChange)
    val latestSelected = rememberUpdatedState(selected)

    val primaryContent = remember(nav, controller, preferences, parent) {
        movableContentOf {
            val ws by controller.state.collectAsState()
            val cs by controller.codex.state.collectAsState()
            val currentRestored = latestRestored.value
            val currentAppearance = latestAppearance.value
            val currentOnAppearanceChange = latestOnAppearanceChange.value
            val currentSelected = latestSelected.value
            if (nav.isSettingsOpen) {
                DesktopSettingsPane(
                    section = nav.activeSettingsSection ?: DesktopNavigationController.SETTINGS_MAIN,
                    visitId = nav.visitId,
                    parent = parent,
                    workspace = controller,
                    preferences = preferences,
                    restored = currentRestored,
                    appearance = currentAppearance,
                    onAppearanceChange = currentOnAppearanceChange,
                    onSelectProfile = { ref, endpoint ->
                        nav.bindProfile(ref)
                        currentSelected(ref, endpoint)
                    },
                    onNavigateSection = { next -> nav.openSettings(next, fromDrawer = nav.top.fromDrawer) },
                    onBack = { id -> nav.back(id) },
                    onDone = { id -> nav.closeSettings(id) },
                )
            } else if (ws.attached && ws.peer == null && cs.open) {
                CodexChatPane(
                    controller = controller.codex,
                    parent = parent,
                    onSelectWorkspace = { project -> nav.requestWorkspaceSwitch(project) },
                    showPromptsDialog = showPromptsDialog,
                    onDismissPromptsDialog = { showPromptsDialog = false },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Box(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                        ConnectionsWorkbench(
                            parent = parent,
                            controller = controller,
                            preferences = preferences,
                            restored = currentRestored,
                            selected = { ref, endpoint ->
                                nav.bindProfile(ref)
                                currentSelected(ref, endpoint)
                            },
                            showStatusPanel = true,
                            onOpenCodex = { controller.openCodex() },
                            onRequestDisconnect = {
                                nav.requestGuardedAction(T.disconnect) { discard ->
                                    if (discard) controller.codex.discardCurrentDraft()
                                    controller.disconnect()
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    val inspectorContent = remember(controller, nav) {
        movableContentOf {
            val ws by controller.state.collectAsState()
            val cs by controller.codex.state.collectAsState()
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
                    .testTag("desktop-inspector-panel"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        L.desktopNav.inspector,
                        style = ChatType.section,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { nav.toggleInspector() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, L.common.close, Modifier.size(16.dp))
                    }
                }
                if (ws.attached) {
                    WorkspaceStatusPanel(
                        state = ws,
                        check = controller::check,
                        openCodex = if (ws.peer == null && DesktopCodexRegistration.enabled && !cs.open) {
                            { controller.openCodex() }
                        } else null,
                    )
                } else {
                    Text(
                        L.desktopNav.attachToBrowse,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = { nav.openConnections(fromDrawer = false) }) {
                        Text(L.desktopNav.openConnections)
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(surface)
            .testTag("desktop-shell-root")
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Escape -> when {
                        nav.pendingGuard != null -> { nav.cancelGuard(); true }
                        nav.compactDrawerOpen -> { nav.closeCompactDrawer(); true }
                        nav.isSettingsOpen -> nav.back(nav.visitId)
                        else -> false
                    }
                    else -> false
                }
            }
    ) {
        val layoutMode = DesktopLayoutMode.forWidth(maxWidth.value.roundToInt())
        val panel = nav.panelState()

        Column(Modifier.fillMaxSize()) {
            // Unified top bar (Eta ChatHeaderBand + ChatHeaderFrame)
            ChatHeaderBand { bandBackdrop ->
                Box(Modifier.fillMaxWidth().padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding, vertical = 4.dp)) {
                    ChatHeaderFrame(
                        start = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (nav.hasCaller) {
                                    IconButton(
                                        onClick = { nav.back(nav.visitId) },
                                        modifier = Modifier.size(38.dp).testTag("header-back-button"),
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = L.desktopNav.back,
                                            tint = colors.onSurface,
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { nav.toggleSidebar(layoutMode) },
                                    modifier = Modifier.size(38.dp).testTag("header-sidebar-toggle"),
                                ) {
                                    Icon(
                                        Icons.Default.Menu,
                                        contentDescription = L.desktopNav.toggleSidebar,
                                        tint = colors.onSurface,
                                    )
                                }
                                AgentLogo(
                                    if (codexSnapshot.sessionReady) AgentKind.CODEX else AgentKind.AGY,
                                    Modifier.size(20.dp),
                                    background = surface,
                                )
                            }
                        },
                        center = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                val headerTitle = when {
                                    nav.isSettingsOpen -> L.desktopNav.settingsTitle
                                    codexSnapshot.currentConversation != null -> codexSnapshot.currentConversation!!.title
                                    else -> L.settings.shell.antigem
                                }
                                Text(
                                    headerTitle,
                                    style = ChatType.title,
                                    color = colors.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("header-title"),
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    AgentStatusDot(
                                        colors = workspaceState.statusColors(),
                                        size = 8.dp,
                                        pulsing = workspaceState.loading || workspaceState.hub == HubState.STARTING || codexSnapshot.isStreaming,
                                    )
                                    val sub = when {
                                        codexSnapshot.selectedWorkspace != null -> codexSnapshot.selectedWorkspace!!.name
                                        workspaceState.attached && workspaceState.peer != null -> T.peer
                                        workspaceState.attached -> T.local
                                        workspaceState.loading -> T.loading
                                        else -> T.connections
                                    }
                                    Text(
                                        text = sub,
                                        style = ChatType.project,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        end = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (!nav.isSettingsOpen && codexSnapshot.currentConversation != null && codexSnapshot.messages.isNotEmpty()) {
                                    IconButton(
                                        onClick = { showPromptsDialog = true },
                                        modifier = Modifier.size(36.dp).testTag("header-prompts-button"),
                                    ) {
                                        Icon(
                                            Icons.Default.FormatListNumbered,
                                            contentDescription = L.desktopNav.prompts,
                                            modifier = Modifier.size(19.dp),
                                            tint = colors.onSurface,
                                        )
                                    }
                                }
                                if (!nav.isSettingsOpen && codexSnapshot.sessionReady) {
                                    HeaderChatMoreButton(
                                        conversation = codexSnapshot.currentConversation,
                                        isPinned = codexSnapshot.currentConversation?.id?.let { it in pinnedIds } == true,
                                        canFork = codexSnapshot.messages.isNotEmpty() &&
                                            codexSnapshot.editor?.local == null &&
                                            !codexSnapshot.isStreaming &&
                                            codexSnapshot.queueView == null &&
                                            codexSnapshot.currentConversation?.readOnly == false,
                                        onNewChat = controller.codex::newChat,
                                        onTogglePin = { conv ->
                                            nav.pinnedStore.setPinned(conv.id, conv.id !in pinnedIds)
                                        },
                                        onRename = { headerRenameTarget = it },
                                        onFork = { controller.codex.fork(codexSnapshot) },
                                        onToggleArchive = { conv ->
                                            controller.codex.setArchived(conv.id, !conv.archived)
                                        },
                                        onExportMarkdown = { conv ->
                                            val md = DesktopConversationExporter.exportMarkdown(
                                                conv.title, conv.id, codexSnapshot.messages,
                                            )
                                            selectionHost.copyText(conv.title, md)
                                        },
                                        onCopyId = { conv ->
                                            selectionHost.copyText("Conversation ID", conv.id)
                                        },
                                        onRequestDelete = { headerDeleteTarget = it },
                                    )
                                }
                                if (layoutMode == DesktopLayoutMode.WIDE) {
                                    IconButton(
                                        onClick = { nav.toggleInspector() },
                                        modifier = Modifier.size(36.dp).testTag("header-inspector-toggle"),
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.ViewSidebar,
                                            contentDescription = L.desktopNav.toggleInspector,
                                            modifier = Modifier.size(19.dp),
                                            tint = if (panel.inspectorExpanded) colors.primary else colors.onSurface,
                                        )
                                    }
                                }
                                AppearanceMenuButton(appearance, onAppearanceChange, backdrop = bandBackdrop)
                                TextButton(onClick = {
                                    nav.requestGuardedAction(T.quit) { discard ->
                                        if (discard) controller.codex.discardCurrentDraft()
                                        quit()
                                    }
                                }) { Text(T.quit) }
                            }
                        },
                    )
                }
            }

            // Non-blocking notice banners (deep-link rejection, layout reset, restore warning)
            listOfNotNull(warning, nav.layoutResetNotice, nav.deepLinkNotice).forEach { message ->
                Surface(
                    color = AppColors.warningContainer,
                    modifier = Modifier.fillMaxWidth().testTag("shell-notice-banner"),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = nav::dismissNotices) { Text(L.common.close) }
                    }
                }
            }

            // Responsive body consuming ONE session across COMPACT / SPLIT / WIDE
            Box(Modifier.weight(1f).fillMaxWidth().capturePage(pageBackdrop)) {
                when (layoutMode) {
                    DesktopLayoutMode.COMPACT -> {
                        Box(Modifier.fillMaxSize().testTag("layout-compact")) {
                            primaryContent()
                            if (nav.compactDrawerOpen && !nav.isSettingsOpen) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.36f))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = nav::closeCompactDrawer,
                                        )
                                        .testTag("compact-drawer-scrim")
                                )
                                Surface(
                                    shape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                                    color = colors.surfaceVariant,
                                    shadowElevation = 8.dp,
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .widthIn(min = 260.dp, max = 340.dp)
                                        .fillMaxWidth(0.84f)
                                        .align(Alignment.CenterStart),
                                ) {
                                    sidebarContent(true)
                                }
                            }
                        }
                    }

                    DesktopLayoutMode.SPLIT -> {
                        Row(Modifier.fillMaxSize().testTag("layout-split")) {
                            if (panel.sidebarExpanded) {
                                Box(Modifier.fillMaxHeight().width(panel.sidebarWidthDp.dp)) {
                                    sidebarContent(true)
                                }
                                DesktopPanelSplitter(
                                    label = L.desktopNav.resizeSidebar,
                                    onDragDeltaDp = { delta ->
                                        nav.resizeSidebar(panel.sidebarWidthDp + delta)
                                    },
                                )
                            }
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                primaryContent()
                            }
                        }
                    }

                    DesktopLayoutMode.WIDE -> {
                        Row(Modifier.fillMaxSize().testTag("layout-wide")) {
                            if (panel.sidebarExpanded) {
                                Box(Modifier.fillMaxHeight().width(panel.sidebarWidthDp.dp)) {
                                    sidebarContent(true)
                                }
                                DesktopPanelSplitter(
                                    label = L.desktopNav.resizeSidebar,
                                    onDragDeltaDp = { delta ->
                                        nav.resizeSidebar(panel.sidebarWidthDp + delta)
                                    },
                                )
                            }
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                primaryContent()
                            }
                            if (panel.inspectorExpanded) {
                                DesktopPanelSplitter(
                                    label = L.desktopNav.resizeInspector,
                                    onDragDeltaDp = { delta ->
                                        nav.resizeInspector(panel.inspectorWidthDp - delta)
                                    },
                                )
                                Box(Modifier.fillMaxHeight().width(panel.inspectorWidthDp.dp)) {
                                    inspectorContent()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Header rename & delete dialogs
    headerRenameTarget?.let { target ->
        DesktopRenameChatDialog(
            conversation = target,
            onDismiss = { headerRenameTarget = null },
            onSave = { title ->
                controller.codex.renameConversation(target.id, title)
                headerRenameTarget = null
            },
        )
    }
    headerDeleteTarget?.let { target ->
        DesktopDeleteChatDialog(
            conversation = target,
            onDismiss = { headerDeleteTarget = null },
            onConfirm = {
                val id = target.id
                headerDeleteTarget = null
                nav.pinnedStore.setPinned(id, false)
                controller.codex.deleteConversation(id)
            },
        )
    }

    // Unsaved buffer guard dialog
    nav.pendingGuard?.let { pending ->
        AlertDialog(
            onDismissRequest = nav::cancelGuard,
            title = { Text(L.desktopNav.unsavedTitle, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    L.desktopNav.unsavedBody + " (${pending.label})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { nav.confirmGuard(discardDraft = false) },
                        modifier = Modifier.testTag("guard-keep-and-switch"),
                    ) { Text(L.desktopNav.saveAndSwitch) }
                    OutlinedButton(
                        onClick = { nav.confirmGuard(discardDraft = true) },
                        modifier = Modifier.testTag("guard-discard-and-switch"),
                    ) { Text(L.desktopNav.discardAndSwitch) }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = nav::cancelGuard,
                    modifier = Modifier.testTag("guard-stay"),
                ) { Text(L.desktopNav.stayHere) }
            },
        )
    }
}

@Composable
private fun HeaderChatMoreButton(
    conversation: Conversation?,
    isPinned: Boolean,
    canFork: Boolean,
    onNewChat: () -> Unit,
    onTogglePin: (Conversation) -> Unit,
    onRename: (Conversation) -> Unit,
    onFork: () -> Unit,
    onToggleArchive: (Conversation) -> Unit,
    onExportMarkdown: (Conversation) -> Unit,
    onCopyId: (Conversation) -> Unit,
    onRequestDelete: (Conversation) -> Unit,
) {
    val anchor = rememberChatAnchor("header-more")
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.chatAnchor(anchor)) {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier.size(36.dp).testTag("header-more-button"),
        ) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = L.common.options,
                modifier = Modifier.size(19.dp),
                tint = MaterialTheme.colorScheme.onSurface,
            )
        }
        ChatDropdownMenu(
            anchor = anchor,
            expanded = expanded,
            horizontalAlignment = Alignment.End,
            onDismissRequest = { expanded = false },
        ) {
            ChatMenuRow(L.desktopCodex.newChat, Icons.Outlined.AddComment) {
                expanded = false
                onNewChat()
            }
            if (conversation != null) {
                ChatMenuDivider()
                ChatMenuRow(
                    if (isPinned) L.drawer.chatHistoryDrawer.unpin else L.drawer.chatHistoryDrawer.pinToTop,
                    Icons.Outlined.PushPin,
                ) {
                    expanded = false
                    onTogglePin(conversation)
                }
                ChatMenuRow(L.common.rename, Icons.Outlined.Edit) {
                    expanded = false
                    onRename(conversation)
                }
                if (!conversation.readOnly) {
                    ChatMenuRow(
                        if (conversation.archived) L.drawer.chatHistoryDrawer.unarchive else L.drawer.chatHistoryDrawer.archive,
                        if (conversation.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    ) {
                        expanded = false
                        onToggleArchive(conversation)
                    }
                }
                if (canFork) {
                    ChatMenuRow(L.drawer.chatHistoryDrawer.forkConversation, Icons.AutoMirrored.Filled.CallSplit) {
                        expanded = false
                        onFork()
                    }
                }
                ChatMenuDivider()
                ChatMenuRow(L.desktopRender.exportMarkdown, Icons.Outlined.Description) {
                    expanded = false
                    onExportMarkdown(conversation)
                }
                ChatMenuRow(L.drawer.chatHistoryDrawer.copyConversationId, Icons.Outlined.ContentCopy) {
                    expanded = false
                    onCopyId(conversation)
                }
                ChatMenuDivider()
                ChatMenuRow(L.drawer.chatHistoryDrawer.deleteConversation2, Icons.Default.Delete, danger = true) {
                    expanded = false
                    onRequestDelete(conversation)
                }
            }
        }
    }
}

@Composable
private fun DesktopPanelSplitter(
    label: String,
    onDragDeltaDp: (Int) -> Unit,
) {
    val density = LocalDensity.current
    val rtlSign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val latestCallback by rememberUpdatedState(onDragDeltaDp)
    var accumulatedPx by remember { mutableFloatStateOf(0f) }

    Box(
        Modifier
            .fillMaxHeight()
            .width(6.dp)
            .pointerHoverIcon(PointerIcon(Cursor(Cursor.E_RESIZE_CURSOR)))
            .semantics { contentDescription = label }
            .pointerInput(density, rtlSign) {
                detectHorizontalDragGestures(
                    onDragEnd = { accumulatedPx = 0f },
                    onDragCancel = { accumulatedPx = 0f },
                ) { change, dragAmount ->
                    change.consume()
                    accumulatedPx += dragAmount * rtlSign
                    val deltaDp = (accumulatedPx / density.density).toInt()
                    if (deltaDp != 0) {
                        accumulatedPx -= deltaDp * density.density
                        latestCallback(deltaDp)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
    }
}
