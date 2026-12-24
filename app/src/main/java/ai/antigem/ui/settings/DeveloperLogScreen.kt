package ai.antigem.ui.settings

import ai.antigem.data.debug.Troubleshoot
import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.*
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import ai.antigem.theme.AppColors
import ai.antigem.theme.ClaudeTerracotta
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The most lines kept (older ones drop off). */
private const val MAX_LINES = 3000
private val LEVELS = listOf('V', 'D', 'I', 'W', 'E')
// "12-07 10:00:00.123  1234  5678 I Tag: message" (logcat -v threadtime)
private val LEVEL_RE = Regex("""^\S+\s+\S+\s+\d+\s+\d+\s+([VDIWEFA])\s""")

private class LogLine(val text: String, val level: Char)

private fun levelRank(c: Char): Int = when (c) {
    'V' -> 0; 'D' -> 1; 'I' -> 2; 'W' -> 3; 'E', 'F', 'A' -> 4; else -> 2
}

/**
 * Developer options → App log: this app's own logcat (Android lets an app read its own lines), live. The reader runs
 * only while the page is open; lines come in batches a few times a second. A filter, a lowest level, pause, clear, and
 * share (with keys, e-mail and public IP addresses hidden).
 */
@Composable
internal fun DeveloperLogScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // not snapshot state: [version] says when they changed
    val lines = remember { ArrayDeque<LogLine>() }
    val incoming = remember { ArrayList<LogLine>() }
    var version by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf("") }
    var minLevel by rememberSaveable { mutableStateOf('V') }
    var error by remember { mutableStateOf<String?>(null) }
    var follow by remember { mutableStateOf(true) }
    val foreground = setupForeground()
    if (foreground) {
        // A reader owns its process even if the page closes while logcat is starting.
        val process = remember { java.util.concurrent.atomic.AtomicReference<Process?>() }
        val closed = remember { java.util.concurrent.atomic.AtomicBoolean() }
        DisposableEffect(Unit) {
            onDispose {
                closed.set(true)
                process.getAndSet(null)?.destroy()
            }
        }
        LaunchedEffect(Unit) {
            error = null
            val tail = if (lines.isEmpty()) "500" else "1"
            withContext(Dispatchers.IO) {
                runCatching {
                    val reader = ProcessBuilder("logcat", "-v", "threadtime", "-T", tail,
                        "--pid", android.os.Process.myPid().toString()).redirectErrorStream(true).start()
                    process.set(reader)
                    if (closed.get()) reader.destroy()
                    reader.inputStream.bufferedReader().useLines { seq ->
                        for (raw in seq) {
                            if (closed.get()) break
                            val level = LEVEL_RE.find(raw)?.groupValues?.get(1)?.firstOrNull() ?: 'I'
                            synchronized(incoming) {
                                incoming.add(LogLine(raw, level))
                                if (incoming.size > MAX_LINES) incoming.subList(0, incoming.size - MAX_LINES).clear()
                            }
                        }
                    }
                }.onFailure { if (!closed.get()) error = it.message ?: it.toString() }
            }
        }
    }
    // new lines onto the screen a few times a second (held while paused)
    if (foreground) LaunchedEffect(paused, follow) {
        while (!paused && follow) {
            val batch = synchronized(incoming) { if (incoming.isEmpty()) null else ArrayList(incoming).also { incoming.clear() } }
            if (batch != null) {
                lines.addAll(batch)
                while (lines.size > MAX_LINES) lines.removeFirst()
                version++
            }
            delay(250)
        }
    }

    val shown = remember(version, filter, minLevel) {
        val q = filter.trim()
        val min = levelRank(minLevel)
        lines.filter { levelRank(it.level) >= min && (q.isEmpty() || it.text.contains(q, ignoreCase = true)) }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }.collect { (moving, below) ->
            if (moving) follow = !below
        }
    }
    LaunchedEffect(shown, follow) {
        if (follow && !listState.isScrollInProgress && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }
    ConnectionColumn {
        SettingsCardRow {
            OutlinedTextField(filter, { filter = it }, label = { Text(L.settings.developer.logs.filter) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp).searchableSetting(SettingsSection.DEV_LOGS, L.settings.developer.logs.filter))
            ai.antigem.ui.settings.search.SearchableSetting(SettingsSection.DEV_LOGS, L.settings.systemPages.severity) {
                SettingsChoice(L.settings.systemPages.severity, minLevel, LEVELS.map { it to it.toString() }) { minLevel = it }
            }
            SettingsRule()
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                TextButton(onClick = { paused = !paused }, modifier = Modifier.searchableSetting(SettingsSection.DEV_LOGS,
                    L.common.pause, keywords = "resume logcat")) { Text(if (paused) L.settings.developer.logs.resume else L.common.pause) }
                TextButton(onClick = {
                    synchronized(incoming) { incoming.clear() }
                    lines.clear()
                    version++
                    follow = true
                }, modifier = Modifier.searchableSetting(SettingsSection.DEV_LOGS, L.common.clear)) { Text(L.common.clear) }
                TextButton(enabled = shown.isNotEmpty(), onClick = {
                    scope.launch {
                        runCatching { shareLog(context, shown.joinToString("\n") { it.text }) }.onFailure {
                            android.widget.Toast.makeText(context, it.message, android.widget.Toast.LENGTH_LONG).show()
                        }
                    }
                }, modifier = Modifier.searchableSetting(SettingsSection.DEV_LOGS, L.common.share,
                    hint = L.settings.developer.logs.shareNote)) { Text(L.common.share) }
            }
            Text(L.settings.developer.logs.shareNote + " " + L.settings.systemPages.logWarning,
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
        }
        ConnectionCard {
            Text(L.settings.developer.logs.lines(shown.size))
            TextButton(onClick = { follow = true; scope.launch { if (shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex) } },
                modifier = Modifier.searchableSetting(SettingsSection.DEV_LOGS, L.settings.setup.latest)) { Text(L.settings.setup.latest) }
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                when {
                    error != null -> Message(L.settings.developer.logs.failed(error))
                    shown.isEmpty() -> Message(if (lines.isEmpty()) L.settings.developer.logs.empty else L.settings.developer.logs.noMatch)
                    else -> SelectionContainer {
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                            items(shown) { line ->
                                Text(line.text, fontSize = 12.sp, lineHeight = 16.sp,
                                    fontFamily = FontFamily.Monospace, color = levelColor(line.level))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
    }
}

@Composable
private fun levelColor(level: Char): Color = when (level) {
    'E', 'F', 'A' -> AppColors.danger
    'W' -> AppColors.warning
    'I' -> MaterialTheme.colorScheme.onSurface
    'D' -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f)
    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
}

/** The lines as a .txt file to another app, scrubbed first (as the troubleshoot report). */
private suspend fun shareLog(context: Context, text: String) {
    val file = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "devlog").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        File(dir, "antigem-log-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.txt").apply {
            writeText(Troubleshoot.scrubForShare(context, text))
        }
    }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, file.name)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, L.common.share).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
