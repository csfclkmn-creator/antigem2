package ai.antigem.ui.settings.connections

import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.VisualTransformation
import ai.antigem.ui.settings.components.*
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.preferences.AuthPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ai.antigem.i18n.L

@Composable
internal fun ServerDraft.Security() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    var reveal by remember(LocalSettingsPresented.current) { mutableStateOf(false) }
    val mask = if (reveal) VisualTransformation.None else PasswordVisualTransformation()
    ConnectionCard {
        TextButton(onClick = { reveal = !reveal }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.connections.secrets)) {
            Text(L.settings.connections.secrets)
            Text(if (reveal) L.common.hide else L.common.show, Modifier.padding(start = 8.dp))
        }
    }
    if (confirmNewPhoneKey && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { confirmNewPhoneKey = false },
            title = { Text(L.settings.serversSettings.makeANewKey, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = { Text(L.settings.serversSettings.newKeyMcpWarning, fontSize = 13.5.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        confirmNewPhoneKey = false
                        ai.antigem.data.remote.LocalServerAuth.rotate(context)
                        coroutineScope.launch(Dispatchers.IO) { runCatching { ai.antigem.data.adb.DeviceAccess.ensureTerminalCommands(context) } }
                        ai.antigem.ui.browser.BrowserExtensionManager.instance.restartHost()
                        Toast.makeText(context, L.settings.serversSettings.newKeyMcpRepair, Toast.LENGTH_LONG).show()
                    },
                    shape = RoundedCornerShape(8.dp)
                ) { Text(L.settings.serversSettings.makeNewKey, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { confirmNewPhoneKey = false }) { Text(L.common.cancel) } },
            shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // ----- Proxy access header: a second lock in front of the bridge and the hub (no proxy in tunnel mode) -----
    if (remote && !tunnel) Card(Modifier.searchableSetting(
        SettingsSection.SERVER_SECURITY, L.settings.serversSettings.proxyAccessHeaderSecondLayer, hint = L.settings.serversSettings.optionalTheAppAddsThisHeader,
        keywords = "nginx reverse secret caddy"
    ).fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Security, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.settings.serversSettings.proxyAccessHeaderSecondLayer, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        L.settings.serversSettings.optionalTheAppAddsThisHeader,
                        fontSize = 13.sp, color = subtle
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = edgeName, onValueChange = { edgeName = it.trim(); hubTestStatus = null; bridgeTestStatus = null; saveFeedback = null },
                label = { Text(L.settings.serversSettings.headerName) }, singleLine = true, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.headerName).invalidField("edgeName").fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = edgeValue, visualTransformation = mask, onValueChange = { edgeValue = it.trim(); hubTestStatus = null; bridgeTestStatus = null; saveFeedback = null },
                label = { Text(L.settings.serversSettings.headerValueSecret) }, singleLine = true, shape = RoundedCornerShape(10.dp),
                placeholder = { Text(L.settings.serversSettings.emptyOff) },
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                modifier = Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.headerValueSecret).invalidField("edgeValue").fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            SettingsActions(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { edgeValue = AuthPreferences.generateEdgeHeaderValue(); hubTestStatus = null; bridgeTestStatus = null; saveFeedback = null },
                    shape = RoundedCornerShape(8.dp)
                ) { Icon(Icons.Outlined.Shuffle, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(L.settings.serversSettings.generate, Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.generate), fontSize = 14.sp) }
                OutlinedButton(
                    enabled = edgeValue.isNotBlank(),
                    onClick = {
                        val nginxVar = "http_" + edgeName.trim().lowercase().replace('-', '_')
                        val snippet = L.settings.serversSettings.mapNginxvarAntigemKeyOkDefault(nginxVar, edgeValue.trim())
                        ai.antigem.data.security.SecretClipboard.copy(context, L.settings.shell.nginxRule, snippet)
                        Toast.makeText(context, L.settings.serversSettings.nginxRuleCopied, Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp)
                ) { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(L.settings.serversSettings.copyNginxRule, Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.copyNginxRule), fontSize = 14.sp) }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                L.settings.shell.proxyValue,
                fontSize = 13.sp, color = subtle
            )
        }
    }

    // ----- Security token -----
    Card(Modifier.searchableSetting(
        SettingsSection.SERVER_SECURITY, L.settings.serversSettings.securityTokenHeaderObfuscation, keywords = "secret auth password randomize"
    ).fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Security, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.settings.serversSettings.securityTokenHeaderObfuscation, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (remote && tunnel) L.settings.serversSettings.theSecretThatProtectsTheBridge
                        else if (remote) L.settings.connections.http
                        else L.settings.serversSettings.protectsTheIdeBridgeAndThe,
                        fontSize = 13.sp, color = subtle
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = securityToken, visualTransformation = mask,
                onValueChange = {
                    bridgeTestStatus = null
                    securityToken = it.take(AuthPreferences.TOKEN_LENGTH).filter { c -> c.isLetterOrDigit() }
                    saveFeedback = null
                },
                label = { Text(L.settings.serversSettings.n12CharacterSecretToken) },
                modifier = Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.n12CharacterSecretToken).invalidField("securityToken").fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp),
                trailingIcon = {
                    Text(
                        "${securityToken.length}/12", fontSize = 13.sp,
                        color = if (securityToken.length == AuthPreferences.TOKEN_LENGTH) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.padding(end = 12.dp)
                    )
                }
            )
            Spacer(Modifier.height(8.dp))
            val framedHeader = AuthPreferences.buildFramedHeader(securityToken)
            if (reveal) Text(L.settings.serversSettings.httpFramedHeaderFramedheader(framedHeader), fontSize = 13.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            Spacer(Modifier.height(10.dp))
            SettingsActions(Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { securityToken = AuthPreferences.generateRandomToken(); bridgeTestStatus = null; saveFeedback = null },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Outlined.Shuffle, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(L.settings.serversSettings.randomize, Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.randomize), fontSize = 14.sp)
                }
                OutlinedButton(
                    onClick = {
                        ai.antigem.data.security.SecretClipboard.copy(context, L.settings.shell.framedHeader, framedHeader)
                        Toast.makeText(context, L.settings.connections.copied, Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(L.settings.serversSettings.copyHeader, Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.copyHeader), fontSize = 14.sp)
                }
            }
        }
    }

    // ----- Phone tools key (LocalServerAuth): the other direction, agents -> this phone's MCP / REST server -----
    Card(Modifier.searchableSetting(
        SettingsSection.SERVER_SECURITY, L.settings.serversSettings.phoneToolsKey, hint = L.settings.serversSettings.protectsThisPhonesToolsAgentsSend,
        keywords = "mcp device id rotate new"
    ).fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Key, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(L.settings.serversSettings.phoneToolsKey, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    Text(L.settings.serversSettings.protectsThisPhonesToolsAgentsSend, fontSize = 13.sp, color = subtle)
                }
            }
            Spacer(Modifier.height(10.dp))
            val key by ai.antigem.data.remote.LocalServerAuth.currentKey.collectAsState()
            if (reveal) Text(key ?: ai.antigem.data.remote.LocalServerAuth.key(context), fontFamily = FontFamily.Monospace)
            TextButton(onClick = {
                ai.antigem.data.security.SecretClipboard.copy(context, L.settings.serversSettings.phoneToolsKey, ai.antigem.data.remote.LocalServerAuth.key(context))
                Toast.makeText(context, L.settings.connections.copied, Toast.LENGTH_SHORT).show()
            }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.common.copy)) { Text(L.common.copy) }
            OutlinedButton(onClick = { confirmNewPhoneKey = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)) {
                Icon(Icons.Outlined.Shuffle, null, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(L.settings.serversSettings.newKey, Modifier.searchableSetting(SettingsSection.SERVER_SECURITY, L.settings.serversSettings.newKey), fontSize = 14.sp)
            }
        }
    }

}
