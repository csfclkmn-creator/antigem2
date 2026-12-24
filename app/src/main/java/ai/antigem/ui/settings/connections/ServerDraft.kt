package ai.antigem.ui.settings.connections

import ai.antigem.BuildConfig
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager
import ai.antigem.i18n.L
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.first

/** Per activity, then per Settings session and editor root. Never serialized. */
internal class RuntimeEditors : androidx.lifecycle.ViewModel() {
    val teamRules = mutableMapOf<Long, MutableMap<Long, ai.antigem.ui.teams.TeamRuleDraft>>()
    val terminals = mutableMapOf<Long, MutableMap<Long, ai.antigem.ui.settings.terminal.TerminalDraft>>()
    val sessions = mutableMapOf<Long, MutableMap<Long, ServerDraft>>()
}

internal class ServerDraft(
    defaults: ServerDefaults, val authPrefs: AuthPreferences, currentHubUrl: String, currentBridgeUrl: String
) {
    companion object {
        fun sshChanged() { revision++ }
        val writeLock = kotlinx.coroutines.sync.Mutex()
        var revision by mutableLongStateOf(0L)
            private set
    }

    private var loadedRevision by mutableLongStateOf(revision)
    val outdated get() = loadedRevision != revision

    fun committed() {
        revision++
        loadedRevision = revision
        markSaved()
    }

    var ubuntuPath by mutableStateOf(ChrootManager.activePath.value)
    var saving by mutableStateOf(false)
    var invalid by mutableStateOf<String?>(null)
    var review by mutableStateOf(false)
    var savedLocation by mutableStateOf("")
    var savedMode by mutableStateOf("")
    var savedProfile by mutableStateOf<Pair<Boolean,String>?>(null)
    var savedSnapshot by mutableStateOf<String?>(null)
    val dirty get() = savedSnapshot != null && savedSnapshot != snapshot()

    var securityToken by mutableStateOf(defaults.securityToken)

    var remote by mutableStateOf(AuthPreferences.currentRemoteMode)
    // only with remote: reach the server's bridge/hub through the SSH connection instead of a domain or open ports
    var tunnel by mutableStateOf(AuthPreferences.currentRemoteMode && AuthPreferences.currentRemoteTunnel)
    // Direct HTTP hosts require confirmation before sending credentials.
    var clearTextAsk by mutableStateOf<String?>(null)
    var clearHostsAccepted by mutableStateOf(listOfNotNull(AuthPreferences.hostOf(AuthPreferences.currentBridgeHttpUrl).takeIf {
        AuthPreferences.currentRemoteMode && !AuthPreferences.currentRemoteTunnel && AuthPreferences.currentBridgeHttpUrl.startsWith("http://") }))
    // on this phone: the Termux environment or the rooted Ubuntu chroot
    // only the chroot and x86_64 builds have the Ubuntu chroot (the normal one has no Linux bridge for it)
    var phoneChroot by mutableStateOf(defaults.phoneChroot)
    var confirmNewPhoneKey by mutableStateOf(false)
    var hubText by mutableStateOf(currentHubUrl.ifBlank { AuthPreferences.DEFAULT_HUB_URL })
    var bridgeText by mutableStateOf(currentBridgeUrl.ifBlank { AuthPreferences.DEFAULT_BRIDGE_HTTP_URL })

    // local binaries
    // every path field is empty unless the user set a path: empty = the default (shown as the field's hint)
    fun custom(value: String, default: String) = value.trim().takeIf { it != default.trim() }.orEmpty()
    var bridgeBinPath by mutableStateOf(defaults.bridgeBinPath)
    var agyBinPath by mutableStateOf(defaults.agyBinPath)
    var claudeBinPath by mutableStateOf(defaults.claudeBinPath)
    var openCodeBinPath by mutableStateOf(defaults.openCodeBinPath)
    var codexBinPath by mutableStateOf(defaults.codexBinPath)
    // the Ubuntu chroot's own agent paths (blank = the default, where the agent's installer puts it)
    var chrootBridgeBin by mutableStateOf(defaults.chrootBridgeBin)
    var chrootAgyBin by mutableStateOf(defaults.chrootAgyBin)
    var chrootClaudeBin by mutableStateOf(defaults.chrootClaudeBin)
    var chrootOpenCodeBin by mutableStateOf(defaults.chrootOpenCodeBin)
    var chrootCodexBin by mutableStateOf(defaults.chrootCodexBin)

    // SSH (loaded from the saved settings)
    var sshHost by mutableStateOf("")
    var sshPort by mutableStateOf("22")
    var sshUser by mutableStateOf("")
    var sshPass by mutableStateOf("")
    var sshKey by mutableStateOf(AuthPreferences.currentSshPrivateKey)
    var sshPassphrase by mutableStateOf(AuthPreferences.currentSshKeyPassphrase)

    // server side paths and ports (blank = automatic)
    // a blank saved value means "the default", so the default itself is shown (and saved) instead of an empty box
    var remoteBridgeBin by mutableStateOf(defaults.remoteBridgeBin)
    var remoteAgyBin by mutableStateOf(defaults.remoteAgyBin)
    var remoteClaudeBin by mutableStateOf(defaults.remoteClaudeBin)
    var remoteOpenCodeBin by mutableStateOf(defaults.remoteOpenCodeBin)
    var remoteCodexBin by mutableStateOf(defaults.remoteCodexBin)
    var remoteInstallDir by mutableStateOf(defaults.remoteInstallDir)

    var listenBridge by mutableStateOf(defaults.listen.first)
    var listenHub by mutableStateOf(defaults.listen.second)
    var listenBind by mutableStateOf(defaults.listen.third)

    // Server mode: an extra header the reverse proxy checks before it lets a request through to the bridge or the hub

    var edgeName by mutableStateOf(defaults.edge.first)
    var edgeValue by mutableStateOf(defaults.edge.second)
    fun edgeOrNull(): Pair<String, String>? =
        if (remote && !tunnel && edgeName.trim().isNotEmpty() && edgeValue.trim().isNotEmpty()) edgeName.trim() to edgeValue.trim() else null

    var hubSucceeded by mutableStateOf(false)
    var hubTestStatus by mutableStateOf<String?>(null)
    var isTestingHub by mutableStateOf(false)
    var bridgeSucceeded by mutableStateOf(false)
    var bridgeTestStatus by mutableStateOf<String?>(null)
    var isTestingBridge by mutableStateOf(false)
    var sshSucceeded by mutableStateOf(false)
    var sshTestStatus by mutableStateOf<String?>(null)
    var isTestingSsh by mutableStateOf(false)
    var saveFeedback by mutableStateOf<String?>(null)
    var saveIsError by mutableStateOf(false)
    var showRestartDialog by mutableStateOf(false)
    var showServerLog by mutableStateOf(false)
    var showProfileMenu by mutableStateOf(false)
    var showSaveProfile by mutableStateOf(false)
    var profileName by mutableStateOf("")
    var profileWithSecrets by mutableStateOf(false)
    var profileToDelete by mutableStateOf<Pair<Boolean, String>?>(null)
    var profileToUpdate by mutableStateOf<org.json.JSONObject?>(null)
    var loadedProfile by mutableStateOf<Pair<Boolean, String>?>(null)
    var profileTick by mutableIntStateOf(0)
    var profiles by mutableStateOf(defaults.profiles)
    var forwards by mutableStateOf(defaults.forwards)

    fun snapshot() = listOf(
        remote, tunnel, phoneChroot, ubuntuPath, hubText.trim(), bridgeText.trim(), bridgeBinPath.trim(), agyBinPath.trim(), claudeBinPath.trim(), openCodeBinPath.trim(), codexBinPath.trim(),
        chrootBridgeBin.trim(), chrootAgyBin.trim(), chrootClaudeBin.trim(), chrootOpenCodeBin.trim(), chrootCodexBin.trim(),
        securityToken.trim(), sshHost.trim(), sshPort.trim(), sshUser.trim(), sshPass, sshKey.trim(), sshPassphrase,
        remoteBridgeBin.trim(), remoteAgyBin.trim(), remoteClaudeBin.trim(), remoteOpenCodeBin.trim(), remoteCodexBin.trim(), remoteInstallDir.trim(),
        listenBridge.trim(), listenHub.trim(), listenBind.trim(), edgeName.trim(), edgeValue.trim()
    ).joinToString("\u0001")

    // Each mode keeps its own saved settings (JSON), so switching back and forth does not make you type everything again.
    fun profileJson(forRemote: Boolean, withSecrets: Boolean): org.json.JSONObject = org.json.JSONObject().apply {
        put("hub", hubText.trim()); put("bridge", bridgeText.trim())
        if (forRemote) {
            put("tunnel", tunnel)
            put("sshHost", sshHost.trim()); put("sshPort", sshPort.trim()); put("sshUser", sshUser.trim())
            put("edgeName", edgeName.trim())
            if (withSecrets) { put("sshPass", sshPass); put("sshKey", sshKey.trim()); put("sshPassphrase", sshPassphrase); put("edgeValue", edgeValue.trim()) }
            put("bridgeBin", remoteBridgeBin.trim()); put("agyBin", remoteAgyBin.trim()); put("claudeBin", remoteClaudeBin.trim())
            put("openCodeBin", remoteOpenCodeBin.trim())
            put("codexBin", remoteCodexBin.trim())
            put("installDir", remoteInstallDir.trim())
            put("listenBridge", listenBridge.trim()); put("listenHub", listenHub.trim()); put("listenBind", listenBind.trim())
        } else {
            put("ubuntu", phoneChroot)
            if (phoneChroot) {
                put("ubuntuPath", ubuntuPath)
                put("ubuntuBridge", chrootBridgeBin)
                put("ubuntuHub", chrootAgyBin)
                put("ubuntuClaude", chrootClaudeBin)
                put("ubuntuOpenCode", chrootOpenCodeBin)
                put("ubuntuCodex", chrootCodexBin)
            }
            put("bridgeBin", bridgeBinPath.trim()); put("agyBin", agyBinPath.trim()); put("claudeBin", claudeBinPath.trim())
            put("openCodeBin", openCodeBinPath.trim())
            put("codexBin", codexBinPath.trim())
        }
    }

    fun applyProfile(forRemote: Boolean, o: org.json.JSONObject) {
        hubText = o.optString("hub", hubText); bridgeText = o.optString("bridge", bridgeText)
        tunnel = forRemote && o.optBoolean("tunnel", false)
        if (forRemote) {
            sshHost = o.optString("sshHost"); sshPort = o.optString("sshPort", "22").ifBlank { "22" }
            sshUser = o.optString("sshUser")
            sshPass = o.optString("sshPass")
            sshKey = o.optString("sshKey")
            sshPassphrase = o.optString("sshPassphrase")
            edgeName = o.optString("edgeName").ifBlank { AuthPreferences.DEFAULT_EDGE_HEADER_NAME }
            edgeValue = o.optString("edgeValue")
            remoteInstallDir = o.optString("installDir").ifBlank { ".antigem" }
            remoteBridgeBin = custom(o.optString("bridgeBin"), RemoteServerManager.defaultBridgeBin(remoteInstallDir))
            remoteAgyBin = custom(o.optString("agyBin"), RemoteServerManager.DEFAULT_AGY_BIN)
            remoteClaudeBin = custom(o.optString("claudeBin"), RemoteServerManager.DEFAULT_CLAUDE_BIN)
            remoteOpenCodeBin = custom(o.optString("openCodeBin"), RemoteServerManager.DEFAULT_OPENCODE_BIN)
            remoteCodexBin = custom(o.optString("codexBin"), RemoteServerManager.DEFAULT_CODEX_BIN)
            listenBridge = o.optString("listenBridge"); listenHub = o.optString("listenHub"); listenBind = o.optString("listenBind")
        } else {
            phoneChroot = BuildConfig.HAS_CHROOT && o.optBoolean("ubuntu", false)
            if (phoneChroot) {
                ubuntuPath = o.optString("ubuntuPath").takeIf { it.isNotBlank() } ?: ChrootManager.activePath.value
                chrootBridgeBin = o.optString("ubuntuBridge", chrootBridgeBin)
                chrootAgyBin = o.optString("ubuntuHub", chrootAgyBin)
                chrootClaudeBin = o.optString("ubuntuClaude", chrootClaudeBin)
                chrootOpenCodeBin = o.optString("ubuntuOpenCode", chrootOpenCodeBin)
                chrootCodexBin = o.optString("ubuntuCodex", chrootCodexBin)
            }
            bridgeBinPath = custom(o.optString("bridgeBin", bridgeBinPath), authPrefs.getDefaultBridgeBinaryPath())
            agyBinPath = custom(o.optString("agyBin", agyBinPath), authPrefs.getDefaultAgyBinaryPath())
            claudeBinPath = custom(o.optString("claudeBin", claudeBinPath), authPrefs.getDefaultClaudeBinaryPath())
            openCodeBinPath = custom(o.optString("openCodeBin", openCodeBinPath), authPrefs.getDefaultOpenCodeBinaryPath())
            codexBinPath = custom(o.optString("codexBin", codexBinPath), authPrefs.getDefaultCodexBinaryPath())
        }
    }

    /** Local (phone), Server (domain or open ports) or Server through an SSH tunnel. */
    fun selectMode(r: Boolean, t: Boolean) {
        if (r == remote && t == tunnel) return
        saveFeedback = null; hubTestStatus = null; bridgeTestStatus = null
        val bridgeLoopback = AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(AuthPreferences.normalizeServerUrl(bridgeText, BuildConfig.BRIDGE_PORT).orEmpty()))
        val hubLoopback = AuthPreferences.isLoopbackHost(AuthPreferences.hostOf(AuthPreferences.normalizeServerUrl(hubText, BuildConfig.HUB_PORT).orEmpty()))
        when {
            !r -> { hubText = AuthPreferences.DEFAULT_HUB_URL; bridgeText = AuthPreferences.DEFAULT_BRIDGE_HTTP_URL }
            // the tunnel needs 127.0.0.1 addresses: start from the default ports (= what the server listens on)
            t -> {
                if (!bridgeLoopback) bridgeText = AuthPreferences.DEFAULT_BRIDGE_HTTP_URL
                if (!hubLoopback) hubText = AuthPreferences.DEFAULT_HUB_URL
            }
            // a phone address makes no sense for a server reached directly: start from empty boxes
            bridgeLoopback -> { hubText = ""; bridgeText = "" }
        }
        remote = r; tunnel = r && t
        loadedProfile = null
    }

    /** This phone, with the Termux environment or the Ubuntu chroot: each has its own default ports (an address set by hand stays). */
    fun selectPhone(chroot: Boolean) {
        if (!remote && chroot == phoneChroot) return
        val wasRemote = remote
        selectMode(false, false)
        phoneChroot = chroot
        loadedProfile = null
        val h = hubText.trim().trimEnd('/')
        val b = bridgeText.trim().trimEnd('/')
        if (wasRemote || h.isEmpty() || h == AuthPreferences.defaultLocalHubUrl(!chroot)) hubText = AuthPreferences.defaultLocalHubUrl(chroot)
        if (wasRemote || b.isEmpty() || b == AuthPreferences.defaultLocalBridgeUrl(!chroot)) bridgeText = AuthPreferences.defaultLocalBridgeUrl(chroot)
    }

    suspend fun initialize(currentBridgeUrl: String) {
        val bridgeHost = AuthPreferences.hostOf(currentBridgeUrl)
        val storedHost = authPrefs.termuxSshHost.first()
        sshHost = if (AuthPreferences.currentRemoteMode && AuthPreferences.isLoopbackHost(storedHost) && bridgeHost.isNotBlank() && !AuthPreferences.isLoopbackHost(bridgeHost)) bridgeHost
        else if (AuthPreferences.currentRemoteMode) storedHost else ""
        sshPort = (if (AuthPreferences.currentRemoteMode) authPrefs.termuxSshPort.first() else 22).toString()
        sshUser = if (AuthPreferences.currentRemoteMode) authPrefs.termuxSshUser.first() else ""
        sshPass = if (AuthPreferences.currentRemoteMode) authPrefs.termuxSshPass.first() else ""
        markSaved()
    }

    val mode get() = when {
        remote -> if (tunnel) "tunnel" else "remote"
        phoneChroot -> "ubuntu"
        else -> "phone"
    }

    val location get() = when {
        remote && tunnel -> L.settings.connections.via(sshHost)
        remote -> sshHost.ifBlank { L.common.server }
        phoneChroot -> ubuntuPath ?: L.common.ubuntuChroot
        else -> L.settings.connections.phone
    }

    fun markSaved() {
        savedSnapshot = snapshot()
        savedMode = mode
        savedLocation = location
        val plan = profileJson(remote, false)
        val matches = profiles.filter { profile ->
            profile.optBoolean("remote") == remote && plan.keys().asSequence().all { key ->
                profile.optString(key) == plan.optString(key) || (key == "ubuntu" && !phoneChroot && !profile.has(key))
            }
        }
        savedProfile = (matches.firstOrNull { it.optString("name") == loadedProfile?.second } ?: matches.singleOrNull())
            ?.let { remote to it.optString("name") }
        invalid = null
    }

    suspend fun persist(context: android.content.Context) {
        val selected = if (!remote && phoneChroot) ChrootManager.installs.value.first { it.path == ubuntuPath } else null
        val tokenToSave = securityToken
        authPrefs.saveSecurityToken(tokenToSave)
        val wasChroot = authPrefs.isChrootModeSync()
        authPrefs.saveRemoteModeSync(remote)
        authPrefs.saveRemoteTunnelSync(remote && tunnel)
        if (!remote) {
            if (selected != null) ChrootManager.activate(context, selected) else ChrootManager.useTermux(context)
        }
        // the chroot's bridge outlives the app: stop it when the agents no longer run there
        if (wasChroot && (remote || !phoneChroot)) ai.antigem.data.local.chroot.ChrootManager.stopBridge(context)
        if (remote) {
            authPrefs.saveSshSettings(sshHost.trim(), sshPort.toIntOrNull() ?: 22, sshUser.trim(), sshPass)
            authPrefs.saveSshKeySync(sshKey, sshPassphrase)
            authPrefs.saveRemoteBinariesSync(remoteBridgeBin, remoteAgyBin, remoteClaudeBin, remoteOpenCodeBin, remoteCodexBin)
            authPrefs.saveRemoteInstallDirSync(remoteInstallDir)
            authPrefs.saveRemoteListenSync(listenBridge, listenHub, listenBind)
            authPrefs.saveEdgeHeaderSync(edgeName, edgeValue)
        } else {
            authPrefs.saveAgyBridgeBinaryPath(bridgeBinPath.trim().ifBlank { authPrefs.getDefaultBridgeBinaryPath() })
            authPrefs.saveAgyBinaryPath(agyBinPath.trim().ifBlank { authPrefs.getDefaultAgyBinaryPath() })
            authPrefs.saveClaudeBinaryPath(claudeBinPath.trim().ifBlank { authPrefs.getDefaultClaudeBinaryPath() })
            authPrefs.saveOpenCodeBinaryPath(openCodeBinPath.trim().ifBlank { authPrefs.getDefaultOpenCodeBinaryPath() })
            authPrefs.saveCodexBinaryPath(codexBinPath.trim().ifBlank { authPrefs.getDefaultCodexBinaryPath() })
            authPrefs.saveChrootBinariesSync(chrootBridgeBin, chrootAgyBin, chrootClaudeBin, chrootOpenCodeBin, chrootCodexBin)
        }
    }
}
