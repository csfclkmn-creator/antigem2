package ai.antigem.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.local.LocalPtySession
import ai.antigem.data.rea.ReaManager
import ai.antigem.ui.components.LocalTerminalContent
import ai.antigem.i18n.L

// The terminal emulator can own only one view at a time, including across Settings windows.
private var terminalOwner by mutableStateOf<Any?>(null)

/**
 * Settings → REA: the setup terminal ([ReaManager.terminal]) over the page, full screen, with what runs (or how it
 * ended) above it. It is the app's own terminal, so the user can type in it, e.g. to fix what made a step fail.
 * Closing it only hides it: the install goes on, and the page's "Show terminal" brings it back.
 */
@Composable
fun ReaTerminalDialog(session: LocalPtySession, state: ReaManager.State, onDismiss: () -> Unit) {
    var valid by remember(session) { mutableStateOf(true) }
    LaunchedEffect(session) {
        while (true) {
            if (!ai.antigem.data.rea.ReaSetupTerminal.matchesRuntime(session)) {
                valid = false
                onDismiss()
                break
            }
            kotlinx.coroutines.delay(500)
        }
    }
    if (!valid) return
    SetupPtyDialog(
        session = session,
        title = if (state.chroot) L.settings.setup.rootTerminal else L.settings.setup.phoneTerminal,
        status = when {
            state.stopping -> L.settings.setup.stopping
            state.busy -> state.progress ?: L.common.starting
            else -> state.message ?: L.settings.reaTerminal.nothingIsRunningYouCan
        },
        error = state.isError,
        onDismiss = onDismiss
    ) {
        if (state.busy) TextButton(enabled = !state.stopping, onClick = ReaManager::stop) {
            Text(L.common.stop, color = MaterialTheme.colorScheme.error)
        }
    }
}

/** One attachment for the lifetime of a visible setup terminal. Hiding it never stops the shell. */
@Composable
internal fun SetupPtyDialog(
    session: LocalPtySession, title: String, status: String? = null, error: Boolean = false,
    onDismiss: () -> Unit, showProgress: Boolean = false,
    actions: @Composable RowScope.() -> Unit
) {
    val owner = remember(session) { Any() }
    val current = terminalOwner
    DisposableEffect(owner, current == null || current === owner) {
        if (terminalOwner == null) terminalOwner = owner
        onDispose { if (terminalOwner === owner) terminalOwner = null }
    }
    if (current !== owner) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false
        )
    ) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(title,
                    Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 14.sp)
                actions()
                IconButton(onClick = onDismiss) {
                    if (showProgress) Icon(Icons.Default.Remove, L.settings.terminal.minimizeUpdate)
                    else Icon(Icons.Default.Close, L.common.close)
                }
            }
            if (status != null) {
                var compact by remember(session) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (!compact) {
                        Text(status, Modifier.weight(1f), fontSize = 13.sp, lineHeight = 18.sp,
                            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { compact = !compact }) { Text(if (compact) L.common.show else L.common.hide) }
                }
            }
            if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth())
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LocalTerminalContent(
                    onClose = onDismiss,
                    customSession = session,
                    showFloatingPill = false,
                    showSessionHeader = false,
                    focusScreenMode = null,
                    showKeyboardOnOpen = false
                )
            }
        }
    }
}
