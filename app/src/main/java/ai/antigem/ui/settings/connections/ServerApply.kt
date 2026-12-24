package ai.antigem.ui.settings.connections

import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.*
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.pc.PcConnect
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import ai.antigem.ui.settings.components.*
import android.content.Intent
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.BuildConfig
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.ssh.SshSessionFactory
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting

private val LocalInvalid = compositionLocalOf<String?> { null }

@Composable
internal fun Modifier.invalidField(name: String): Modifier {
    val requester = remember { FocusRequester() }
    if (LocalInvalid.current == name && LocalSettingsReady.current) LaunchedEffect(name) {
        requester.requestFocus()
    }
    return focusRequester(requester)
}

@Composable
internal fun ServerDraft.Validation(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalInvalid provides invalid, content = content)
}

@Composable
internal fun ServerDraft.ApplyPlan(nav: SettingsNavigation, page: SettingsSection, scope: kotlinx.coroutines.CoroutineScope, onSaveServerUrls: suspend (String, String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext

    fun saveAll(hub: String, bridge: String) {
        if (saving || PcConnect.active() != null) return
        saving = true
        hubText = hub
        bridgeText = bridge
        scope.launch {
            try {
                ServerDraft.writeLock.withLock {
                    if (outdated || PcConnect.active() != null) {
                        saveFeedback = L.settings.connections.conflict
                        saveIsError = true
                        return@launch
                    }
                    persist(app)
                    onSaveServerUrls(hub, bridge)
                    committed()
                }
                saveFeedback = L.settings.serversSettings.serverConnectionAndSecuritySettingsSaved
                saveIsError = false
                showRestartDialog = true
            } catch (error: Exception) {
                saveFeedback = L.settings.connections.saveError
                saveIsError = true
            } finally { saving = false }
        }
    }

    fun submit(reviewed: Boolean = false) {
        val hub = AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT)
        val bridge = AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT)
        fun fail(target: SettingsSection, field: String, message: String) {
            invalid = field
            saveFeedback = message
            saveIsError = true
            nav.serverPage(target)
        }
        if (!remote && phoneChroot && ChrootManager.installs.value.none { it.path == ubuntuPath })
            return fail(SERVERS, "ubuntu", L.settings.serversSettings.installTheUbuntuChrootFirstInstall)
        if (bridge == null) return fail(SERVER_ADDRESSES, "bridgeText", L.settings.serversSettings.theIdeBridgeAddressIsNot)
        if (hub == null) return fail(SERVER_ADDRESSES, "hubText", L.settings.serversSettings.theAgyHubAddressIsNot)
        if (remote && tunnel) {
            for ((value, field) in listOf(bridge to "bridgeText", hub to "hubText")) {
                if (!AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(value))) return fail(SERVER_ADDRESSES, field, L.settings.connections.loopback)
                if (value.startsWith("https://")) return fail(SERVER_ADDRESSES, field, L.settings.connections.tunnelHttp)
                val port = runCatching { java.net.URI(value).port }.getOrDefault(-1)
                if (port !in 1..65535) return fail(SERVER_ADDRESSES, field, L.settings.connections.port)
                if (forwards.any { it.enabled && it.localPort == port }) return fail(SERVER_ADDRESSES, field, L.settings.serversSettings.phonePortLpIsAlreadyUsed(port))
            }
            if (java.net.URI(bridge).port == java.net.URI(hub).port) return fail(SERVER_ADDRESSES, "hubText", L.settings.serversSettings.theBridgeAndTheHubNeed)
        }
        if (remote && !tunnel) {
            if (listenBind.any { it.isWhitespace() || it == '/' }) return fail(SERVER_ADDRESSES, "listenBind", L.settings.connections.bindHint)
            for ((value, field) in listOf(listenBridge to "listenBridge", listenHub to "listenHub"))
                if (value.isNotBlank() && (value.toIntOrNull() ?: 0) !in 1..65535) return fail(SERVER_ADDRESSES, field, L.settings.connections.port)
            if ((listenBridge.toIntOrNull() ?: BuildConfig.BRIDGE_PORT) == (listenHub.toIntOrNull() ?: BuildConfig.HUB_PORT))
                return fail(SERVER_ADDRESSES, "listenHub", L.settings.serversSettings.theBridgeAndTheHubNeed)
        }
        if (remote) {
            if (sshHost.isBlank()) return fail(SERVER_SSH, "sshHost", L.settings.serversSettings.enterTheSshHost)
            if ((sshPort.toIntOrNull() ?: 0) !in 1..65535) return fail(SERVER_SSH, "sshPort", L.settings.connections.port)
            if (sshUser.isBlank()) return fail(SERVER_SSH, "sshUser", L.settings.serversSettings.enterTheSshUser)
            if (sshKey.isNotBlank() && !SshSessionFactory.looksLikePrivateKey(sshKey)) return fail(SERVER_SSH, "sshKey", L.settings.serversSettings.theSshKeyIsNotA)
            if (sshPass.isBlank() && sshKey.isBlank()) return fail(SERVER_SSH, "sshPass", L.settings.serversSettings.enterAnSshPasswordOrA)
            if (!tunnel && edgeValue.isNotBlank()) {
                if (!AuthPreferences.isValidEdgeName(edgeName.trim())) return fail(SERVER_SECURITY, "edgeName", L.settings.serversSettings.theAccessHeaderNameMayOnly)
                if (!AuthPreferences.isValidEdgeValue(edgeValue.trim())) return fail(SERVER_SECURITY, "edgeValue", L.settings.serversSettings.theAccessHeaderValueMustBe)
            }
        }
        if (securityToken.length != AuthPreferences.TOKEN_LENGTH) return fail(SERVER_SECURITY, "securityToken", L.settings.connections.token)
        if (!reviewed && (savedMode != mode || savedLocation != location)) { review = true; return }
                val clearHost = listOf(bridge, hub).firstOrNull { u ->
                    u.startsWith("http://", ignoreCase = true) && !AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(u)) && AuthPreferences.hostOf(u) !in clearHostsAccepted
                }?.let { AuthPreferences.hostOf(it) }
                if (remote && !tunnel && clearHost != null) {
                    clearTextAsk = clearHost
                    return
                }
                saveAll(hub, bridge)

    }

    ConnectionCard {
        saveFeedback?.let { Text(it, color = if (saveIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        Text(L.settings.connections.saveHint)
        val tag = if (page == SERVERS) Modifier.searchableSetting(SettingsSection.SERVERS, L.settings.serversSettings.saveServerSecuritySettings, keywords = "apply store connection") else Modifier
        Button(onClick = { submit() }, enabled = !saving, modifier = tag.fillMaxWidth()) {
            Text(if (saving) L.settings.connections.busy else L.settings.serversSettings.saveServerSecuritySettings)
        }
    }
    if (!LocalSettingsPresented.current) return
    if (review) AlertDialog(
        onDismissRequest = { review = false },
        title = { Text(L.settings.connections.apply) },
        text = { Text(L.settings.connections.review(savedLocation, location) + "\n" + L.settings.connections.scope) },
        confirmButton = { Button(onClick = { review = false; submit(true) }) { Text(L.common.save) } },
        dismissButton = { TextButton(onClick = { review = false }) { Text(L.common.cancel) } }
    )
    clearTextAsk?.let { host ->
        HttpWarning(host, cancel = { clearTextAsk = null }) {
            clearTextAsk = null
            clearHostsAccepted = clearHostsAccepted + host
            submit(true)
        }
    }

    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            icon = { Icon(Icons.Outlined.RestartAlt, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp)) },
            title = { Text(L.settings.serversSettings.reopenAntigem, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Text(
                    if (remote) L.settings.serversSettings.settingsSavedReopeningTheAppConnects
                    else L.settings.serversSettings.settingsSavedReopeningTheAppRestarts,
                    fontSize = 13.5.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestartDialog = false
                        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                        if (intent != null) {
                            context.startActivity(Intent.makeRestartActivityTask(intent.component))
                            Runtime.getRuntime().exit(0)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(8.dp)
                ) { Text(L.settings.serversSettings.reopenNow, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }, shape = RoundedCornerShape(8.dp)) {
                    Text(L.common.later, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            shape = RoundedCornerShape(16.dp),
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

}

@Composable
internal fun HttpWarning(host: String, cancel: () -> Unit, confirm: () -> Unit) {
    val tailscale = Regex("^100\\.(6[4-9]|[7-9]\\d|1[01]\\d|12[0-7])\\.").containsMatchIn(host)
    var typed by remember(host) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = cancel,
        title = { ai.antigem.ui.components.FilterObscuredTouches(); Text(L.settings.serversSettings.sendTheBridgeSecretUnencrypted) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(if (tailscale) L.settings.serversSettings.addressIsInTailscalesRangeThe(host) else L.settings.serversSettings.addressIsAPlainHttpAddress(host))
                if (!tailscale) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = typed, onValueChange = { typed = it }, singleLine = true)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = tailscale || typed.trim().equals("unencrypted", ignoreCase = true),
                onClick = confirm
            ) { Text(L.settings.serversSettings.keepPlainHttp) }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(L.common.cancel) } }
    )
}
