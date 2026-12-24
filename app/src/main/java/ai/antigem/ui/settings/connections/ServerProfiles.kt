package ai.antigem.ui.settings.connections

import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.navigation.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.runtime.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.preferences.AuthPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting

@Composable
internal fun ServerDraft.Profiles() {
    if (profileTick > 0 && LocalSettingsReady.current) LaunchedEffect(profileTick) {
        profiles = withContext(Dispatchers.IO) { authPrefs.listProfiles(true) + authPrefs.listProfiles(false) }
    }
    val subtle = MaterialTheme.colorScheme.onSurfaceVariant
    ConnectionCard {
                SettingsActions {
                    OutlinedButton(
                        onClick = { profileTick++; showProfileMenu = true },
                        modifier = Modifier.searchableSetting(SettingsSection.SERVERS, L.settings.serversSettings.savedProfiles), shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(L.settings.serversSettings.savedProfiles, fontSize = 14.sp)
                    }
                    OutlinedButton(
                        onClick = { profileWithSecrets = false; profileName = loadedProfile?.takeIf { it.first == remote }?.second.orEmpty(); showSaveProfile = true }, shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.searchableSetting(SettingsSection.SERVERS, L.settings.serversSettings.saveAsProfile, hint = L.settings.serversSettings.pickingAProfileSwitchesToIts, keywords = "preset saved settings")
                    ) {
                        Text(L.settings.serversSettings.saveAsProfile, fontSize = 14.sp)
                    }
                }
                loadedProfile?.let { Text(L.settings.shell.address(L.settings.connections.draft, it.second)) }
                Text(L.settings.serversSettings.pickingAProfileSwitchesToIts, fontSize = 14.sp, color = subtle, modifier = Modifier.padding(top = 4.dp))

    }
    if (!LocalSettingsPresented.current) return
    if (showProfileMenu && profileToDelete == null && profileToUpdate == null) {
        SettingsSheet(onDismiss = { showProfileMenu = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text(L.settings.serversSettings.savedProfiles, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(L.settings.serversSettings.tapOneToLoadItIts, fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = Modifier.padding(top = 2.dp, bottom = 12.dp))
                SettingsCollection(
                    entries = profiles,
                    key = { "${it.optBoolean("remote")}:${it.optString("name")}" },
                    label = { it.optString("name") },
                    count = { L.settings.shell.profiles(it) },
                    filterLabel = L.settings.shell.filterProfiles,
                    empty = L.settings.serversSettings.nothingSavedYetFillInThe,
                    add = {
                        showProfileMenu = false
                        profileName = ""
                        profileWithSecrets = false
                        showSaveProfile = true
                    }
                ) { o ->
                    val r = o.optBoolean("remote")
                    val accent = MaterialTheme.colorScheme.primary
                    val where = AuthPreferences.hostOf(o.optString("bridge")).ifBlank { AuthPreferences.hostOf(o.optString("hub")) }
                        .let { h -> if (r && o.optString("sshUser").isNotBlank()) "${o.optString("sshUser")}@${o.optString("sshHost").ifBlank { h }}" else h }
                    Surface(
                        onClick = {
                            remote = r
                            applyProfile(r, o)
                            hubTestStatus = null; bridgeTestStatus = null; sshTestStatus = null
                            loadedProfile = r to o.optString("name")
                            showProfileMenu = false
                            saveFeedback = L.settings.serversSettings.loadedProfileOptstringTapSaveBelow(o.optString("name"))
                            saveIsError = false
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = settingsCardColor(),
                        border = null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Icon(if (r) Icons.Outlined.Dns else Icons.Outlined.Terminal, null, tint = accent, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.fillMaxWidth()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(o.optString("name"), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Spacer(Modifier.width(8.dp))
                                    Surface(shape = RoundedCornerShape(4.dp), color = accent.copy(alpha = 0.15f)) {
                                        Text(if (r && o.optBoolean("tunnel")) L.settings.serversSettings.sshTunnel else if (r) L.settings.serversSettings.server else L.settings.serversSettings.local, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = accent,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                                    }
                                }
                                val key = r to o.optString("name")
                                if (key == savedProfile) Text(L.settings.chrootSettingsScreens.inUse)
                                if (key == loadedProfile && dirty) Text(L.settings.connections.draft)
                                if (where.isNotBlank()) Text(where, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), maxLines = 1)
                            }
                            TextButton(enabled = r == remote, onClick = { profileWithSecrets = false; profileToUpdate = o }) {
                                Text(L.common.update, fontSize = 14.sp)
                            }
                            TextButton(onClick = { profileToDelete = r to o.optString("name") }) {
                                Text(L.common.delete, fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSaveProfile && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { showSaveProfile = false },
            title = { Text(if (remote) L.settings.serversSettings.saveServerProfile else L.settings.serversSettings.saveLocalProfile, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(profileName, { profileName = it }, label = { Text(L.settings.serversSettings.profileName) }, singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth())
                    if (remote) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.toggleRowSemantics(profileWithSecrets, { profileWithSecrets = it }, role = Role.Checkbox)) {
                            androidx.compose.material3.Checkbox(checked = profileWithSecrets, onCheckedChange = null, modifier = Modifier.mergedIntoRow())
                            Column {
                                Text(L.settings.serversSettings.includeSshPasswordAndKey, fontSize = 13.sp)
                                Text(L.settings.serversSettings.offByDefaultAnyoneUsingThis, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                            }
                        }
                    }
                    if (profiles.any { it.optBoolean("remote") == remote && it.optString("name") == profileName.trim() } && profileName.isNotBlank()) {
                        Text(L.settings.serversSettings.aProfileWithThisNameWill, fontSize = 13.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = profileName.isNotBlank(),
                    onClick = {
                        val existing = authPrefs.listProfiles(remote).firstOrNull { it.optBoolean("remote") == remote && it.optString("name") == profileName.trim() }
                        if (existing != null) {
                            showSaveProfile = false
                            profileToUpdate = existing
                            return@Button
                        }
                        authPrefs.saveProfile(remote, profileName.trim(), profileJson(remote, remote && profileWithSecrets))
                        showSaveProfile = false; profileTick++
                        saveFeedback = L.settings.serversSettings.profileProfilenameSavedOnThisPhone(profileName.trim()); saveIsError = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)
                ) { Text(L.common.save, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showSaveProfile = false }) { Text(L.common.cancel) } },
            shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surface
        )
    }

    profileToUpdate?.let { o ->
        val uRemote = o.optBoolean("remote")
        val uName = o.optString("name")
        val hadSecrets = profileWithSecrets
        AlertDialog(
            onDismissRequest = { profileToUpdate = null },
            title = { Text(L.settings.serversSettings.updateProfile, fontWeight = FontWeight.Bold, fontSize = 17.sp) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (remote) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.toggleRowSemantics(profileWithSecrets, { profileWithSecrets = it }, role = Role.Checkbox)) {
                            androidx.compose.material3.Checkbox(checked = profileWithSecrets, onCheckedChange = null, modifier = Modifier.mergedIntoRow())
                            Column {
                                Text(L.settings.serversSettings.includeSshPasswordAndKey, fontSize = 13.sp)
                                Text(L.settings.serversSettings.offByDefaultAnyoneUsingThis, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                            }
                        }
                    }
                Text(
                    L.settings.serversSettings.unameWillBeOverwrittenWithThe(uName, (if (uRemote) (if (hadSecrets) L.settings.serversSettings.includingTheSshPasswordAndKey else L.settings.serversSettings.withoutTheSshPasswordAndKey) else ".")),
                    fontSize = 13.5.sp
                )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        authPrefs.saveProfile(uRemote, uName, profileJson(uRemote, uRemote && hadSecrets))
                        profileToUpdate = null; profileTick++
                        saveFeedback = L.settings.serversSettings.profileUnameUpdated(uName); saveIsError = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(8.dp)
                ) { Text(L.common.update, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { profileToUpdate = null }) { Text(L.common.cancel) } },
            shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surface
        )
    }

    profileToDelete?.let { (delRemote, name) ->
        SettingsRemoval(
            L.settings.serversSettings.deleteProfile,
            L.settings.shell.removeProfile(name, if (delRemote) L.settings.serversSettings.server else L.settings.serversSettings.local),
            cancel = { profileToDelete = null },
            remove = {
                authPrefs.deleteProfile(delRemote, name)
                if (savedProfile == (delRemote to name)) savedProfile = null
                if (loadedProfile == (delRemote to name)) loadedProfile = null
                profileToDelete = null
                profileTick++
            }
        )
    }

}
