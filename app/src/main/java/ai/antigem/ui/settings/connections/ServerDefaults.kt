package ai.antigem.ui.settings.connections

import ai.antigem.BuildConfig
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.RemoteServerManager

/** One in-memory seed, loaded before accepting edits. Never save tokens or keys in a Bundle. */
internal class ServerDefaults(private val authPrefs: AuthPreferences) {
    private fun custom(value: String, default: String) = value.trim().takeIf { it != default.trim() }.orEmpty()
    val securityToken = authPrefs.getSecurityTokenSync()
    val phoneChroot = BuildConfig.HAS_CHROOT && authPrefs.isChrootModeSync()
    val bridgeBinPath = custom(authPrefs.getAgyBridgeBinaryPathSync(), authPrefs.getDefaultBridgeBinaryPath())
    val agyBinPath = custom(authPrefs.getAgyBinaryPathSync(), authPrefs.getDefaultAgyBinaryPath())
    val claudeBinPath = custom(authPrefs.getClaudeBinaryPathSync(), authPrefs.getDefaultClaudeBinaryPath())
    val openCodeBinPath = custom(authPrefs.getOpenCodeBinaryPathSync(), authPrefs.getDefaultOpenCodeBinaryPath())
    val codexBinPath = custom(authPrefs.getCodexBinaryPathSync(), authPrefs.getDefaultCodexBinaryPath())
    val chrootBridgeBin = authPrefs.getChrootBridgeBinSync()
    val chrootAgyBin = authPrefs.getChrootAgyBinSync()
    val chrootClaudeBin = authPrefs.getChrootClaudeBinSync()
    val chrootOpenCodeBin = authPrefs.getChrootOpenCodeBinSync()
    val chrootCodexBin = authPrefs.getChrootCodexBinSync()
    val remoteBridgeBin = custom(authPrefs.getRemoteBridgeBinSync(), RemoteServerManager.defaultBridgeBin(authPrefs.getRemoteInstallDirSync()))
    val remoteAgyBin = custom(authPrefs.getRemoteAgyBinSync(), RemoteServerManager.DEFAULT_AGY_BIN)
    val remoteClaudeBin = custom(authPrefs.getRemoteClaudeBinSync(), RemoteServerManager.DEFAULT_CLAUDE_BIN)
    val remoteOpenCodeBin = custom(authPrefs.getRemoteOpenCodeBinSync(), RemoteServerManager.DEFAULT_OPENCODE_BIN)
    val remoteCodexBin = custom(authPrefs.getRemoteCodexBinSync(), RemoteServerManager.DEFAULT_CODEX_BIN)
    val remoteInstallDir = authPrefs.getRemoteInstallDirSync()
    val listen = authPrefs.getRemoteListenSync()
    val edge = authPrefs.getEdgeHeaderSync()
    val profiles = authPrefs.listProfiles(true) + authPrefs.listProfiles(false)
    val forwards = authPrefs.getPortForwardsSync()
}
