package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.search.searchTarget
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ai.antigem.data.admin.AntiGemDeviceAdminReceiver
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.delay
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.navigation.SettingsAvailability
import ai.antigem.ui.settings.SettingsSection.*

@Composable
internal fun DataRecovery(access: SettingsAvailability, open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    val termux = ai.antigem.data.local.LocalEnvironmentManager.isTermuxInstalled(context)
    var analyzer by remember { mutableStateOf(false) }
    val links = buildList {
        if (access.allows(BACKUPS) && termux) add(BACKUPS to Icons.Outlined.Inventory2)
        if (access.allows(UBUNTU_BACKUP)) add(UBUNTU_BACKUP to Icons.Outlined.Storage)
        add(PROJECT_CHECKPOINTS to Icons.Outlined.History)
        add(FILE_PICKER to Icons.Outlined.FolderShared)
        add(DATA_PROTECTION to Icons.Outlined.Security)
    }
    ConnectionColumn {
        DirectoryLinks(*links.toTypedArray(), open = open)
        SearchableSetting(SettingsSection.DATA_RECOVERY, L.storage.title, hint = L.storage.local,
            keywords = "disk space large files videos sd card cleanup recycle bin termux") {
            SettingsRowGroup(listOf(SettingsRowItem(Icons.Outlined.DataUsage, MaterialTheme.colorScheme.onSurface,
                L.storage.title) { analyzer = true }))
        }
        StorageAction()
        if (access.allows(APP_RESET) && termux) {
            DirectoryLinks(APP_RESET to Icons.Outlined.DeleteOutline, open = open)
        }
    }
    if (analyzer) ai.antigem.ui.files.StorageAnalyzer { analyzer = false }
}

@Composable
private fun StorageAction() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ManageSpaceActivity.isShieldEnabled(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { enabled = ManageSpaceActivity.isShieldEnabled(context) }
    ConnectionCard {
        TextButton(onClick = {
            runCatching { context.startActivity(Intent(context, ManageSpaceActivity::class.java)) }
                .onFailure { Toast.makeText(context, L.settings.dialog.couldNotOpenSpaceManagerMessage(it.message), Toast.LENGTH_LONG).show() }
        }, enabled = enabled, modifier = Modifier.searchableSetting(SettingsSection.DATA_RECOVERY,
            L.settings.systemPages.storage, keywords = "cache footprint disk space")) { Text(L.settings.systemPages.storage) }
        if (!enabled) Text(L.settings.systemPages.shieldRequired)
    }
}

@Composable
internal fun DataProtectionSubScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isAdminActive by remember { mutableStateOf(AntiGemDeviceAdminReceiver.isAdminActive(context)) }
    var isShieldEnabled by remember { mutableStateOf(ManageSpaceActivity.isShieldEnabled(context)) }
    var showDeactivateAdminDialog by remember { mutableStateOf(false) }

    val adminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        isAdminActive = AntiGemDeviceAdminReceiver.isAdminActive(context)
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                isAdminActive = AntiGemDeviceAdminReceiver.isAdminActive(context)
                isShieldEnabled = ManageSpaceActivity.isShieldEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val t = L.settings.dialog
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, t.couldNotOpenSettingsMessage(it.message), Toast.LENGTH_LONG).show()
        }
    }
    ConnectionColumn {
        ConnectionCard {
            val alternate = if (isAdminActive) t.activateUninstallProtection else t.deactivateUninstallProtection
            Text(t.accidentalUninstallProtection, Modifier.searchTarget(SettingsSection.DATA_PROTECTION, alternate).searchableSetting(SettingsSection.DATA_PROTECTION,
                L.settings.dialog.accidentalUninstallProtection, keywords = "device admin remove app lock"), style = MaterialTheme.typography.titleMedium)
            Text(if (isAdminActive) t.statusProtectedDeviceAdminActive else t.statusInactiveOptional)
            Text(t.whyEnableThisAntigemHostsA)
            if (isAdminActive) {
                TextButton(onClick = { showDeactivateAdminDialog = true }, modifier = Modifier.searchableSetting(
                    SettingsSection.DATA_PROTECTION, L.settings.dialog.deactivateUninstallProtection)) { Text(t.deactivateUninstallProtection) }
            } else {
                TextButton(onClick = {
                    runCatching { adminLauncher.launch(AntiGemDeviceAdminReceiver.createActivationIntent(context)) }
                        .onFailure { open(AntiGemDeviceAdminReceiver.createDeviceAdminSettingsIntent()) }
                }, modifier = Modifier.searchableSetting(SettingsSection.DATA_PROTECTION,
                    L.settings.dialog.activateUninstallProtection)) { Text(t.activateUninstallProtection) }
            }
            if (android.os.Build.VERSION.SDK_INT >= 33 && !isAdminActive) Text(t.sideloadedAppTipAndroid13If)
            TextButton(onClick = { open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) },
                modifier = Modifier.searchableSetting(SettingsSection.DATA_PROTECTION, L.settings.dialog.openAppInfo)) { Text(t.openAppInfo) }
            TextButton(onClick = { open(AntiGemDeviceAdminReceiver.createDeviceAdminSettingsIntent()) },
                modifier = Modifier.searchableSetting(SettingsSection.DATA_PROTECTION, L.settings.dialog.openSystemDeviceAdminAppsList)) {
                Text(t.openSystemDeviceAdminAppsList)
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.DATA_PROTECTION, L.settings.dialog.appInfoClearDataShield,
                hint = L.settings.dialog.replacesClearDataWithTheSpace, keywords = "wipe storage manage space") {
                SettingsSwitch(t.appInfoClearDataShield, isShieldEnabled, {
                    ManageSpaceActivity.setShieldEnabled(context, it)
                    isShieldEnabled = ManageSpaceActivity.isShieldEnabled(context)
                }, hint = t.whenEnabledDefaultTappingClearData)
            }
            TextButton(onClick = { open(Intent(context, ManageSpaceActivity::class.java)) }, enabled = isShieldEnabled,
                modifier = Modifier.padding(horizontal = 16.dp).searchableSetting(SettingsSection.DATA_PROTECTION,
                    L.settings.dialog.openSpaceManagerPreview)) { Text(t.openSpaceManagerPreview) }
        }
    }

    if (showDeactivateAdminDialog) {
        AlertDialog(
            onDismissRequest = { showDeactivateAdminDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(L.settings.dialog.disableUninstallProtection) },
            text = {
                Text(
                    L.settings.dialog.thisWillRemoveAntigemsDeviceAdmin,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeactivateAdminDialog = false
                        AntiGemDeviceAdminReceiver.deactivateAdmin(context)
                        scope.launch {
                            delay(300)
                            isAdminActive = AntiGemDeviceAdminReceiver.isAdminActive(context)
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(L.settings.dialog.deactivate)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeactivateAdminDialog = false }) {
                    Text(L.common.cancel)
                }
            }
        )
    }
}

