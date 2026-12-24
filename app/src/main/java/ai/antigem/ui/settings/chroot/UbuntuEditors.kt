package ai.antigem.ui.settings.chroot

import ai.antigem.data.local.chroot.ChrootConfig
import ai.antigem.data.local.chroot.ChrootDnsMode
import ai.antigem.data.local.chroot.ChrootInstall
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.local.chroot.ChrootNsMode
import ai.antigem.data.local.chroot.ChrootPackageBundle
import ai.antigem.data.local.chroot.ChrootScripts
import ai.antigem.theme.AppColors
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.i18n.L
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.connections.*
import ai.antigem.ui.settings.LocalSettingsPresented
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting

@Composable
internal fun ChrootConfigSection(section: SettingsSection, install: ChrootInstall, conf: ChrootConfig, enabled: Boolean, onSave: (ChrootConfig) -> Unit) {
    val context = LocalContext.current
    var sdcard by rememberSaveable(conf) { mutableStateOf(conf.mountSdcard) }
    var sdcardRo by rememberSaveable(conf) { mutableStateOf(conf.sdcardReadOnly) }
    var storage by rememberSaveable(conf) { mutableStateOf(conf.mountStorage) }
    var dnsAuto by rememberSaveable(conf) { mutableStateOf(conf.dnsMode == ChrootDnsMode.AUTO) }
    var dns by rememberSaveable(conf) { mutableStateOf(conf.customDns.joinToString(", ").ifBlank { "1.1.1.1, 8.8.8.8" }) }
    var shm by rememberSaveable(conf) { mutableStateOf(conf.shmMb.toString()) }
    var ns by rememberSaveable(conf) { mutableStateOf(conf.nsMode) }
    var binds by rememberSaveable(conf, stateSaver = FolderSaver) { mutableStateOf(conf.binds) }
    val inApp = ChrootManager.isInAppStorage(context, install.path)
    ai.antigem.ui.settings.search.searchDependency(!sdcard, "settings.chrootSettingsScreens.phoneStorageAtSdcard", L.settings.chrootSettingsScreens.phoneStorageAtSdcard) {
        it == "settings.chrootSettingsScreens.readOnlySdcard" || it == "settings.chrootSettingsScreens.usbDrivesAndSdCardsStorage"
    }
    ai.antigem.ui.settings.search.searchDependency(dnsAuto, "settings.chrootSettingsScreens.automaticDns", L.settings.chrootSettingsScreens.automaticDns) {
        it == "settings.chrootSettingsScreens.dnsServers"
    }
    val dnsList = dns.split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }

    ChrootSection(L.common.settings, L.settings.connections.config,
        Icons.Outlined.Settings, MaterialTheme.colorScheme.primary) {
        if (section == UBUNTU_STORAGE) {
        SearchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.phoneStorageAtSdcard, keywords = "internal files mount android") {
            ChrootSwitchRow(L.settings.chrootSettingsScreens.phoneStorageAtSdcard, null, sdcard) { sdcard = it }
        }
        if (sdcard) SearchableSetting(
            SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.readOnlySdcard, hint = L.settings.chrootSettingsScreens.programsInTheChrootCannotChange,
            keywords = "write protect storage"
        ) {
            ChrootSwitchRow(L.settings.chrootSettingsScreens.readOnlySdcard, L.settings.chrootSettingsScreens.programsInTheChrootCannotChange, sdcardRo) { sdcardRo = it }
        }
        if (sdcard) SearchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.usbDrivesAndSdCardsStorage, keywords = "otg external volume mount") {
            ChrootSwitchRow(L.settings.chrootSettingsScreens.usbDrivesAndSdCardsStorage,
                if (sdcardRo) L.settings.chrootSettingsScreens.offWithAReadOnlySdcard
                else L.settings.chrootSettingsScreens.everyVolumeAtStorageAlsoDrives,
                storage && !sdcardRo, enabled = !sdcardRo) { storage = it }
        }
        ChrootNote(L.settings.chrootSettingsScreens.usbDevicesForFastbootAdbSerial(install.user))
        ChrootFoldersEditor(user = install.user, binds = binds) { binds = it }
        } else {
        SearchableSetting(
            SettingsSection.UBUNTU_NETWORK, L.settings.chrootSettingsScreens.automaticDns, hint = L.settings.chrootSettingsScreens.thePhonesDnsServersAtEvery,
            keywords = "network resolver internet"
        ) {
            ChrootSwitchRow(L.settings.chrootSettingsScreens.automaticDns, L.settings.chrootSettingsScreens.thePhonesDnsServersAtEvery, dnsAuto) { dnsAuto = it }
        }
        if (!dnsAuto) OutlinedTextField(
            dns, { dns = it }, label = { Text(L.settings.chrootSettingsScreens.dnsServers) }, singleLine = true,
            modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_NETWORK, L.settings.chrootSettingsScreens.dnsServers, keywords = "custom resolver nameserver").fillMaxWidth()
        )
        OutlinedTextField(shm, { shm = it.filter(Char::isDigit).take(5) }, label = { Text(L.settings.connections.shm) }, singleLine = true,
            modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_NETWORK, L.settings.connections.shm).fillMaxWidth().padding(top = 6.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            L.settings.chrootSettingsScreens.mountNamespace, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_NETWORK, L.settings.chrootSettingsScreens.mountNamespace, keywords = "private global unshare")
        )
        ChrootRadioRow(ChrootNsMode.PRIVATE.label, L.settings.chrootSettingsScreens.mountsOnlyInsideTheChrootsOwn,
            ns == ChrootNsMode.PRIVATE) { ns = ChrootNsMode.PRIVATE }
        ChrootRadioRow(ChrootNsMode.GLOBAL.label, L.settings.chrootSettingsScreens.mountsVisibleToTheWholePhone,
            ns == ChrootNsMode.GLOBAL, enabled = !inApp) { ns = ChrootNsMode.GLOBAL }
        Spacer(Modifier.height(6.dp))
        }
        val valid = section == UBUNTU_STORAGE || ((dnsAuto || (dnsList.isNotEmpty() && dnsList.all { ChrootManager.isDnsServer(it) })) &&
            (shm.toIntOrNull() ?: 0) in 16..8192)
        if (!valid) ChrootNote(if ((shm.toIntOrNull() ?: 0) !in 16..8192) L.settings.connections.mountLimit else L.settings.chrootSetup.checkTheDnsServers, MaterialTheme.colorScheme.error)
        Button(
            onClick = {
                if (section == UBUNTU_STORAGE) onSave(conf.copy(
                    mountSdcard = sdcard, sdcardReadOnly = sdcardRo, mountStorage = storage, binds = binds
                )) else onSave(conf.copy(
                    nsMode = ns,
                    shmMb = shm.toIntOrNull()?.coerceIn(16, 8192) ?: conf.shmMb,
                    dnsMode = if (dnsAuto) ChrootDnsMode.AUTO else ChrootDnsMode.CUSTOM,
                    customDns = if (dnsAuto) conf.customDns else dnsList
                ))
            },
            enabled = enabled && valid, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            shape = RoundedCornerShape(10.dp), modifier = (if (section == UBUNTU_STORAGE) Modifier.searchableSetting(SettingsSection.UBUNTU_STORAGE, L.settings.chrootSettingsScreens.saveSettings)
                else Modifier.searchableSetting(SettingsSection.UBUNTU_NETWORK, L.settings.chrootSettingsScreens.saveSettings)).padding(top = 8.dp)
        ) { Text(L.settings.chrootSettingsScreens.saveSettings) }
        if (ns != conf.nsMode) ChrootNote(L.settings.chrootSettingsScreens.theNamespaceChangesAfterStopEverything, AppColors.warning)
        if (binds != conf.binds) ChrootNote(L.settings.chrootSettingsScreens.saveThenStopEverythingStartShared, AppColors.warning)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChrootPackagesSection(install: ChrootInstall) {
    val context = LocalContext.current
    var bundles by rememberSaveable(stateSaver = PackageSaver) { mutableStateOf(emptySet<ChrootPackageBundle>()) }
    var extra by rememberSaveable { mutableStateOf("") }
    val names = extra.split(Regex("[\\s,]+")).filter { it.isNotBlank() }
    SearchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.packages, keywords = "apt install software") {
        ChrootSection(L.settings.chrootSettingsScreens.packages, L.settings.connections.apt, Icons.Outlined.Inventory2, AppColors.success) {
            ChrootPackageBundle.entries.forEach { b ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleRowSemantics(b in bundles, { on -> bundles = if (on) bundles + b else bundles - b }, role = Role.Checkbox)) {
                    Checkbox(b in bundles, null,
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary), modifier = Modifier.mergedIntoRow())
                    Column(Modifier.weight(1f)) {
                        Text(b.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        Text(b.description, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            OutlinedTextField(extra, { extra = it }, label = { Text(L.settings.chrootSettingsScreens.packagesSpaceSeparated) }, modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.packagesSpaceSeparated).fillMaxWidth())
            val bad = names.filter { !ChrootScripts.isPackageName(it) }
            if (bad.isNotEmpty()) ChrootNote(L.settings.chrootSettingsScreens.notPackageNamesValue(bad.joinToString(" ")), MaterialTheme.colorScheme.error)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(
                    onClick = {
                        val pkgs = bundles.flatMap { it.packages } + names
                        val node = bundles.any { it.nodeJs }
                        ChrootManager.runTask(context, L.settings.chrootSettingsScreens.installingPackages) { log ->
                            ChrootManager.execAsRoot(context, install.path, ChrootScripts.packagesScript(pkgs, node, upgrade = false), log)
                        }
                        bundles = emptySet(); extra = ""
                    },
                    enabled = (bundles.isNotEmpty() || names.isNotEmpty()) && bad.isEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary), shape = RoundedCornerShape(10.dp)
                ) { Text(L.common.install) }
                OutlinedButton(onClick = {
                    ChrootManager.runTask(context, L.settings.chrootSettingsScreens.updatingUbuntu) { log ->
                        ChrootManager.execAsRoot(context, install.path, ChrootScripts.packagesScript(emptyList(), nodeJs = false, upgrade = true), log)
                    }
                }, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.updateUpgradeAll, keywords = "apt ubuntu packages newer")) { Text(L.settings.chrootSettingsScreens.updateUpgradeAll) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChrootUserSection(install: ChrootInstall) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    if (confirm && LocalSettingsPresented.current) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(L.settings.chrootSettingsScreens.sudoNoPassword) },
        text = { Text(L.settings.connections.confirmSudo(install.user, install.path)) },
        confirmButton = { TextButton(onClick = {
            confirm = false
            ChrootManager.runTask(context, L.settings.chrootSettingsScreens.sudoNoPassword) { log ->
                ChrootManager.execAsRoot(context, install.path, ChrootScripts.sudoScript(install.user, true), log)
            }
        }) { Text(L.settings.chrootSettingsScreens.sudoNoPassword) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(L.common.cancel) } }
    )
    ChrootSection(L.settings.chrootSettingsScreens.userUser(install.user), L.settings.connections.accountUid(android.os.Process.myUid()),
        Icons.Outlined.Person, AppColors.accentPink) {
        OutlinedTextField(password, { password = it.replace("\n", "") }, label = { Text(L.settings.chrootSettingsScreens.newPassword) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.newPassword).fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = {
                val p = password
                password = ""
                ChrootManager.runTask(context, L.settings.chrootSettingsScreens.changingThePassword) { log -> ChrootManager.execAsRoot(context, install.path, ChrootScripts.passwordScript(install.user, p), log) }
            }, enabled = password.isNotBlank(), shape = RoundedCornerShape(10.dp),
                modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.setPassword, keywords = "user login change")) { Text(L.settings.chrootSettingsScreens.setPassword) }
            OutlinedButton(onClick = {
                confirm = true
            }, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.sudoNoPassword, keywords = "root admin nopasswd")) { Text(L.settings.chrootSettingsScreens.sudoNoPassword) }
            OutlinedButton(onClick = {
                ChrootManager.runTask(context, L.settings.chrootSettingsScreens.sudoAskPassword) { log -> ChrootManager.execAsRoot(context, install.path, ChrootScripts.sudoScript(install.user, false), log) }
            }, shape = RoundedCornerShape(10.dp),
                modifier = Modifier.searchableSetting(SettingsSection.UBUNTU_PACKAGES, L.settings.chrootSettingsScreens.sudoAskPassword, keywords = "root admin secure")) { Text(L.settings.chrootSettingsScreens.sudoAskPassword) }
        }
        ChrootNote(L.settings.chrootSettingsScreens.sudoAskPasswordNeedsAPassword)
    }
}

