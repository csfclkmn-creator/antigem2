package ai.antigem.ui.settings.connections

import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.*
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.data.local.chroot.ChrootManager
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import ai.antigem.ui.settings.components.*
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
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager
import ai.antigem.i18n.L

@Composable
internal fun ServerDraft.Paths() {
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    if (remote) {
            ConnectionCard {
                SearchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.advancedServerPathsAndPorts, keywords = "binary install folder listen") {
                    Text(L.settings.serversSettings.advancedServerPathsAndPorts, fontWeight = FontWeight.Medium)
                }
                        Text(
                            L.settings.serversSettings.theseAreThePathsOnThe,
                            fontSize = 13.sp, color = subtle
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteBridgeBin, { remoteBridgeBin = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.bridgeBinaryOnTheServer) },
                            placeholder = { Text(RemoteServerManager.defaultBridgeBin(remoteInstallDir)) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.bridgeBinaryOnTheServer).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteAgyBin, { remoteAgyBin = it; saveFeedback = null }, label = { Text(L.settings.connections.remoteAgy) },
                            placeholder = { Text(RemoteServerManager.DEFAULT_AGY_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.connections.remoteAgy).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteClaudeBin, { remoteClaudeBin = it; saveFeedback = null }, label = { Text(L.settings.connections.remoteClaude) },
                            placeholder = { Text(RemoteServerManager.DEFAULT_CLAUDE_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.connections.remoteClaude).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteOpenCodeBin, { remoteOpenCodeBin = it; saveFeedback = null }, label = { Text(L.settings.connections.remoteOpenCode) },
                            placeholder = { Text(RemoteServerManager.DEFAULT_OPENCODE_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.connections.remoteOpenCode).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteCodexBin, { remoteCodexBin = it; saveFeedback = null }, label = { Text(L.settings.connections.remoteCodex) },
                            placeholder = { Text(RemoteServerManager.DEFAULT_CODEX_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.connections.remoteCodex).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(remoteInstallDir, {
                            // while the bridge path is still the default of the old folder, it follows the folder
                            if (remoteBridgeBin == RemoteServerManager.defaultBridgeBin(remoteInstallDir)) remoteBridgeBin = RemoteServerManager.defaultBridgeBin(it)
                            remoteInstallDir = it; saveFeedback = null
                        }, label = { Text(L.settings.serversSettings.bridgeFolderInTheServerHome) },
                            modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.bridgeFolderInTheServerHome).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                TextButton(onClick = {
                    remoteBridgeBin = ""; remoteAgyBin = ""; remoteClaudeBin = ""
                    remoteOpenCodeBin = ""; remoteCodexBin = ""; remoteInstallDir = ".antigem"
                    saveFeedback = L.settings.serversSettings.agentPathsResetToTheDefaults
                    saveIsError = false
                }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.connections.clearFields)) {
                    Text(L.settings.connections.clearFields)
                }
            }
        } else if (phoneChroot) {
            // ----- the Ubuntu chroot's agent paths (paths inside the chroot) -----
            Card(Modifier.searchableSetting(
                SettingsSection.SERVER_PATHS, L.settings.serversSettings.agentPathsInTheUbuntuChroot, hint = L.settings.serversSettings.forAdvancedUseOnlyLeaveThem,
                keywords = "binary location claude codex"
            ).fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(L.settings.serversSettings.agentPathsInTheUbuntuChroot, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            Text(L.settings.serversSettings.forAdvancedUseOnlyLeaveThem, fontSize = 13.sp, color = subtle)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(chrootBridgeBin, { chrootBridgeBin = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.ideBridge) },
                        placeholder = { Text(ai.antigem.data.local.chroot.ChrootManager.BRIDGE_IN_CHROOT) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.ideBridge).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(chrootAgyBin, { chrootAgyBin = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.agyHubAgy) },
                        placeholder = { Text(RemoteServerManager.DEFAULT_AGY_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.agyHubAgy).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(chrootClaudeBin, { chrootClaudeBin = it; saveFeedback = null }, label = { Text(L.common.claudeCode) },
                        placeholder = { Text(RemoteServerManager.DEFAULT_CLAUDE_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.common.claudeCode).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(chrootOpenCodeBin, { chrootOpenCodeBin = it; saveFeedback = null }, label = { Text(L.drawer.chatHistoryDrawer.opencode) },
                        placeholder = { Text(RemoteServerManager.DEFAULT_OPENCODE_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.drawer.chatHistoryDrawer.opencode).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(chrootCodexBin, { chrootCodexBin = it; saveFeedback = null }, label = { Text(L.common.codex) },
                        placeholder = { Text(RemoteServerManager.DEFAULT_CODEX_BIN) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.common.codex).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(L.settings.serversSettings.passedToTheBridgeOnLaunch,
                        fontSize = 13.sp, color = subtle)
                    Text(L.settings.serversSettings.installingFromTheAppSettingsEach,
                        fontSize = 13.sp, color = subtle)
                    Text(L.settings.serversSettings.ideBridgeAntigemPutsThisApp(ai.antigem.data.local.chroot.ChrootManager.BRIDGE_IN_CHROOT),
                        fontSize = 13.sp, color = subtle)
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            chrootBridgeBin = ""; chrootAgyBin = ""; chrootClaudeBin = ""; chrootOpenCodeBin = ""; chrootCodexBin = ""
                            saveFeedback = L.settings.serversSettings.agentPathsResetToTheDefaults
                            saveIsError = false
                        },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.settings.serversSettings.resetToDefaults, Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.resetToDefaults), fontSize = 14.sp)
                    }
                }
            }
        } else {
            // ----- local binaries (AntiGem's built-in environment) -----
            Card(Modifier.searchableSetting(
                SettingsSection.SERVER_PATHS, L.settings.serversSettings.agentPathsInAntigem, hint = L.settings.serversSettings.forAdvancedUseOnlyLeaveThem,
                keywords = "binary location claude codex"
            ).fillMaxWidth(), RoundedCornerShape(16.dp), CardDefaults.cardColors(containerColor = settingsCardColor()), border = null) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Terminal, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(L.settings.serversSettings.agentPathsInAntigem, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            Text(L.settings.serversSettings.forAdvancedUseOnlyLeaveThem, fontSize = 13.sp, color = subtle)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(bridgeBinPath, { bridgeBinPath = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.ideBridgeBinaryPath) },
                        placeholder = { Text(authPrefs.getDefaultBridgeBinaryPath()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.ideBridgeBinaryPath).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(agyBinPath, { agyBinPath = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.agyHubBinaryPath) },
                        placeholder = { Text(authPrefs.getDefaultAgyBinaryPath()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.agyHubBinaryPath).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(claudeBinPath, { claudeBinPath = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.claudeCodeBinaryPath) },
                        placeholder = { Text(authPrefs.getDefaultClaudeBinaryPath()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.claudeCodeBinaryPath).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(openCodeBinPath, { openCodeBinPath = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.opencodeBinaryPath) },
                        placeholder = { Text(authPrefs.getDefaultOpenCodeBinaryPath()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.opencodeBinaryPath).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(codexBinPath, { codexBinPath = it; saveFeedback = null }, label = { Text(L.settings.serversSettings.codexBinaryPath) },
                        placeholder = { Text(authPrefs.getDefaultCodexBinaryPath()) }, modifier = Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.codexBinaryPath).fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(10.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        L.settings.serversSettings.passedToTheBridgeOnLaunch2,
                        fontSize = 13.sp, color = subtle
                    )
                    Text(
                        L.settings.serversSettings.claudeCodeTheDefaultIsAntigems,
                        fontSize = 13.sp, color = subtle
                    )
                    Text(
                        L.settings.serversSettings.opencodeTheDefaultIsWhereIts,
                        fontSize = 13.sp, color = subtle
                    )
                    Text(
                        L.settings.serversSettings.codexTheDefaultIsTheTermux,
                        fontSize = 13.sp, color = subtle
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            hubText = AuthPreferences.defaultLocalHubUrl(phoneChroot)
                            bridgeText = AuthPreferences.defaultLocalBridgeUrl(phoneChroot)
                            bridgeBinPath = ""; agyBinPath = ""; claudeBinPath = ""; openCodeBinPath = ""; codexBinPath = ""
                            saveFeedback = L.settings.serversSettings.settingsResetToDefaultsClickSave
                            saveIsError = false
                        },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Outlined.RestartAlt, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(L.settings.serversSettings.resetAllToDefaults, Modifier.searchableSetting(SettingsSection.SERVER_PATHS, L.settings.serversSettings.resetAllToDefaults), fontSize = 14.sp)
                    }
                }
            }
        }

}
