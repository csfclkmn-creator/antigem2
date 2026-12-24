package ai.antigem.ui.settings.terminal

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.AuthPreferences.DirectLogin
import ai.antigem.data.ssh.SshSessionManager
import ai.antigem.data.ssh.SshSessionFactory
import ai.antigem.ui.settings.connections.HostVerification
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ServerDraft
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

internal class SshDraft(initial: DirectLogin) {
    var saved by mutableStateOf(initial)
        private set
    var host by mutableStateOf(initial.host)
    var port by mutableStateOf(initial.port.toString())
    var user by mutableStateOf(initial.user)
    var password by mutableStateOf(initial.password)
    var testing by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var failed by mutableStateOf(false)
    private var revision = 0
    val dirty get() = host != saved.host || port != saved.port.toString() || user != saved.user || password != saved.password
    val goodPort get() = port.toIntOrNull()?.let { it in 1..65535 } == true
    val valid get() = goodPort && user.isNotBlank() && host.isNotBlank() && !saving && !testing
    fun edited() { revision++; message = null; failed = false }
    fun reset(login: DirectLogin = saved) {
        edited()
        saved = login
        host = login.host
        port = login.port.toString()
        user = login.user
        password = login.password
    }
    fun matches(login: DirectLogin) = login.host == saved.host && login.port == saved.port &&
        login.user == saved.user && login.password == saved.password

    fun save(scope: CoroutineScope, prefs: AuthPreferences) {
        if (!valid) return
        val target = DirectLogin(host.trim(), port.toInt(), user.trim(), password)
        val request = revision
        saving = true
        scope.launch {
            try {
                ServerDraft.writeLock.withLock {
                    if (!matches(prefs.directLogin.first()) || AuthPreferences.remoteShell ||
                        AuthPreferences.pcOverride != null || !prefs.useSshTerminal.first()) {
                        failed = true
                        message = L.settings.terminal.changed
                        return@withLock
                    }
                    prefs.saveSshSettings(target.host, target.port, target.user, target.password)
                    ServerDraft.sshChanged()
                    saved = target
                    if (revision == request) {
                        reset()
                        message = L.settings.dialog.sshSettingsSavedSuccessfully
                    }
                }
            } catch (_: java.io.IOException) {
                failed = true
                message = L.settings.terminal.writeFailed
            } finally { saving = false }
        }
    }

    fun test(scope: CoroutineScope) {
        if (!valid || AuthPreferences.remoteShell || AuthPreferences.pcOverride != null) return
        val request = revision
        val target = DirectLogin(host.trim(), port.toInt(), user.trim(), password)
        testing = true
        failed = false
        message = L.settings.dialog.testingSshConnectionToHoststate(host)
        scope.launch {
            try {
                val result = SshSessionManager.testConnection(target.host, target.port, target.user, target.password)
                if (revision == request) {
                    failed = result.isFailure
                    message = if (failed) L.settings.shell.sshFailed(
                        result.exceptionOrNull()?.localizedMessage ?: L.settings.shell.refused
                    ) else L.settings.dialog.sshConnectionSuccessful
                }
            } finally { testing = false }
        }
    }
}

@Composable
internal fun SshFields(editor: TerminalDraft, prefs: AuthPreferences, writes: CoroutineScope) {
    val login = prefs.directLogin.collectAsState(initial = editor.ssh?.saved).value
    if (login == null) {
        SettingsCardRow { SettingsStatus(SettingsState.Busy, L.common.loading) }
        return
    }
    val draft = remember(editor) { editor.ssh ?: SshDraft(login).also { editor.ssh = it } }
    val stale = !draft.matches(login) && !draft.saving
    LaunchedEffect(login) {
        if (!draft.matches(login) && !draft.dirty && !draft.saving) draft.reset(login)
    }
    ConnectionCard {
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.settings.dialog.sshHost) {
            SettingsField(L.settings.dialog.sshHost, draft.host, Modifier.fillMaxWidth(),
                error = if (draft.host.isBlank()) L.settings.serversSettings.enterTheSshHost else null) {
                draft.host = it
                draft.edited()
            }
        }
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.common.port) {
            SettingsField(L.common.port, draft.port, Modifier.fillMaxWidth(), number = true,
                error = if (draft.goodPort) null else L.settings.shell.portRange) {
                draft.port = it
                draft.edited()
            }
        }
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.common.user) {
            SettingsField(L.common.user, draft.user, Modifier.fillMaxWidth(),
                error = if (draft.user.isBlank()) L.settings.serversSettings.enterTheSshUser else null) {
                draft.user = it
                draft.edited()
            }
        }
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.settings.dialog.password) {
            SettingsField(L.settings.dialog.password, draft.password, Modifier.fillMaxWidth(), secret = true) {
                draft.password = it
                draft.edited()
            }
        }
        val pin = remember(draft.host, draft.port, draft.testing) {
            if (draft.goodPort && draft.host.isNotBlank())
                SshSessionFactory.pinnedFingerprint(draft.host.trim(), draft.port.toInt()) else null
        }
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.settings.connections.host, keywords = "ssh pin fingerprint host key") {
            HostVerification(pin)
        }
        if (stale && draft.dirty) Text(L.settings.terminal.changed, color = MaterialTheme.colorScheme.error)
        else draft.message?.let {
            SettingsStatus(when {
                draft.testing -> SettingsState.Busy
                draft.failed -> SettingsState.Failed
                else -> SettingsState.Ready
            }, it)
        }
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.settings.dialog.testSshConnection) {
            OutlinedButton({ draft.test(writes) }, Modifier.fillMaxWidth(), enabled = draft.valid) {
                Text(L.settings.dialog.testSshConnection)
            }
        }
        if (draft.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        SearchableSetting(SettingsSection.TERMINAL_CONNECTION, L.settings.dialog.saveSshSettings) {
            Button({ draft.save(writes, prefs) }, Modifier.fillMaxWidth(), enabled = draft.valid && !stale) {
                Text(L.settings.dialog.saveSshSettings)
            }
        }
        TextButton({ draft.reset(login) }, enabled = !draft.saving) { Text(L.common.cancel) }
    }
}
