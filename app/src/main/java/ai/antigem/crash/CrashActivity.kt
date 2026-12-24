package ai.antigem.crash

import ai.antigem.SafeComponentActivity
import ai.antigem.R
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.SettingsCardRow
import ai.antigem.ui.settings.components.SettingsGap
import ai.antigem.ui.settings.components.SettingsRule
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shown (in the `:crash` process) after the app crashed: an interactive cat, the error, and buttons to report
 * it as a GitHub issue, copy or share the report, or restart the app. The report comes from [CrashHandler].
 */
class CrashActivity : SafeComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // scrubbed before it is shown: what the user sees is exactly what a report, copy or share sends
        val report = runCatching { CrashHandler.reportFile(this).readText() }.getOrNull()
            ?.takeIf { it.isNotBlank() }?.let { CrashReportScrubber.scrub(this, it) } ?: L.crash.activity.noCrashReportWasSaved
        // The error line (like "java.lang.OutOfMemoryError: …") is the first line after the header block.
        val errorLine = report.substringAfter("\n\n", report).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        val summary = ForegroundServiceCrash.summary(errorLine) ?: errorLine
        setContent {
            ai.antigem.i18n.ProvideAppLanguageDirection {
                val dark = isSystemInDarkTheme()
                // The crash process skips normal startup. Keep the palette independent of saved themes and fonts.
                val scheme = if (dark) darkColorScheme(
                    surface = Color(0xFF101010), surfaceContainer = Color(0xFF1B1B1B),
                    primary = Color(0xFF9DC4FF), onPrimary = Color(0xFF003063)
                ) else lightColorScheme(
                    surface = Color(0xFFF3F4F6), surfaceContainer = Color.White,
                    primary = Color(0xFF1264D5), onPrimary = Color.White
                )
                MaterialTheme(colorScheme = scheme) {
                    Surface(modifier = Modifier.fillMaxSize(), color = scheme.surface) {
                        CrashScreen(
                            errorLine = summary,
                            report = report,
                            onReport = { reportOnGitHub(report, summary.replace('\n', ' ')) },
                            onJoinDiscord = {
                                runCatching {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.discord_invite_url))))
                                }.onFailure { toast(L.settings.dialog.pageUnavailable) }
                            },
                            onCopy = { if (copy(report)) toast(L.crash.activity.reportCopied) },
                            onShare = { share(report) },
                            onRestart = { restartApp() },
                            onClose = { finishAndRemoveTask() }
                        )
                    }
                }
            }
        }
    }

    /** Copies the full report and opens a new GitHub issue with it filled in (cut to fit the link if it is long). */
    private fun reportOnGitHub(report: String, errorLine: String) {
        copy(report)
        val title = L.crash.activity.crashTitle(errorLine.ifBlank { L.crash.activity.theAppCrashed }.take(120))
        fun body(text: String, cut: Boolean) = buildString {
            appendLine("**What were you doing when it crashed?**")
            appendLine()
            appendLine("<!-- for example: typing a message in a chat -->")
            appendLine()
            appendLine("**Crash report**")
            appendLine()
            appendLine("```")
            appendLine(text)
            appendLine("```")
            if (cut) {
                appendLine()
                appendLine(L.crash.activity.theReportWasCutToFit)
            }
        }
        fun url(body: String) = "$ISSUES_URL?title=${Uri.encode(title)}&body=${Uri.encode(body)}"
        // Browsers and GitHub refuse very long links: drop lines from the end until it fits.
        var lines = report.lines()
        var link = url(body(report, cut = false))
        while (link.length > MAX_URL_CHARS && lines.size > 10) {
            lines = lines.dropLast(maxOf(1, lines.size / 10))
            link = url(body(lines.joinToString("\n") + "\n…", cut = true))
        }
        val opened = runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        toast(if (opened) L.crash.activity.reportCopiedTooPasteItIn else L.crash.activity.noBrowserFoundTheReportIs)
    }

    private fun copy(text: String): Boolean =
        ai.antigem.data.clipboard.SafeClipboard.copy(this, "AntiGem crash report", text)

    private fun share(text: String) {
        runCatching {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, "AntiGem crash report")
                        .putExtra(Intent.EXTRA_TEXT, text),
                    L.crash.activity.shareCrashReport
                )
            )
        }.onFailure { toast(L.crash.activity.nothingToShareWith) }
    }

    private fun restartApp() {
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        }
        finishAndRemoveTask()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    private companion object {
        const val ISSUES_URL = "https://github.com/antigem/antigem/issues/new"
        const val MAX_URL_CHARS = 7500
    }
}

@Composable
private fun CrashScreen(
    errorLine: String,
    report: String,
    onReport: () -> Unit,
    onJoinDiscord: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRestart: () -> Unit,
    onClose: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(SettingsGap)
        ) {
            SettingsCardRow(color = colors.surfaceContainer) {
                Box(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CrashBuddy(Modifier.size(width = 216.dp, height = 176.dp).drawWithCache {
                            val warm = Color(0xFFFFAF75)
                            val glow = Brush.radialGradient(
                                listOf(warm.copy(alpha = .32f), warm.copy(alpha = 0f)),
                                radius = (size.minDimension * .5f).coerceAtLeast(1f)
                            )
                            onDrawBehind { drawRect(glow) }
                        })
                        Text(L.crash.buddy.tapOrPetToCheerUp, fontSize = 12.sp, lineHeight = 16.sp,
                            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
                        Text(
                            L.crash.activity.oopsAntigemTrippedOverSomething,
                            Modifier.padding(top = 12.dp).semantics { heading() },
                            fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(L.crash.activity.anErrorHappenedAndTheApp, Modifier.padding(vertical = 10.dp),
                            fontSize = 13.5.sp, lineHeight = 19.sp, color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center)
                        Button(onClick = onRestart, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            ButtonIcon(Icons.Outlined.Refresh)
                            Text(L.crash.activity.restartApp)
                        }
                    }
                    IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                        Icon(Icons.Outlined.Close, L.common.close, tint = colors.onSurfaceVariant)
                    }
                }
            }
            CrashReportCard(errorLine, report, onReport, onJoinDiscord, onCopy, onShare)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CrashReportCard(
    errorLine: String, report: String, onReport: () -> Unit, onJoinDiscord: () -> Unit,
    onCopy: () -> Unit, onShare: () -> Unit
) {
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val strings = L.crash.activity
    SettingsCardRow(color = colors.surfaceContainer) {
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = { showDetails = !showDetails })
            .padding(horizontal = 16.dp, vertical = 14.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.BugReport, null, Modifier.size(24.dp), tint = colors.error)
                    Text(strings.crashReport, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (showDetails) strings.hideDetails else strings.showDetails,
                        Modifier.weight(1f, fill = false), fontSize = 12.sp, lineHeight = 16.sp, color = colors.primary)
                    Icon(if (showDetails) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        null, tint = colors.primary)
                }
            }
            if (errorLine.isNotBlank()) {
                Text(errorLine, Modifier.padding(top = 10.dp), fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp, maxLines = 4,
                    overflow = TextOverflow.Ellipsis, color = colors.onSurface)
            }
        }
        AnimatedVisibility(visible = showDetails) {
            Column {
                SettingsRule()
                SelectionContainer {
                    Text(
                        report,
                        Modifier.padding(16.dp).fillMaxWidth().heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()).horizontalScroll(rememberScrollState()),
                        fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, lineHeight = 16.sp,
                        letterSpacing = 0.sp, softWrap = false, color = colors.onSurfaceVariant
                    )
                }
            }
        }
        SettingsRule()
        Text(strings.theReportHasTheErrorThe, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            fontSize = 12.5.sp, lineHeight = 18.sp, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            TextButton(onClick = onCopy, modifier = Modifier.weight(1f)) {
                ButtonIcon(Icons.Outlined.ContentCopy)
                Text(L.common.copy)
            }
            TextButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                ButtonIcon(Icons.Outlined.Share)
                Text(L.common.share)
            }
        }
        SettingsRule()
        TextButton(onClick = onReport, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            ButtonIcon(Icons.Outlined.OpenInNew)
            Text(strings.reportOnGithub, textAlign = TextAlign.Center)
        }
        SettingsRule()
        TextButton(onClick = onJoinDiscord, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            ButtonIcon(Icons.Outlined.Forum)
            Text(strings.joinDiscord, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun ButtonIcon(icon: ImageVector) {
    Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(8.dp))
}
