package ai.antigem.desktop.shell

import ai.antigem.desktop.profile.*
import ai.antigem.desktop.session.DesktopCodexRegistration
import ai.antigem.desktop.transport.*
import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.i18n.L.desktopAttach as T
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatMono
import ai.antigem.ui.agents.AgentStatusDot
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.WaveDivider
import ai.antigem.ui.components.uiSurfacePanel
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import java.awt.Component
import javax.swing.JOptionPane
import javax.swing.JPasswordField
import kotlinx.coroutines.launch

internal fun Issue.message() = when (this) {
    Issue.OFFLINE -> T.offline
    Issue.UNAUTHORIZED -> T.unauthorized
    Issue.INCOMPATIBLE -> T.incompatible
    Issue.INVALID -> T.invalid
    Issue.CHANGED -> T.changed
    Issue.LOCKED -> T.locked
    Issue.CREDENTIAL -> T.credential
    Issue.VAULT -> T.vault
    Issue.MISSING -> T.missing
    Issue.BUSY -> T.busy
    Issue.STORAGE -> T.storage
    Issue.PROFILE_VERSION -> T.profileVersion
    Issue.DAMAGED -> T.damaged
    Issue.DENIED -> T.denied
    Issue.RESPONSE -> T.response
    Issue.ACCOUNT -> T.accountChanged
}

// Native password editor keeps the credential out of Compose state, restoration and undo history.
private fun prompt(parent: Component?, action: String): ByteArray? {
    val field = JPasswordField(20)
    return try {
        if (JOptionPane.showConfirmDialog(parent, arrayOf(T.token, field), action,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return null
        val chars = field.password
        try {
            if (chars.size != 12 || chars.any { it.code > 127 }) byteArrayOf()
            else ByteArray(chars.size) { chars[it].code.toByte() }
        } finally { chars.fill('\u0000') }
    } finally { field.text = "" }
}

@Composable
private fun Heading(value: String) = Text(
    value,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.onSurface,
)

@Composable
private fun Note(value: String) = Text(
    value,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    style = MaterialTheme.typography.bodySmall,
)

@Composable
private fun Alert(value: String) = Text(
    value,
    color = MaterialTheme.colorScheme.error,
    style = MaterialTheme.typography.bodyMedium,
)

@Composable
private fun Identifier(label: String, value: String) {
    Note(label)
    LocalUiSelectionHost.current.Selectable {
        Text(
            value,
            fontFamily = ChatMono,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
        )
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxWidth().uiSurfacePanel(shape, backdrop = null)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Field(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), change: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
    )
}

internal fun WorkspaceState.statusColors(): List<Color> = when {
    !attached -> listOf(AppColors.textSecondary.copy(alpha = 0.45f))
    hub == HubState.READY -> listOf(AppColors.success)
    hub == HubState.STARTING || loading -> listOf(AppColors.warning)
    hub == HubState.ERROR -> listOf(AppColors.danger)
    else -> listOf(AppColors.info)
}

/**
 * Reusable connection & profile workbench used both when unattached and inside Settings -> Connections.
 * Preserves all Phase 09 local bridge and linked peer attach, saved profile, and credential flows.
 */
@Composable
internal fun ConnectionsWorkbench(
    parent: Component?,
    controller: WorkspaceController,
    preferences: Preferences,
    restored: Placement,
    selected: (ProfileRef, EndpointId) -> Unit,
    showStatusPanel: Boolean = true,
    onOpenCodex: (() -> Unit)? = null,
    onRequestDisconnect: (() -> Unit)? = null,
) {
    val state by controller.state.collectAsState()
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<List<ProfileRef>?>(null) }
    var selection by remember { mutableStateOf<ProfilePreferences?>(null) }
    var peer by remember { mutableStateOf(false) }
    var peerProfile by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var root by remember { mutableStateOf("1") }
    var bridge by remember { mutableStateOf("1234") }
    var hub by remember { mutableStateOf("1235") }
    var ws by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Issue?>(null) }
    var choosing by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    fun reset(link: Boolean) {
        choosing?.cancel()
        choosing = null
        controller.disconnect()
        problem = null
        selection = null
        peer = link
        peerProfile = ""
        pin = ""
        saved = null
    }

    fun choose(ref: ProfileRef, endpoint: EndpointId? = null) {
        reset(false)
        choosing = scope.launch {
            when (val loaded = preferences.profile(ref).read()) {
                is Access.Problem -> problem = loaded.issue()
                is Access.Ready -> {
                    val value = loaded.value.preferences
                    if (endpoint != null && endpoint != value.endpoint) problem = Issue.CHANGED
                    else {
                        selection = value
                        peer = ref.peer != null
                        if (peer) {
                            peerProfile = ref.id.value
                            pin = value.owner.installation.value
                        }
                        selected(ref, value.endpoint)
                    }
                }
            }
            choosing = null
        }
    }

    LaunchedEffect(restored.profile, restored.peer, restored.endpoint) {
        if (selection == null && !state.attached) {
            restored.profile?.let { choose(ProfileRef(it, restored.peer), restored.endpoint) }
        }
    }
    LaunchedEffect(state.target, state.attached) {
        val target = state.target ?: return@LaunchedEffect
        if (target is AttachTarget.Local && target.create) return@LaunchedEffect
        if (target is AttachTarget.Peer && !state.attached) return@LaunchedEffect
        val record = preferences.profile(target.reference).read()
        if (record is Access.Ready && controller.state.value.target == target) {
            val value = record.value.preferences
            selection = value
            selected(value.owner.reference(), value.endpoint)
        }
    }

    val busy = state.loading || choosing != null
    fun cancel() {
        choosing?.cancel()
        choosing = null
        controller.disconnect()
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Heading(T.connections)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { reset(false) },
                    modifier = Modifier.weight(1f).focusRequester(first),
                ) { Text(T.newLocal, maxLines = 1) }
                OutlinedButton(
                    onClick = { reset(true) },
                    modifier = Modifier.weight(1f),
                ) { Text(T.selectPeer, maxLines = 1) }
            }
            TextButton(onClick = {
                reset(false)
                choosing = scope.launch {
                    when (val list = preferences.savedConnections()) {
                        is Access.Problem -> problem = list.issue()
                        is Access.Ready -> saved = list.value
                    }
                    choosing = null
                }
            }) { Text(T.saved) }
            saved?.let { ids ->
                if (ids.isEmpty()) Note(T.noProfile)
                ids.forEach { id ->
                    OutlinedButton(onClick = { choose(id) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth()) {
                            Note(if (id.peer == null) T.local else T.peer)
                            Text(id.id.value, fontFamily = ChatMono, style = MaterialTheme.typography.bodySmall)
                            id.peer?.let { Text(it, fontFamily = ChatMono, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            WaveDivider(T.version)
            Note(T.detail)
            Note(T.version + "  " + controller.version)
        }

        Panel {
            Heading(if (peer) T.peer else T.local)
            val active = selection
            if (active != null) Identifier(T.profile, active.owner.profile.value)
            val route = state.target
            if (state.attached && route is AttachTarget.Local) {
                Note("127.0.0.1  ·  " + T.bridge + " " + route.bridge + "  ·  " + T.hub + " " + route.hub)
            }
            if (busy) {
                Note(T.loading)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(onClick = { cancel() }) { Text(L.common.cancel) }
            } else if (state.attached) {
                state.peer?.let {
                    Identifier(T.owner, it.owner.local)
                    Identifier(T.peerId, it.peer)
                    Note(it.transport)
                }
                Button(onClick = { onRequestDisconnect?.invoke() ?: controller.disconnect() }) {
                    Text(T.disconnect)
                }
            } else {
                if (peer) {
                    Note(T.peerInfo)
                    if (active == null) {
                        Field(T.profile, peerProfile) { peerProfile = it.trim().take(37) }
                        Field(T.peerId, pin) { pin = it.trim().take(65) }
                    } else Identifier(T.peerId, pin)
                    Field(T.root, root) { root = it.filter(Char::isDigit).take(2) }
                } else {
                    Note(T.localInfo)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Field(T.port, bridge, Modifier.weight(1f)) { bridge = it.filter(Char::isDigit).take(5) }
                        Field(T.hubPort, hub, Modifier.weight(1f)) { hub = it.filter(Char::isDigit).take(5) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(ws, { ws = it })
                        Text(T.switchMode, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                (problem ?: state.issue)?.let { Alert(it.message()) }
                fun connect(replace: Boolean) {
                    problem = null
                    if (peer) {
                        val id = runCatching { ProfileId(peerProfile) }.getOrNull()
                        if (id == null) problem = Issue.INVALID
                        else controller.attach(AttachTarget.Peer(id, pin, root.toIntOrNull() ?: 0, active?.endpoint))
                    } else {
                        val secret = if (active == null || replace)
                            prompt(parent, if (replace) T.replace else T.save) ?: return else null
                        controller.attach(
                            AttachTarget.Local(
                                active?.owner?.profile ?: ProfileId.new(),
                                bridge.toIntOrNull() ?: 0,
                                hub.toIntOrNull() ?: 0,
                                active == null,
                                if (ws) HubMode.WEBSOCKET else HubMode.HTTP2,
                                active?.endpoint,
                            ),
                            secret,
                        )
                    }
                }
                Button(onClick = { connect(false) }) {
                    Text(
                        when {
                            !peer && active == null -> T.save
                            state.issue != null -> T.retry
                            else -> T.attach
                        }
                    )
                }
                if (!peer && active != null && state.issue in setOf(Issue.CREDENTIAL, Issue.UNAUTHORIZED)) {
                    OutlinedButton(onClick = { connect(true) }) { Text(T.replace) }
                }
            }
        }

        if (showStatusPanel && state.attached) {
            WorkspaceStatusPanel(
                state = state,
                check = controller::check,
                openCodex = if (state.peer == null && DesktopCodexRegistration.enabled) {
                    onOpenCodex ?: { controller.openCodex() }
                } else null,
            )
        }
    }
}

private fun Availability?.dotColor(): Color = when (this) {
    Availability.RUNNING -> AppColors.success
    Availability.STARTING -> AppColors.warning
    Availability.INSTALLED -> AppColors.info
    Availability.STOPPED, Availability.UNAVAILABLE -> AppColors.danger
    Availability.MISSING, null -> AppColors.textSecondary.copy(alpha = 0.5f)
}

@Composable
internal fun WorkspaceStatusPanel(
    state: WorkspaceState,
    check: (AgentKind?) -> Unit,
    openCodex: (() -> Unit)? = null,
) {
    val linked = state.peer != null
    val idle = !state.listing && state.checking == null
    val cardBg = AppColors.card
    Panel {
        Heading(T.workspace)
        Detail(T.bridge, T.reachable)
        Detail(T.hub, when (state.hub) {
            HubState.READY -> T.ready
            HubState.STOPPED -> T.stopped
            HubState.STARTING -> T.starting
            HubState.TOKEN_REQUIRED -> T.hubToken
            HubState.ERROR -> T.failed
            null -> state.agents[AgentKind.AGY]?.label() ?: T.unknown
        })
        Detail(T.account, when (state.auth) {
            Authentication.UNKNOWN -> T.unknown
            Authentication.CHECKING -> T.checking
            Authentication.SIGNED_IN -> T.signedIn
            Authentication.SIGNED_OUT -> T.signedOut
            Authentication.REJECTED -> T.rejected
            Authentication.FAILED -> T.failed
            Authentication.PRIVATE -> T.privateState
        })
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Heading(T.agents)
        Note(if (linked) T.peerChecks else T.localChecks)
        if (!linked) Detail("Antigravity", when (state.hub) {
            HubState.READY, HubState.TOKEN_REQUIRED -> T.running
            HubState.STOPPED -> T.stopped
            HubState.STARTING -> T.starting
            else -> T.unknown
        })
        for ((kind, name) in listOf(
            AgentKind.AGY to "Antigravity",
            AgentKind.CODEX to "Codex",
            AgentKind.CLAUDE to "Claude Code",
            AgentKind.OPENCODE to "OpenCode",
            AgentKind.DSH to "DeepSeek Harness",
        )) {
            if (!linked && kind == AgentKind.AGY) continue
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AgentLogo(kind, Modifier.size(20.dp), background = cardBg)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(name, color = MaterialTheme.colorScheme.onSurface)
                        AgentStatusDot(
                            colors = listOf(state.agents[kind].dotColor()),
                            size = 8.dp,
                            pulsing = state.checking == kind || state.agents[kind] == Availability.STARTING,
                        )
                    }
                    Note(if (state.checking == kind) T.checking else state.agents[kind]?.label() ?: T.unknown)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (kind == AgentKind.CODEX && openCodex != null) {
                        Button(onClick = openCodex) { Text(L.desktopCodex.open) }
                    }
                    OutlinedButton(onClick = { check(kind) }, enabled = idle) { Text(T.check) }
                }
            }
        }
        state.readIssue?.let { Alert(it.message()) }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Heading(T.projects)
        OutlinedButton(onClick = { check(null) }, enabled = idle) { Text(if (state.listing) T.checking else T.list) }
        state.projects?.let { names ->
            Note(if (names.isEmpty()) T.empty else T.limit)
            names.forEach { Text(it, color = MaterialTheme.colorScheme.onSurface) }
        }
    }
}

@Composable
private fun Detail(title: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
        Text(value, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
    }
}

private fun Availability.label() = when (this) {
    Availability.MISSING -> T.missingAgent
    Availability.INSTALLED -> T.installed
    Availability.STARTING -> T.starting
    Availability.RUNNING -> T.running
    Availability.UNAVAILABLE -> T.unavailable
    Availability.STOPPED -> T.stopped
}
