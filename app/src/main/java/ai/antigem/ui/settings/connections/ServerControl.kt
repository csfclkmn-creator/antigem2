package ai.antigem.ui.settings.connections

import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import ai.antigem.ui.settings.components.*
import ai.antigem.data.clipboard.SafeClipboard
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalServerStatus
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager
import ai.antigem.i18n.L

/**
 * The user's own forwards: a port on the server (a dev server from `npm run dev`, a database admin page ...) made
 * reachable on this phone's 127.0.0.1 over the SSH connection. Saved and applied right away, no Save button needed.
 */
@Composable
internal fun PortForwardsCard(
    subtle: Color, reservedPorts: Set<Int>,
    list: List<AuthPreferences.PortForward>, onChange: (List<AuthPreferences.PortForward>) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { AuthPreferences(context) }
    var serverPort by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var localPort by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var name by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val tunnels by RemoteServerManager.tunnels.collectAsState()
    val ssh by RemoteServerManager.sshState.collectAsState()
    val live = AuthPreferences.currentRemoteMode
    var removing by remember { mutableStateOf<AuthPreferences.PortForward?>(null) }

    fun persist(next: List<AuthPreferences.PortForward>) {
        val current = prefs.getPortForwardsSync()
        if (current != list) {
            onChange(current)
            error = L.settings.connections.conflict
            return
        }
        onChange(next)
        prefs.savePortForwardsSync(next)
        RemoteServerManager.resyncTunnels()
    }

    if (LocalSettingsPresented.current) removing?.let { port ->
        SettingsRemoval(L.common.remove, L.settings.shell.forwardAddress(port.serverPort, port.localPort, port.name),
            cancel = { removing = null }, remove = { persist(list - port); removing = null })
    }
    Card(Modifier.searchableSetting(SettingsSection.SERVER_FORWARDS, L.settings.serversSettings.portForwardsServerThisPhone, keywords = "tunnel dev localhost ssh").fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Dns, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.settings.serversSettings.portForwardsServerThisPhone, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        L.settings.shell.forwardHint,
                        fontSize = 13.sp, color = subtle
                    )
                }
            }

            Text(L.settings.connections.portRange)
            if (list.isEmpty()) Text(L.settings.connections.empty)
            if (!live) Text(L.settings.serversSettings.startsOnceServerModeIsSaved)
            else if (!ssh.connected) Text(L.settings.serversSettings.waitingForSsh)
            if (list.isNotEmpty()) Spacer(Modifier.height(10.dp))
            list.forEachIndexed { index, f ->
                val active = live && ssh.connected && tunnels.any { it.startsWith("phone 127.0.0.1:${f.localPort} ") }
                val failed = live && tunnels.any { it.contains("phone port ${f.localPort} not forwarded") }
                val dot = when {
                    !f.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    active -> MaterialTheme.colorScheme.primary
                    failed -> MaterialTheme.colorScheme.error
                    else -> ai.antigem.theme.AppColors.warning
                }
                val state = when {
                    !f.enabled -> L.common.off
                    active -> L.common.active
                    failed -> L.settings.serversSettings.couldNotOpenThePhonePort
                    !live -> L.settings.serversSettings.startsOnceServerModeIsSaved
                    !ssh.connected -> L.settings.serversSettings.waitingForSsh
                    else -> L.homescreen.scriptControls.opening
                }
                if (index > 0) SettingsRule(0.dp)
                Row(Modifier.fillMaxWidth().toggleRowSemantics(f.enabled, { on -> persist(list.toMutableList().also { it[index] = f.copy(enabled = on) }) }).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(Modifier.size(8.dp), shape = CircleShape, color = dot) {}
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name.ifBlank { L.settings.serversSettings.portServerport(f.serverPort) }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
                        Text(L.settings.shell.forwardAddress(f.serverPort, f.localPort, state), fontSize = 14.sp, fontFamily = FontFamily.Monospace, color = subtle)
                    }
                    androidx.compose.material3.IconButton(onClick = {
                        if (SafeClipboard.copy(context, L.settings.serversSettings.copyAddress, "http://127.0.0.1:${f.localPort}")) Toast.makeText(context, L.settings.connections.copied, Toast.LENGTH_SHORT).show()
                    }) { Icon(Icons.Outlined.ContentCopy, L.settings.serversSettings.copyAddress, modifier = Modifier.size(17.dp)) }
                    Switch(
                        checked = f.enabled,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier.mergedIntoRow()
                    )
                    androidx.compose.material3.IconButton(onClick = { removing = f }) {
                        Icon(Icons.Outlined.DeleteOutline, L.common.remove, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(serverPort, { serverPort = it.filter(Char::isDigit).take(5); error = null }, label = { Text(L.settings.serversSettings.serverPort) },
                    placeholder = { Text("5173") }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_FORWARDS, L.settings.serversSettings.serverPort).weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(localPort, { localPort = it.filter(Char::isDigit).take(5); error = null }, label = { Text(L.settings.serversSettings.phonePort) },
                    placeholder = { Text(serverPort.ifBlank { L.settings.shell.same }) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_FORWARDS, L.settings.serversSettings.phonePort).weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40); error = null }, label = { Text(L.settings.serversSettings.nameOptional) },
                    placeholder = { Text(L.settings.serversSettings.viteDevServer) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_FORWARDS, L.settings.serversSettings.nameOptional).weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp))
                Button(
                    onClick = {
                        val sp = serverPort.toIntOrNull()
                        val lp = localPort.toIntOrNull() ?: sp
                        error = when {
                            sp == null || sp !in 1..65535 -> L.settings.serversSettings.enterTheServerPort165535
                            lp == null || lp !in 1024..65535 -> L.settings.serversSettings.thePhonePortMustBe1024
                            lp in reservedPorts -> L.settings.serversSettings.phonePortLpIsAlreadyUsed(lp)
                            list.any { it.localPort == lp } -> L.settings.serversSettings.phonePortLpIsAlreadyIn(lp)
                            else -> null
                        }
                        if (error == null && sp != null && lp != null) {
                            persist(list + AuthPreferences.PortForward(sp, lp, name.trim(), true))
                            serverPort = ""; localPort = ""; name = ""
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)
                ) { Text(L.common.add, Modifier.searchableSetting(SettingsSection.SERVER_FORWARDS, L.common.add), fontWeight = FontWeight.Bold) }
            }
            error?.let { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp)) }
            Spacer(Modifier.height(6.dp))
            Text(
                L.settings.serversSettings.theProgramOnTheServerHas,
                fontSize = 13.sp, color = subtle
            )
        }
    }
}

@Composable
internal fun StatusLine(online: Boolean?, label: String, address: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(Modifier.size(8.dp), shape = CircleShape, color = when (online) { true -> MaterialTheme.colorScheme.primary; false -> MaterialTheme.colorScheme.error; null -> MaterialTheme.colorScheme.outline }) {}
        Spacer(Modifier.width(6.dp))
        Text(L.settings.shell.address(label, address) + " · " + when (online) { true -> L.settings.dialog.online; false -> L.settings.dialog.offline; null -> L.settings.connections.notChecked }, fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
    }
}

/** Live controls of the SSH-managed server: connection, progress, start/stop and the MCP tunnels. */
@Composable
internal fun RemoteServerCard(subtle: Color, onShowLog: () -> Unit) {
    val context = LocalContext.current
    val status by LocalServerManager.status.collectAsState()
    val ssh by RemoteServerManager.sshState.collectAsState()
    val detail by RemoteServerManager.detail.collectAsState()
    val tunnels by RemoteServerManager.tunnels.collectAsState()

    val (label, color) = when (val s = status) {
        is LocalServerStatus.Running -> L.settings.serversSettings.bridgeRunningOnTheServer to MaterialTheme.colorScheme.primary
        is LocalServerStatus.Starting -> L.common.starting to ai.antigem.theme.AppColors.warning
        is LocalServerStatus.Stopping -> L.settings.serversSettings.stopping to ai.antigem.theme.AppColors.warning
        is LocalServerStatus.Stopped -> L.settings.serversSettings.bridgeStopped to ai.antigem.theme.AppColors.textSecondary
        is LocalServerStatus.Error -> s.message to MaterialTheme.colorScheme.error
        is LocalServerStatus.Idle -> L.settings.serversSettings.notStarted to ai.antigem.theme.AppColors.textSecondary
    }

    Card(Modifier.searchableSetting(SettingsSection.SERVER_CONTROL, L.settings.serversSettings.serverControl, keywords = "start stop restart log remote").fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Text(L.settings.connections.stopHint, color = MaterialTheme.colorScheme.error)
            Text(L.settings.serversSettings.serverControl, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.Top) {
                Surface(Modifier.padding(top = 4.dp).size(8.dp), shape = CircleShape, color = color) {}
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = color)
                    if (detail.isNotBlank()) Text(detail, fontSize = 13.sp, color = subtle)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                L.settings.serversSettings.sshMessage(ssh.message),
                fontSize = 13.sp, color = if (ssh.connected) MaterialTheme.colorScheme.primary else subtle
            )
            if (tunnels.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(L.settings.serversSettings.sshTunnels, fontSize = 13.sp, color = subtle)
                tunnels.forEach { Text("• " + tunnelDescription(it), fontSize = 14.sp, fontFamily = FontFamily.Monospace, color = subtle) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { LocalServerManager.startServer(context, forceRestart = false) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_CONTROL, L.common.start).fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text(L.common.start, fontSize = 14.sp) }
                OutlinedButton(onClick = { LocalServerManager.restartServer(context) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_CONTROL, L.common.restart).fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text(L.common.restart, fontSize = 14.sp) }
                OutlinedButton(onClick = { LocalServerManager.stopServer() }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_CONTROL, L.common.stop).fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text(L.common.stop, fontSize = 14.sp) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onShowLog, modifier = Modifier.searchableSetting(SettingsSection.SERVER_CONTROL, L.settings.serversSettings.serverLog).fillMaxWidth(), shape = RoundedCornerShape(8.dp)) { Text(L.settings.serversSettings.serverLog, fontSize = 14.sp) }
        }
    }
}

@Composable
internal fun ServerLogDialog(context: Context, onDismiss: () -> Unit) {
    val log by RemoteServerManager.log.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.settings.serversSettings.serverLog, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(Modifier.height(380.dp).verticalScroll(rememberScrollState(), reverseScrolling = true)) {
                Text(
                    log.ifBlank { L.settings.serversSettings.emptyTheBridgeHasNotWritten },
                    fontSize = 10.sp, fontFamily = FontFamily.Monospace, lineHeight = 13.sp
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(L.common.close) } },
        dismissButton = { TextButton(onClick = { RemoteServerManager.refreshLog(context) }) { Text(L.common.refresh) } },
        shape = RoundedCornerShape(16.dp),
        containerColor = MaterialTheme.colorScheme.surface
    )
}


// The manager also uses these lines for diagnostics and forwarding state. Translate only the presentation.
private fun tunnelDescription(line: String): String {
    val mapping = Regex("""(phone|server) 127[.]0[.]0[.]1:(\d+) → (?:phone|server) :(\d+) \((.*)\)""").matchEntire(line)
    if (mapping != null) {
        val (side, from, to, label) = mapping.destructured
        val name = when (label) {
            "bridge" -> L.settings.serversSettings.bridge
            "hub" -> L.settings.serversSettings.hub
            "forward" -> L.settings.connections.noForward
            "plugin host" -> L.settings.connections.pluginHost
            "phone tools" -> L.settings.connections.phoneTools
            else -> label
        }
        return if (side == "phone") L.settings.connections.localTunnel(from, to, name)
            else L.settings.connections.reverseTunnel(from, to, name)
    }
    val failure = Regex("""(.*?)(?:phone )?port (\d+) not forwarded \((.*)\)""").matchEntire(line) ?: return line
    val (label, port, cause) = failure.destructured
    val name = when (label.trim()) {
        "" -> L.settings.connections.phoneTools
        "plugin host" -> L.settings.connections.pluginHost
        else -> label.trim().removeSuffix(":")
    }
    return L.settings.connections.forwardFailure(name, port, cause)
}
