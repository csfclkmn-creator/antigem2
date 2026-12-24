package ai.antigem.ui.settings.chroot

import ai.antigem.data.updater.AppUpdateManager
import androidx.compose.material3.MaterialTheme
import ai.antigem.theme.AppColors
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import ai.antigem.i18n.L

internal sealed class ChrootBuildStep {
    object Idle : ChrootBuildStep()
    object Looking : ChrootBuildStep()
    data class Downloading(val progress: Float, val done: Long, val total: Long) : ChrootBuildStep()
    /** Downloaded; [opened] is false when Android first asked to allow installing apps from AntiGem. */
    data class Downloaded(val file: File, val opened: Boolean) : ChrootBuildStep()
    data class Failed(val message: String) : ChrootBuildStep()
}

internal class ChrootBuildDownload : androidx.lifecycle.ViewModel() {
    var step by mutableStateOf<ChrootBuildStep>(ChrootBuildStep.Idle)
    var pending by mutableStateOf<File?>(null)
}

private const val RELEASES_PAGE = "https://github.com/antigem/antigem/releases/latest"

/**
 * The normal build has no Linux bridge, which the Ubuntu chroot runs: instead of the chroot setup, this page downloads
 * the chroot build (AntiGem-v<version>-chroot.apk) and opens Android's installer for it. Same app and signing key, so
 * it installs over this one and keeps everything; its updates are chroot builds too.
 */
@Composable
fun ChrootBuildScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val download = androidx.lifecycle.viewmodel.compose.viewModel<ChrootBuildDownload>()
    val step = download.step
    val manager = remember(context) { AppUpdateManager(context) }
    val busy = step is ChrootBuildStep.Looking || step is ChrootBuildStep.Downloading

    fun install(file: File) {
        download.step = ChrootBuildStep.Downloaded(file, opened = manager.installApk(file))
    }

    fun start() {
        if (busy) return
        val client = AppUpdateManager(context.applicationContext)
        download.viewModelScope.launch {
            download.step = ChrootBuildStep.Looking
            val url = client.findChrootBuild().getOrElse {
                download.step = ChrootBuildStep.Failed(it.message ?: L.settings.chrootBuild.couldNotReachGithub)
                return@launch
            }
            download.step = ChrootBuildStep.Downloading(0f, 0L, 0L)
            val file = client.downloadApk(url) { progress, done, total ->
                download.step = ChrootBuildStep.Downloading(progress, done, total)
            }.getOrElse {
                download.step = ChrootBuildStep.Failed(L.settings.chrootBuild.theDownloadFailedValue(it.message ?: L.settings.chrootBuild.networkError))
                return@launch
            }
            download.step = ChrootBuildStep.Downloaded(file, opened = false)
            download.pending = file
        }
    }

    LaunchedEffect(download.pending) {
        download.pending?.let { file ->
            download.pending = null
            install(file)
        }
    }
    // a download in progress is not left by Back (it would stop it)
    BackHandler { if (!busy) onClose() }

    Column(Modifier.fillMaxSize()) {
        // header, like the chroot setup page
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (!busy) onClose() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, L.common.back, tint = MaterialTheme.colorScheme.onSurface) }
            Column(Modifier.weight(1f)) {
                Text(L.common.ubuntuChrootRoot, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Text(L.settings.chrootBuild.needsTheChrootBuildOfAntigem, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = AppColors.border.copy(alpha = 0.5f))

        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = chrootColumnSpacing
        ) {
            ChrootSection(L.settings.chrootBuild.theChrootBuild, L.settings.chrootBuild.thisIsTheNormalBuildOf, Icons.Outlined.Storage, AppColors.success) {
                Text(
                    L.settings.chrootBuild.onARootedPhoneAgentsCan,
                    fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                ChrootNote(L.settings.chrootBuild.theSameAppWithTheSame)
                ChrootNote(L.settings.chrootBuild.itsUpdatesAreChrootBuildsToo)
                ChrootNote(L.settings.chrootBuild.settingUpTheChrootAfterwardsNeeds)
            }

            if (step !is ChrootBuildStep.Idle) ai.antigem.ui.settings.connections.ConnectionCard {
            when (val s = step) {
                ChrootBuildStep.Idle -> Unit
                ChrootBuildStep.Looking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(L.settings.chrootBuild.lookingForTheChrootBuildOn, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                is ChrootBuildStep.Downloading -> Column {
                    Text(
                        if (s.total > 0) L.settings.chrootBuild.downloadingTheChrootBuildMbOf(mb(s.done), mb(s.total)) else L.settings.chrootBuild.downloadingTheChrootBuildMb(mb(s.done)),
                        fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { s.progress },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                is ChrootBuildStep.Downloaded -> ChrootNote(
                    if (s.opened) L.settings.chrootBuild.downloadedConfirmTheUpdateInAndroids
                    else L.settings.chrootBuild.downloadedAllowAntigemToInstallApps,
                    if (s.opened) AppColors.success else AppColors.warning
                )
                is ChrootBuildStep.Failed -> ChrootNote(s.message, MaterialTheme.colorScheme.error)
            }
            }
        }

        // actions
        HorizontalDivider(color = AppColors.border.copy(alpha = 0.5f))
        Column(Modifier.fillMaxWidth().padding(16.dp)) { ai.antigem.ui.settings.connections.ConnectionCard {
            val s = step
            Button(
                onClick = { if (s is ChrootBuildStep.Downloaded) install(s.file) else start() },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(
                    when (s) {
                        is ChrootBuildStep.Downloaded -> L.common.install
                        is ChrootBuildStep.Failed -> L.common.tryAgain
                        else -> L.settings.chrootBuild.downloadAndInstallTheChrootBuild
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
            OutlinedButton(
                onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_PAGE)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { download.step = ChrootBuildStep.Failed(L.settings.connections.urlError) } },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp)
            ) { Text(L.settings.chrootBuild.openTheReleasesPageAntigemV) }
        } }
    }
}

private fun mb(bytes: Long): String = L.settings.connections.sizeMb(String.format(Locale.getDefault(), "%.1f", bytes / 1_048_576.0))
