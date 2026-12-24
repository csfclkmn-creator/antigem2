package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import ai.antigem.data.local.*
import ai.antigem.ui.components.rememberFilePickerLauncher
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.settings.home.DirectoryLinks
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

@Composable
internal fun UbuntuBackupLink(open: () -> Unit) {
    ConnectionColumn {
        ConnectionCard { Text(L.settings.systemPages.ubuntu) }
        DirectoryLinks(SettingsSection.UBUNTU_BACKUP to Icons.Outlined.Storage) { open() }
    }
}

@Composable
internal fun BackupUnavailable(open: () -> Unit) {
    ConnectionColumn {
        ConnectionCard { Text(L.settings.systemPages.localOnly) }
        DirectoryLinks(SettingsSection.SERVERS to Icons.Outlined.Dns) { open() }
    }
}

// The folder the Linux environment backup is saved in, when the user picked one
private const val BACKUP_PREFS = "backups"
private const val KEY_ENV_BACKUP_DIR = "env_backup_dir"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BackupsSubScreen(openSetup: () -> Unit, onStopServer: () -> Unit) {
    val context = LocalContext.current
    val systemConnectionState by ai.antigem.data.remote.AgyBridgeService.instance.systemConnectionState.collectAsState()
    val isAnyServerRunning = systemConnectionState !is ai.antigem.data.remote.SystemConnectionState.Offline

    var activeScriptExecution by remember { mutableStateOf<ScriptExecutionInfo?>(null) }
    var showServerRunningAlert by remember { mutableStateOf<String?>(null) }

    var showChatsBackupDialog by remember { mutableStateOf(false) }
    // Linux environment backup: asks whether SSH keys and sign-ins go in too (off unless the user ticks it)
    var showEnvBackupDialog by remember { mutableStateOf(false) }
    var envBackupIncludeSecrets by remember { mutableStateOf(false) }
    // where the Linux environment backup is saved: a folder of the phone's storage the user picked (remembered)
    val backupPrefs = remember { context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE) }
    var envBackupDir by remember { mutableStateOf(backupPrefs.getString(KEY_ENV_BACKUP_DIR, null) ?: StoragePaths.defaultBackupDir) }
    var envBackupDirError by remember { mutableStateOf<String?>(null) }
    val envBackupDirPicker = rememberFilePickerLauncher(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri == null) return@rememberFilePickerLauncher
        val path = StoragePaths.treeUriToPath(uri)
        if (path == null) {
            envBackupDirError = L.settings.dialog.pickAFolderOnThisPhones
        } else {
            envBackupDirError = null
            envBackupDir = path
            backupPrefs.edit().putString(KEY_ENV_BACKUP_DIR, path).apply()
        }
    }

    var showRestoreChatsDialog by remember { mutableStateOf(false) }

    var showProjectsBackupRestoreDialog by remember { mutableStateOf(false) }

    // Android 10 and older: the storage permission is asked for here; the action runs once it is granted
    var pendingStorageAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val legacyStoragePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val action = pendingStorageAction
        pendingStorageAction = null
        if (granted) action?.invoke()
        else Toast.makeText(context, L.settings.dialog.storagePermissionNeededToSaveTo, Toast.LENGTH_SHORT).show()
    }

    val requestStoragePermission: (() -> Unit) -> Unit = { onGranted: () -> Unit ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                Toast.makeText(context, L.settings.dialog.allowAllFilesAccessFor, Toast.LENGTH_LONG).show()
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                } catch (_: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    runCatching { context.startActivity(intent) }.onFailure {
                        Toast.makeText(context, L.settings.dialog.couldNotOpenSettingsMessage(it.message), Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                onGranted()
            }
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            onGranted()
        } else {
            pendingStorageAction = onGranted
            legacyStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    val t = L.settings.dialog
    fun stopped(action: String, proceed: () -> Unit) {
        if (ai.antigem.data.remote.AgyBridgeService.instance.systemConnectionState.value !is ai.antigem.data.remote.SystemConnectionState.Offline) {
            showServerRunningAlert = action
        } else proceed()
    }
    ConnectionColumn {
        if (isAnyServerRunning) ConnectionCard {
            Text(t.serverIsRunning, style = MaterialTheme.typography.titleMedium)
            Text(t.stopItBeforeBackingUpOr)
            TextButton(onClick = onStopServer, modifier = Modifier.searchableSetting(SettingsSection.BACKUPS,
                L.settings.dialog.stopServer)) { Text(t.stopServer) }
        }
        ConnectionCard {
            Text(t.linuxEnvironment, Modifier.searchableSetting(SettingsSection.BACKUPS, L.settings.dialog.linuxEnvironment), style = MaterialTheme.typography.titleMedium)
            Text(t.aFullPortableCopyOfThe)
            Text(envBackupDir, fontFamily = FontFamily.Monospace)
            TextButton(onClick = {
                stopped(t.backupRootfs) { envBackupDirError = null; envBackupIncludeSecrets = false; showEnvBackupDialog = true }
            }, modifier = Modifier.searchableSetting(SettingsSection.BACKUPS, L.settings.dialog.backUpEnvironment,
                hint = L.settings.dialog.installedPackagesBinariesAndYourHome, keywords = "linux rootfs packages zip save")) {
                Text(t.backUpEnvironment)
            }
        }
        ConnectionCard {
            Text(t.agentChats, Modifier.searchableSetting(SettingsSection.BACKUPS, L.settings.dialog.agentChats), style = MaterialTheme.typography.titleMedium)
            Text(t.chatsSettingsSkillsPluginsAndSign)
            Text(ai.antigem.data.local.ChatBackups.Agent.entries.joinToString { it.label })
            TextButton(onClick = { stopped(t.backupChats) { showChatsBackupDialog = true } },
                modifier = Modifier.searchableSetting(SettingsSection.BACKUPS, L.settings.dialog.backUpChats,
                    hint = L.settings.dialog.antigravityClaudeCodeCodexAndOpencode, keywords = "agent history export save zip")) { Text(t.backUpChats) }
            SettingsRule()
            TextButton(onClick = { stopped(t.restoreChats2) { showRestoreChatsDialog = true } },
                modifier = Modifier.searchableSetting(SettingsSection.BACKUPS, L.settings.dialog.restoreChats,
                    hint = L.settings.dialog.fromAChatsBackupZip, keywords = "agent history import zip")) { Text(t.restoreChats) }
        }
        ConnectionCard {
            Text(L.common.projects, Modifier.searchableSetting(SettingsSection.BACKUPS, L.common.projects), style = MaterialTheme.typography.titleMedium)
            Text(t.pickProjectsFromTheIdeAnd)
            TextButton(onClick = { showProjectsBackupRestoreDialog = true },
                modifier = Modifier.searchableSetting(SettingsSection.BACKUPS, L.settings.dialog.manageProjects,
                    hint = L.settings.dialog.backUpOrRestoreSelectedProjects, keywords = "ide agy workspace backup restore")) { Text(t.manageProjects) }
        }
        ConnectionCard { Text(t.backupsHoldTheLinuxEnvironment) }
        DirectoryLinks(SettingsSection.SERVERS to Icons.Outlined.Dns) { openSetup() }
    }

    // Explicit stop never starts a pending backup automatically.
    showServerRunningAlert?.let { actionName ->
        AlertDialog(
            onDismissRequest = { showServerRunningAlert = null },
            icon = { Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            title = { Text(L.settings.dialog.stopTheServerFirst, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    L.settings.dialog.theAgyIdeBridgeAndHub(actionName),
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onStopServer()
                        showServerRunningAlert = null
                        Toast.makeText(context, L.settings.dialog.stoppingServerPleaseReRunActionname(actionName), Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text(L.settings.dialog.stopServer, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerRunningAlert = null }) {
                    Text(L.common.cancel)
                }
            }
        )
    }

    // Chats backup: which agents, optional password
    if (showChatsBackupDialog) {
        ChatsBackupDialog(
            onDismiss = { showChatsBackupDialog = false },
            onStart = { executionInfo ->
                requestStoragePermission {
                    stopped(t.backupChats) {
                        showChatsBackupDialog = false
                        activeScriptExecution = executionInfo
                    }
                }
            }
        )
    }

    if (showEnvBackupDialog) {
        AlertDialog(
            onDismissRequest = { showEnvBackupDialog = false },
            icon = { Icon(Icons.Outlined.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            title = { Text(L.settings.dialog.backUpEnvironment, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = L.settings.dialog.savesTheLinuxSystemAndYour2,
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
                    )
                    // what it holds and what it doesn't: people expect "backup" to mean the whole app
                    BackupNote(L.settings.dialog.thisSavesOnlyTheLinuxSide, icon = Icons.Outlined.Info)
                    // the folder it is saved in: any folder of the phone's storage or SD card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
                            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(L.settings.dialog.saveTo, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                            Text(
                                StoragePaths.shortPath(envBackupDir),
                                fontSize = 12.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        TextButton(onClick = { envBackupDirPicker.launch(StoragePaths.initialUri(envBackupDir)) }) {
                            Text(L.common.change, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    envBackupDirError?.let { Text(it, fontSize = 12.sp, color = ai.antigem.theme.AppColors.danger) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { envBackupIncludeSecrets = !envBackupIncludeSecrets }
                            .semantics { role = Role.Checkbox; toggleableState = ToggleableState(envBackupIncludeSecrets) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = envBackupIncludeSecrets, onCheckedChange = { envBackupIncludeSecrets = it }, modifier = Modifier.mergedIntoRow())
                        Column(modifier = Modifier.weight(1f)) {
                            Text(L.settings.dialog.includeSshKeysAndSignIns, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                L.settings.dialog.sshKeysAgentAndGithubLogins,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                            )
                        }
                    }
                    if (envBackupIncludeSecrets) {
                        BackupNote(L.settings.dialog.neverShareThisBackupWithAnyone)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val includeSecrets = envBackupIncludeSecrets
                        val folder = envBackupDir.trimEnd('/') + "/"
                        requestStoragePermission {
                            stopped(t.backupRootfs) {
                                showEnvBackupDialog = false
                                envBackupDirError = null
                                activeScriptExecution = ScriptExecutionInfo(
                                    title = L.settings.dialog.rootfsSystemPackager,
                                    scriptName = "backup_bootstrap",
                                    args = (if (includeSecrets) listOf("--include-secrets") else emptyList()) + folder
                                )
                            }
                        }
                    },
                    enabled = envBackupDirError == null,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                ) {
                    Text(L.settings.dialog.startBackup, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEnvBackupDialog = false }) { Text(L.common.cancel) }
            }
        )
    }

    // Chats restore: the backup file, which of its agents, its password
    if (showRestoreChatsDialog) {
        ChatsRestoreDialog(
            onDismiss = { showRestoreChatsDialog = false },
            canStart = { !isAnyServerRunning },
            onBlocked = { showServerRunningAlert = t.restoreChats2 },
            onStart = { executionInfo ->
                showRestoreChatsDialog = false
                activeScriptExecution = executionInfo
            }
        )
    }

    // Live script execution
    activeScriptExecution?.let { executionInfo ->
        ScriptExecutionDialog(
            info = executionInfo,
            onDismiss = { activeScriptExecution = null }
        )
    }

    // Projects backup and restore
    if (showProjectsBackupRestoreDialog) {
        ProjectsBackupRestoreDialog(
            onDismiss = { showProjectsBackupRestoreDialog = false },
            onRequestStoragePermission = requestStoragePermission,
            onExecuteScript = { executionInfo ->
                activeScriptExecution = executionInfo
            }
        )
    }
}
/** Small neutral note row (icon + text): the "keep this file private" hint (lock) or what a backup leaves out (info). */
@Composable
internal fun BackupNote(text: String, icon: ImageVector = Icons.Outlined.Lock) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ai.antigem.theme.AppColors.warning,
            modifier = Modifier.size(15.dp).padding(top = 1.dp)
        )
        Text(
            text = text,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
        )
    }
}
