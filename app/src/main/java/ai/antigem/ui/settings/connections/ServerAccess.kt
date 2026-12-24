package ai.antigem.ui.settings.connections

import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import ai.antigem.ui.settings.components.*
import android.content.Context
import android.widget.Toast
import ai.antigem.ui.components.rememberFilePickerLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.BuildConfig
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager
import ai.antigem.data.ssh.SshSessionFactory
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import ai.antigem.i18n.L

@Composable
internal fun ServerDraft.Ssh() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var pinVersion by remember { mutableIntStateOf(0) }
    var forget by remember { mutableStateOf(false) }
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    ai.antigem.ui.settings.search.searchDependency(sshKey.isBlank(), "settings.serversSettings.privateKeyRecommended",
        L.settings.serversSettings.privateKeyRecommended) { it == "settings.serversSettings.keyPassphraseIfItHasOne" }
    val keyPicker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull().orEmpty()
            if (SshSessionFactory.looksLikePrivateKey(text)) {
                sshKey = text.trim(); sshTestStatus = null
                saveFeedback = null
            } else {
                Toast.makeText(context, L.settings.serversSettings.thatFileIsNotAPrivate, Toast.LENGTH_LONG).show()
            }
        }
    }

    // ----- SSH -----
    Card(Modifier.searchableSetting(
        SettingsSection.SERVER_SSH, L.settings.serversSettings.sshAccess, hint = L.settings.serversSettings.usedToInstallStartAndStop, keywords = "login key password host"
    ).fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.settings.serversSettings.sshAccess, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        L.settings.serversSettings.usedToInstallStartAndStop,
                        fontSize = 13.sp, color = subtle
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = sshHost, onValueChange = { sshHost = it; sshTestStatus = null; saveFeedback = null },
                    label = { Text(L.settings.serversSettings.sshHost) }, placeholder = { Text(L.settings.serversSettings.serverHostOrIp) },
                    modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.sshHost).invalidField("sshHost").weight(2f), singleLine = true, shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                )
                OutlinedTextField(
                    value = sshPort, onValueChange = { sshPort = it.filter(Char::isDigit); sshTestStatus = null; saveFeedback = null },
                    label = { Text(L.common.port) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.common.port).invalidField("sshPort").weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = sshUser, onValueChange = { sshUser = it; sshTestStatus = null; saveFeedback = null },
                label = { Text(L.common.user) }, placeholder = { Text(L.settings.serversSettings.notRootIfYouCanAvoid) },
                modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.common.user).invalidField("sshUser").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp)
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = sshPass, onValueChange = { sshPass = it; sshTestStatus = null; saveFeedback = null },
                label = { Text(L.settings.serversSettings.passwordOptionalWhenAKeyIs) },
                modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.passwordOptionalWhenAKeyIs).invalidField("sshPass").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                visualTransformation = PasswordVisualTransformation()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = sshKey, onValueChange = { sshKey = it; sshTestStatus = null; saveFeedback = null },
                label = { Text(L.settings.serversSettings.privateKeyRecommended) }, visualTransformation = PasswordVisualTransformation(),
                placeholder = { Text("-----BEGIN OPENSSH PRIVATE KEY-----") },
                modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.privateKeyRecommended).invalidField("sshKey").fillMaxWidth().height(110.dp), minLines = 3, maxLines = 4, shape = RoundedCornerShape(10.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp)
            )
            SettingsActions(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                OutlinedButton(onClick = { keyPicker.launch(arrayOf("*/*")) }, shape = RoundedCornerShape(8.dp)) {
                    Text(L.settings.serversSettings.chooseKeyFile, Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.chooseKeyFile), fontSize = 14.sp)
                }
                OutlinedButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val text = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                        if (SshSessionFactory.looksLikePrivateKey(text)) { sshKey = text.trim(); sshTestStatus = null; saveFeedback = null }
                        else Toast.makeText(context, L.settings.serversSettings.theClipboardDoesNotHoldA, Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp)
                ) { Text(L.settings.serversSettings.pasteKey, Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.pasteKey), fontSize = 14.sp) }
            }
            if (sshKey.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = sshPassphrase, onValueChange = { sshPassphrase = it; sshTestStatus = null; saveFeedback = null },
                    label = { Text(L.settings.serversSettings.keyPassphraseIfItHasOne) },
                    modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.keyPassphraseIfItHasOne).invalidField("sshPassphrase").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                    visualTransformation = PasswordVisualTransformation()
                )
            }
            sshTestStatus?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (sshSucceeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val host = sshHost.trim()
                        val port = sshPort.toIntOrNull()
                        sshSucceeded = false
                        if (host.isBlank() || sshUser.isBlank()) { sshTestStatus = L.settings.serversSettings.enterTheHostAndTheUser; return@OutlinedButton }
                        if (port == null || port !in 1..65535) { sshTestStatus = L.settings.connections.port; return@OutlinedButton }
                        if (sshKey.isNotBlank() && !SshSessionFactory.looksLikePrivateKey(sshKey)) {
                            sshTestStatus = L.settings.serversSettings.theSshKeyIsNotA
                            return@OutlinedButton
                        }
                        isTestingSsh = true
                        sshTestStatus = L.settings.serversSettings.connectingToHost(host)
                        val request = snapshot()
                        coroutineScope.launch {
                            try {
                                val res = RemoteServerManager.testSsh(host, port, sshUser.trim(), sshPass, sshKey.trim(), sshPassphrase)
                                if (snapshot() != request) { sshTestStatus = null; return@launch }
                                pinVersion++
                            sshSucceeded = res.isSuccess
                            sshTestStatus = res.fold(
                                { L.settings.serversSettings.sshWorksReplace(it.replace('\n', ' ')) },
                                { L.settings.shell.sshFailed(it.message ?: L.settings.shell.refused) }
                            )
                            } finally { if (!isActive) sshTestStatus = null; isTestingSsh = false }
                        }
                    },
                    modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.testSsh).weight(1f), shape = RoundedCornerShape(8.dp), enabled = !isTestingSsh
                ) {
                    if (isTestingSsh) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
                    Text(L.settings.serversSettings.testSsh, fontSize = 14.sp)
                }
            }
        }
    }
    ConnectionCard {
        val host = sshHost.trim()
        val port = sshPort.toIntOrNull() ?: 0
        val fingerprint = remember(host, port, pinVersion) { SshSessionFactory.pinnedFingerprint(host, port) }
        SearchableSetting(SettingsSection.SERVER_SSH, L.settings.connections.host) {
            HostVerification(fingerprint)
        }
        TextButton(onClick = { forget = true }, enabled = fingerprint != null && !isTestingSsh,
            modifier = Modifier.searchableSetting(SettingsSection.SERVER_SSH, L.settings.serversSettings.forgetHostKey,
                hint = L.settings.serversSettings.theServersSshKeyIsPinned, keywords = "fingerprint known hosts reset")
        ) { Text(L.settings.serversSettings.forgetHostKey) }
        if (forget && LocalSettingsPresented.current) AlertDialog(
            onDismissRequest = { forget = false },
            title = { Text(L.settings.serversSettings.forgetHostKey) },
            text = { Text("$host:$port\n$fingerprint\n" + L.settings.connections.unpinned) },
            confirmButton = { TextButton(onClick = {
                SshSessionFactory.forgetHostKey(host, port)
                pinVersion++
                forget = false
                Toast.makeText(context, L.settings.serversSettings.savedHostKeyForgottenTheNext, Toast.LENGTH_LONG).show()
            }) { Text(L.settings.serversSettings.forgetHostKey) } },
            dismissButton = { TextButton(onClick = { forget = false }) { Text(L.common.cancel) } }
        )
    }
}

/** Only Connections has the guarded Forget action. Direct SSH can inspect the same pin. */
@Composable
internal fun HostVerification(fingerprint: String?) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        Text(L.settings.connections.host, fontWeight = FontWeight.Medium)
        Text(fingerprint ?: L.settings.connections.unpinned)
        if (fingerprint != null) Text(L.settings.serversSettings.theServersSshKeyIsPinned)
    }
}

@Composable
internal fun ServerDraft.Addresses(isBridgeOnline: Boolean, isServerOnline: Boolean) {
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    val coroutineScope = rememberCoroutineScope()
    var test by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun authorize(url: String, credentials: Boolean, run: () -> Unit) {
        val host = AuthPreferences.hostOf(url)
        if (credentials && url.startsWith("http://", true) && !AuthPreferences.isLoopbackHost(host) && host !in clearHostsAccepted)
            test = host to run
        else run()
    }
    if (LocalSettingsPresented.current) test?.let { (host, run) ->
        HttpWarning(host, cancel = { test = null }) { test = null; run() }
    }
    // ----- The two addresses -----
    Card(Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.serverAddresses, keywords = "bridge hub url ip").fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Text(L.settings.serversSettings.serverAddresses, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                when {
                    remote && tunnel -> L.settings.serversSettings.use127001With(BuildConfig.BRIDGE_PORT, BuildConfig.HUB_PORT)
                    remote -> L.settings.targets.addressExample
                    else -> L.settings.serversSettings.whereThisPhonesBridgeAndHub
                },
                fontSize = 13.sp, color = subtle
            )

            Spacer(Modifier.height(6.dp))
            Text(
                if (remote && tunnel) L.settings.serversSettings.testHubAndTestBridgeWork
                else L.settings.targets.ports(BuildConfig.BRIDGE_PORT, BuildConfig.HUB_PORT),
                fontSize = 13.sp, color = subtle
            )

        }
    }
    ConnectionCard {
        OutlinedTextField(
            value = bridgeText,
            onValueChange = { bridgeText = it; saveFeedback = null; bridgeTestStatus = null },
            label = { Text(L.settings.serversSettings.ideBridgeAddress) },
            placeholder = { Text(if (remote && !tunnel) "https://bridge.example.com" else AuthPreferences.DEFAULT_BRIDGE_HTTP_URL) },
            modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.ideBridgeAddress).invalidField("bridgeText").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        if (!dirty) ai.antigem.ui.agents.BridgeVersionLine(Modifier)
        StatusLine(if (isTestingBridge) null else if (bridgeTestStatus != null) bridgeSucceeded else if (!dirty) isBridgeOnline else null, L.settings.serversSettings.bridge, AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT) ?: L.settings.serversSettings.invalidAddress)
        bridgeTestStatus?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (bridgeSucceeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
        OutlinedButton(
            onClick = {
                val url = AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT)
                if (url == null) { bridgeSucceeded = false; bridgeTestStatus = L.settings.serversSettings.notAValidAddress; return@OutlinedButton }
                authorize(url, true) {
                    isTestingBridge = true
                    bridgeSucceeded = false
                    bridgeTestStatus = L.settings.shell.contacting(url)
                    val request = snapshot()
                    coroutineScope.launch {
                        try {
                            val (ok, msg) = probeBridge(url, securityToken, edgeOrNull())
                            if (snapshot() != request) { bridgeTestStatus = null; return@launch }
                            bridgeSucceeded = ok
                            bridgeTestStatus = if (ok) L.settings.shell.reachable(L.settings.serversSettings.bridge, msg) else L.settings.shell.probeError(L.settings.serversSettings.bridge, msg)
                        } finally { if (!isActive) bridgeTestStatus = null; isTestingBridge = false }
                    }
                }
            },
            modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.testBridge).fillMaxWidth(), shape = RoundedCornerShape(8.dp), enabled = !isTestingBridge
        ) {
            if (isTestingBridge) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
            Text(L.settings.serversSettings.testBridge, fontSize = 14.sp)
        }
    }
    ConnectionCard {
        OutlinedTextField(
            value = hubText,
            onValueChange = { hubText = it; saveFeedback = null; hubTestStatus = null },
            label = { Text(L.settings.serversSettings.agyHubAddress) },
            placeholder = { Text(if (remote && !tunnel) "https://hub.example.com" else AuthPreferences.DEFAULT_HUB_URL) },
            modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.agyHubAddress).invalidField("hubText").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        StatusLine(if (isTestingHub) null else if (hubTestStatus != null) hubSucceeded else if (!dirty) isServerOnline else null, L.settings.serversSettings.hub, AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT) ?: L.settings.serversSettings.invalidAddress)
        hubTestStatus?.let { Text(it, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = if (hubSucceeded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
        OutlinedButton(
            onClick = {
                val url = AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT)
                if (url == null) { hubSucceeded = false; hubTestStatus = L.settings.serversSettings.notAValidAddress; return@OutlinedButton }
                authorize(url, edgeOrNull() != null) {
                    isTestingHub = true
                    hubSucceeded = false
                    hubTestStatus = L.settings.shell.contacting(url)
                    val request = snapshot()
                    coroutineScope.launch {
                        try {
                            val (ok, msg) = probeHub(url, edgeOrNull())
                            if (snapshot() != request) { hubTestStatus = null; return@launch }
                            hubSucceeded = ok
                            hubTestStatus = if (ok) L.settings.shell.reachable(L.settings.serversSettings.hub, msg) else L.settings.shell.probeError(L.settings.serversSettings.hub, msg)
                        } finally { if (!isActive) hubTestStatus = null; isTestingHub = false }
                    }
                }
            },
            modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.testHub).fillMaxWidth(), shape = RoundedCornerShape(8.dp), enabled = !isTestingHub
        ) {
            if (isTestingHub) { CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp); Spacer(Modifier.width(6.dp)) }
            Text(L.settings.serversSettings.testHub, fontSize = 14.sp)
        }
    }
    if (remote && !tunnel) ConnectionCard {
        Spacer(Modifier.height(14.dp))
        Text(
            L.settings.serversSettings.portsOnTheServer, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.portsOnTheServer, keywords = "listen bind bridge hub")
        )
        Text(
            L.settings.serversSettings.theAddressesAboveAreWhatThe(BuildConfig.BRIDGE_PORT, BuildConfig.HUB_PORT),
            fontSize = 13.sp, color = subtle
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(listenBridge, { listenBridge = it.filter(Char::isDigit); saveFeedback = null }, label = { Text(L.settings.serversSettings.bridgeListensOn) },
                placeholder = { Text(BuildConfig.BRIDGE_PORT.toString()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.bridgeListensOn).invalidField("listenBridge").weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(listenHub, { listenHub = it.filter(Char::isDigit); saveFeedback = null }, label = { Text(L.settings.serversSettings.hubListensOn) },
                placeholder = { Text(BuildConfig.HUB_PORT.toString()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.hubListensOn).invalidField("listenHub").weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(listenBind, { listenBind = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.bridgeBindAddress) },
            placeholder = { Text(L.settings.serversSettings.n127001BehindA) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_ADDRESSES, L.settings.serversSettings.bridgeBindAddress).invalidField("listenBind").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
    }

}
