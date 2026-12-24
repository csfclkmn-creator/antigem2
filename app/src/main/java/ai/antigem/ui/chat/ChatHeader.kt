// Adapted from Mangi-11/Eta 0fbbd4b, AgentAppShell.kt and AgentModelPicker.kt,
// 2026-12-15, GPL-3.0. AntiGem keeps project, status, shortcuts and nested chats.
package ai.antigem.ui.chat

import ai.antigem.data.homescreen.HomeShortcuts
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.run.RunManager
import ai.antigem.data.run.RunStatus
import ai.antigem.domain.model.Conversation
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatType
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.ui.agents.AgentStatusDot
import ai.antigem.ui.agents.AgentStatusEntry
import ai.antigem.ui.agents.AgentStatusMenu
import ai.antigem.ui.components.*
import ai.antigem.ui.drawer.ChatHeaderActionsMenu
import ai.antigem.ui.drawer.ClaudeDrawerActions
import ai.antigem.ui.onboarding.MenuTipAnchor
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPress
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

@Composable
internal fun ChatHeader(
    title: String,
    project: String,
    canChooseProject: Boolean,
    pinTarget: Conversation?,
    menuTarget: Conversation?,
    agents: List<AgentStatusEntry>,
    showStatus: Boolean,
    awakeReasons: List<String>?,
    shortcuts: List<String>,
    floating: Boolean,
    telemetry: Boolean,
    drawerOpen: Boolean,
    showMenuTip: Boolean,
    onBack: (() -> Unit)?,
    onHistory: () -> Unit,
    onProject: () -> Unit,
    onLogs: () -> Unit,
    onNewChat: () -> Unit,
    onShortcut: (String) -> Unit,
    drawerActions: ClaudeDrawerActions,
    onFork: (String) -> Unit,
    onDelete: (String) -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?
) {
    val context = LocalContext.current
    val ink = MaterialTheme.colorScheme.onSurface
    val runs by RunManager.runs.collectAsState()
    val running = runs.any { it.status == RunStatus.RUNNING }
    val more = rememberChatAnchor()
    var menuOpen by remember(more) { mutableStateOf(false) }
    var statusOpen by remember(more) { mutableStateOf(false) }
    var awakeOpen by remember(more) { mutableStateOf(false) }
    val statusLabel = L.components.a11y.agentStatusValue(agents.joinToString { "${it.agent.label()}: ${it.label}" })
    fun label(id: String): String = when (id) {
        "ide" -> L.chat.screen.openIde
        "terminal" -> L.chat.screen.openTerminal
        "browser" -> L.chat.screen.openBrowser
        "notes" -> L.chat.screen.openNotes
        "files" -> L.chat.screen.openFiles
        "run" -> if (running) L.chat.screen.runACommandIsRunning else L.chat.screen.openRunPanel
        "minimize" -> L.chat.screen.minimizeToBubble
        "fullscreen" -> L.chat.screen.openFullScreen
        "telemetry" -> L.chat.screen.chatTelemetryTokens
        "more" -> L.chat.screen.chatMenu
        else -> L.chat.screen.newChat
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth().windowInsetsPadding(chatDrawingInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .heightIn(min = 60.dp).pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = GlassTopAppBarDefaults.HorizontalPadding)
    ) {
        val minimumCenter = with(LocalDensity.current) { 112.sp.toDp().coerceAtLeast(112.dp) }
        val (visible, hidden, compact) = headerLayout(shortcuts, floating, telemetry, maxWidth, minimumCenter, LocalTalkBackOn.current)
        val compactActions = compact && (canChooseProject || showStatus || awakeReasons != null)

        ChatHeaderFrame(
            start = {
                Box {
                    if (onBack != null) {
                        ChatSymbolButton(MiuixIcons.Symbol.ChevronBackward, L.common.back, onBack, backdrop)
                    } else {
                        MenuTipAnchor(enabled = showMenuTip, menuOpen = drawerOpen) {
                            ChatDrawerButton(L.chat.screen.openDrawer, onHistory, backdrop, ink)
                        }
                    }
                }
            },
            end = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    visible.forEach { id ->
                        key(id) {
                            when (id) {
                                "newchat" -> NewChatButton(onNewChat, backdrop)
                                "more" -> ChatSymbolButton(
                                    MiuixIcons.Symbol.More, label(id), { menuOpen = true }, backdrop, anchor = more
                                )
                                else -> ChatHeaderButton(onClick = { onShortcut(id) }, backdrop = backdrop) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (id == "run" && running) {
                                            CircularProgressIndicator(
                                                Modifier.size(30.dp).clearAndSetSemantics { },
                                                color = ClaudeTerracotta, strokeWidth = 2.dp
                                            )
                                        }
                                        val highlight = id == "telemetry" || (id == "run" && running)
                                        Icon(shortcutIcon(id), label(id), Modifier.size(ChatActionIcon), tint = if (highlight) ClaudeTerracotta else ink)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            center = {
                Column(
                    Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ChatTitle(title, pinTarget)
                    ProjectLine(
                        project, agents, statusLabel, showStatus, canChooseProject, onProject,
                        onStatus = { statusOpen = true },
                        onAwake = if (awakeReasons != null && !compact) ({ awakeOpen = true }) else null
                    )
                    AgentStatusMenu(
                        entries = agents, expanded = statusOpen, onDismiss = { statusOpen = false },
                        onOpenServerLogs = onLogs, onRestartServer = { LocalServerManager.restartServer(context) }
                    )
                }
            }
        )
        ChatHeaderActionsMenu(
            anchor = more, conv = menuTarget, expanded = menuOpen, onDismiss = { menuOpen = false },
            singleAction = menuTarget == null && hidden.size == 1 && !compactActions,
            globalActions = {
                hidden.forEach { id ->
                    ChatMenuRow(label(id), shortcutIcon(id)) {
                        menuOpen = false
                        if (id == "newchat") onNewChat() else onShortcut(id)
                    }
                }
                if (compactActions) {
                    if (canChooseProject) ChatMenuRow(L.chat.screen.chooseProject, Icons.Outlined.FolderOpen) {
                        menuOpen = false
                        onProject()
                    }
                    if (showStatus) ChatMenuRow(statusLabel) {
                        menuOpen = false
                        statusOpen = true
                    }
                    if (awakeReasons != null) ChatMenuRow(L.chat.screen.screenStaysOn, Icons.Rounded.LightMode) {
                        menuOpen = false
                        awakeOpen = true
                    }
                }
                if (hidden.isEmpty() && !compactActions) {
                    if (menuTarget == null) ChatMenuRow(L.settings.personal.chatHeader, Icons.Outlined.Tune) {
                        menuOpen = false
                        onShortcut("headerSettings")
                    }
                } else if (menuTarget != null) ChatMenuDivider()
            },
            claudeActions = drawerActions, onForkConversation = onFork, onDeleteConversation = onDelete
        )
    }
    LaunchedEffect(awakeReasons == null) { if (awakeReasons == null) awakeOpen = false }
    if (awakeOpen && awakeReasons != null) {
        AlertDialog(
            onDismissRequest = { awakeOpen = false },
            icon = { Icon(Icons.Rounded.LightMode, null, tint = AppColors.warning) },
            title = { Text(L.chat.screen.screenStaysOn) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(L.chat.screen.theScreenWontTurnOffBy)
                    awakeReasons.forEach { Text("• $it") }
                    Text(L.chat.screen.itTurnsOffNormallyAgainOnce)
                }
            },
            confirmButton = { TextButton(onClick = { awakeOpen = false }) { Text(L.common.close) } }
        )
    }
}

private fun shortcutIcon(id: String): ImageVector = when (id) {
    "newchat" -> NewChatIcon
    "ide" -> Icons.Outlined.Code
    "browser" -> Icons.Outlined.Language
    "notes" -> Icons.Outlined.EditNote
    "files" -> Icons.Outlined.FolderOpen
    "run" -> Icons.Outlined.PlayCircle
    "minimize" -> Icons.Default.Remove
    "fullscreen" -> Icons.AutoMirrored.Outlined.OpenInNew
    "telemetry" -> Icons.Outlined.Analytics
    else -> Icons.Outlined.Terminal
}

@Composable
private fun ChatTitle(title: String, pinTarget: Conversation?) {
    val context = LocalContext.current
    val anchor = rememberChatAnchor()
    var open by remember(anchor) { mutableStateOf(false) }
    val pin = if (pinTarget != null) Modifier.chatAnchor(anchor).focusable()
        .pointerInput(anchor) { detectTapGestures(onLongPress = { open = true }) }
        .semantics { onLongClick(label = L.common.addToHomeScreen) { open = true; true } }
    else Modifier
    Crossfade(
        targetState = title, animationSpec = tween(250), label = "chat_title",
        modifier = Modifier.semantics(mergeDescendants = true) { heading() }.then(pin)
    ) { text ->
        Text(
            text, Modifier.fillMaxWidth(), style = ChatType.title, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
    if (pinTarget != null) {
        ChatDropdownMenu(
            anchor = anchor, expanded = open, onDismissRequest = { open = false },
            visual = { Text(title, style = ChatType.title, maxLines = 1) }
        ) {
            ChatMenuRow(L.common.addToHomeScreen, Icons.Outlined.AppShortcut) {
                open = false
                HomeShortcuts.pinChat(context, pinTarget.id, pinTarget.agent, title)
            }
        }
    }
}

@Composable
private fun Modifier.projectAction(label: String, action: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    return glassPress(source).clickable(
        interactionSource = source, indication = null, role = Role.Button, onClickLabel = label, onClick = action
    )
}

@Composable
private fun ProjectLine(
    project: String,
    agents: List<AgentStatusEntry>,
    statusLabel: String,
    showStatus: Boolean,
    canChooseProject: Boolean,
    onProject: () -> Unit,
    onStatus: () -> Unit,
    onAwake: (() -> Unit)?
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    val ink = MaterialTheme.colorScheme.onSurface
    // Before sending, give the dot and label separate, adjacent targets. Once
    // both open status, expose a single action with the full agent description.
    val separate = showStatus && canChooseProject
    val talkBack = LocalTalkBackOn.current
    val status = Modifier.semantics { contentDescription = statusLabel }
    // Balance the extra touch space at the outside edges. The glyph still
    // occupies an 11 dp slot four dp away from the project.
    val inset = if (!separate) 0.dp else if (talkBack) 37.dp else 12.dp
    val rowAction = if (showStatus && !canChooseProject) {
        Modifier.projectAction(L.components.a11y.agentsStatus, onStatus)
            .semantics { contentDescription = "$project, $statusLabel" }
    } else Modifier
    Row(
        modifier = Modifier.padding(top = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            Modifier.weight(1f, fill = false).then(rowAction).a11yMinTouchTarget(talkBack && showStatus),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showStatus) {
                val dotAction = if (separate) status.projectAction(L.components.a11y.agentsStatus, onStatus) else Modifier
                Box(
                    dotAction.a11yMinTouchTarget(talkBack && separate)
                        .wrapContentSize().padding(start = inset).size(11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AgentStatusDot(
                        colors = agents.map { it.color },
                        size = if (agents.size > 2) 10.dp else 8.dp,
                        pulsing = agents.any { it.pending }
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            val choose = if (canChooseProject) Modifier.projectAction(L.chat.screen.chooseProject, onProject) else Modifier
            Row(
                Modifier.weight(1f, fill = false).then(choose)
                    .a11yMinTouchTarget(talkBack && canChooseProject).padding(end = inset),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    project, Modifier.weight(1f, fill = false).widthIn(max = 168.dp),
                    style = ChatType.project, color = ink.copy(alpha = if (dark) .56f else .52f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (canChooseProject) Icon(
                    rememberSymbolPainter(MiuixIcons.Symbol.ExpandList), null, Modifier.size(13.dp),
                    tint = ink.copy(alpha = if (dark) .46f else .42f)
                )
            }
        }
        if (onAwake != null) {
            Icon(
                Icons.Rounded.LightMode, L.chat.screen.screenStaysOn,
                Modifier.projectAction(L.chat.screen.screenStaysOn, onAwake).padding(horizontal = 5.dp).size(13.dp),
                tint = AppColors.warning
            )
        }
    }
}
