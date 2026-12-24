package ai.antigem.ui.files

import ai.antigem.data.files.AntiGemDocumentsProvider
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.chroot.ChrootManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import ai.antigem.ui.settings.SettingsSection
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.search.searchTarget
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.toggleRowSemantics

/**
 * Settings → Files in other apps: AntiGem's home and the Ubuntu chroot's home in Android's file picker
 * (see [AntiGemDocumentsProvider]).
 */
@Composable
fun FilePickerSettingsCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AntiGemDocumentsProvider.isEnabled(context)) }
    var chrootShown by remember { mutableStateOf(AntiGemDocumentsProvider.isChrootShown(context)) }
    var hiddenShown by remember { mutableStateOf(AntiGemDocumentsProvider.isHiddenShown(context)) }
    remember { runCatching { ChrootManager.init(context) } }
    val installs by ChrootManager.installs.collectAsState()
    val activePath by ChrootManager.activePath.collectAsState()
    // the normal build can't run the chroot (nor its bridge, which serves these files): not shown there
    val chroot = remember(installs, activePath) {
        if (ai.antigem.BuildConfig.HAS_CHROOT) installs.firstOrNull { it.path == activePath } else null
    }
    val homeDir = remember { LocalEnvironmentManager.getHomeDir(context) }
    var homeReady by remember { mutableStateOf(homeDir.isDirectory) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        homeReady = homeDir.isDirectory
        enabled = AntiGemDocumentsProvider.isEnabled(context)
        hiddenShown = AntiGemDocumentsProvider.isHiddenShown(context)
        chrootShown = AntiGemDocumentsProvider.isChrootShown(context)
    }

    fun open(rootId: String, documentId: String) {
        if (!AntiGemDocumentsProvider.openInFilesApp(context, rootId, documentId)) {
            Toast.makeText(
                context,
                L.files.filePickerSettings.thisPhoneHasNoFilesApp,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val roots = buildList {
            if (enabled && homeReady) add(L.files.filePickerSettings.antigemHome)
            if (enabled && chrootShown && chroot != null) add(L.common.ubuntuChroot)
            if (isEmpty()) add(L.settings.systemPages.noRoots)
            else if (hiddenShown) add(L.settings.systemPages.sampleHidden)
        }
        SettingsPreview(description = roots.joinToString()) {
            roots.forEach { name ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.FolderShared, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(name)
                }
            }
        }
        Section(Icons.Outlined.FolderShared, L.files.filePickerSettings.systemFilePicker) {
            Hint(
                L.files.filePickerSettings.otherAppsCanOpenAndSave
            )
            Spacer(Modifier.height(4.dp))
            SearchableSetting(SettingsSection.FILE_PICKER, L.files.filePickerSettings.showAntigemInTheFilePicker, keywords = "documents provider other apps saf") {
                SwitchLine(L.files.filePickerSettings.showAntigemInTheFilePicker, null, enabled) {
                    enabled = it
                    AntiGemDocumentsProvider.setEnabled(context, it)
                }
            }
            SettingsRule()
            SearchableSetting(SettingsSection.FILE_PICKER, L.files.filePickerSettings.showHiddenFolders, hint = L.files.filePickerSettings.sshClaudeBashrcAndOtherDot, keywords = "dotfiles dot files") {
                SwitchLine(L.files.filePickerSettings.showHiddenFolders, L.files.filePickerSettings.sshClaudeBashrcAndOtherDot, hiddenShown && enabled, enabled = enabled) {
                    hiddenShown = it
                    AntiGemDocumentsProvider.setHiddenShown(context, it)
                }
            }
        }

        SearchableSetting(SettingsSection.FILE_PICKER, L.files.filePickerSettings.antigemHome, hint = L.files.filePickerSettings.theHomeFolderOfAntigemsOwn, keywords = "folder files open") {
            Section(Icons.Outlined.Home, L.files.filePickerSettings.antigemHome) {
                Hint(L.files.filePickerSettings.theHomeFolderOfAntigemsOwn)
                Spacer(Modifier.height(6.dp))
                PathText(homeDir.absolutePath)
                if (!homeReady) {
                    Spacer(Modifier.height(6.dp))
                    Text(L.files.filePickerSettings.notSetUpYetItShows, Modifier.padding(horizontal = 16.dp), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { open(AntiGemDocumentsProvider.ROOT_HOME, "${AntiGemDocumentsProvider.ROOT_HOME}:") },
                    enabled = enabled && homeReady,
                    modifier = Modifier.padding(horizontal = 16.dp).searchableSetting(SettingsSection.FILE_PICKER, L.files.filePickerSettings.openInFiles)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L.files.filePickerSettings.openInFiles)
                }
            }
        }

        if (chroot != null) {
            val home = AntiGemDocumentsProvider.chrootHome(chroot.user.ifBlank { "ubuntu" })
            Section(Icons.Outlined.Terminal, L.common.ubuntuChroot) {
                Hint(L.settings.systemPages.ubuntuFiles)
                Spacer(Modifier.height(6.dp))
                PathText(home)
                Spacer(Modifier.height(4.dp))
                SearchableSetting(SettingsSection.FILE_PICKER, L.files.filePickerSettings.showUbuntusHome, hint = L.files.filePickerSettings.asAntigemUbuntuInThePicker, keywords = "chroot folder") {
                    SwitchLine(L.files.filePickerSettings.showUbuntusHome, L.files.filePickerSettings.asAntigemUbuntuInThePicker, chrootShown && enabled, enabled = enabled) {
                        chrootShown = it
                        AntiGemDocumentsProvider.setChrootShown(context, it)
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(
                    onClick = { open(AntiGemDocumentsProvider.ROOT_CHROOT, "${AntiGemDocumentsProvider.ROOT_CHROOT}:$home") },
                    enabled = enabled && chrootShown,
                    modifier = Modifier.padding(horizontal = 16.dp).searchableSetting(SettingsSection.FILE_PICKER, L.settings.systemPages.openUbuntu)
                ) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L.settings.systemPages.openUbuntu)
                }
            }
        } else {
            Column(Modifier.searchTarget(SettingsSection.FILE_PICKER, L.files.filePickerSettings.showUbuntusHome, keywords = "chroot folder")) {
                SettingsCardRow {
                    SettingsSwitch(L.files.filePickerSettings.showUbuntusHome, false, {}, enabled = false,
                        hint = if (ai.antigem.BuildConfig.HAS_CHROOT) L.settings.systemPages.unavailableRoot else L.settings.dialog.pageUnavailable)
                    TextButton(onClick = {}, enabled = false, modifier = Modifier.padding(horizontal = 16.dp)
                        .searchTarget(SettingsSection.FILE_PICKER, L.settings.systemPages.openUbuntu)) { Text(L.settings.systemPages.openUbuntu) }
                }
            }
        }

        Section(Icons.Outlined.Info, L.files.filePickerSettings.whereToFindIt) {
            Hint(
                L.files.filePickerSettings.inAnyAppTapOpenAttach
            )
        }
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, content: @Composable () -> Unit) {
    SettingsCardRow {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(16.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        content()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.padding(horizontal = 16.dp), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
}

@Composable
private fun PathText(path: String) {
    Text(path, Modifier.padding(horizontal = 16.dp), fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
}

@Composable
private fun SwitchLine(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    SettingsSwitch(title, checked, onChange, enabled, subtitle)
}
