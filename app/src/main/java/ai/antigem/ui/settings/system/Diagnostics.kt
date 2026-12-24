package ai.antigem.ui.settings

import ai.antigem.i18n.L
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.homeAccents
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.search.SearchableSetting
import ai.antigem.ui.settings.search.searchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import ai.antigem.data.remote.core.AntiGemLiveDiagnostics
import ai.antigem.data.remote.inspector.NetworkInspectorManager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DiagnosticsSubScreen(
    isFloatingDiagnosticsEnabled: Boolean,
    onToggleFloatingDiagnostics: (Boolean) -> Unit,
    isNetworkInspectorEnabled: Boolean,
    onToggleFloatingNetworkInspector: (Boolean) -> Unit,
    isFloatingNetworkInspectorEnabled: Boolean,
    onOpenNetworkInspector: () -> Unit
) {
    val context = LocalContext.current
    var pendingInspectorRestart by remember { mutableStateOf<Boolean?>(null) }

    if (pendingInspectorRestart != null && LocalSettingsPresented.current) {
        val targetState = pendingInspectorRestart!!
        AlertDialog(
            onDismissRequest = { pendingInspectorRestart = null },
            title = {
                Text(
                    text = L.settings.dialog.restartRequired,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = if (targetState) {
                        L.settings.dialog.enablingNetworkInspectorRequires
                    } else {
                        L.settings.dialog.disablingNetworkInspectorRequires
                    },
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val toEnable = targetState
                        pendingInspectorRestart = null
                        ai.antigem.data.preferences.AuthPreferences(context).saveNetworkInspectorEnabledSync(toEnable)
                        val pm = context.packageManager
                        val intent = pm.getLaunchIntentForPackage(context.packageName)
                        if (intent != null) {
                            val restartIntent = android.content.Intent.makeRestartActivityTask(intent.component)
                            context.startActivity(restartIntent)
                            Runtime.getRuntime().exit(0)
                        }
                    },
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(L.settings.dialog.restartApp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingInspectorRestart = null }
                ) {
                    Text(L.common.cancel)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp)
        )
    }

    val t = L.settings.dialog
    var crash by remember { mutableStateOf(false) }
    ConnectionColumn {
        SettingsCardRow {
            SearchableSetting(SettingsSection.DIAGNOSTICS, L.settings.dialog.networkInspectorLiveLogs,
                hint = L.settings.dialog.inspectIdeBridgeHttpAgyDaemon, keywords = "http requests traffic debug") {
                SettingsSwitch(t.networkInspectorLiveLogs, isNetworkInspectorEnabled, { pendingInspectorRestart = it },
                    hint = t.inspectIdeBridgeHttpAgyDaemon + " · " + t.restartRequired, compact = true)
            }
            SettingsRule()
            SearchableSetting(SettingsSection.DIAGNOSTICS, L.settings.dialog.floatingNetworkBubble,
                hint = L.settings.dialog.showOnScreenDraggablePillWith) {
                SettingsSwitch(t.floatingNetworkBubble, isNetworkInspectorEnabled && isFloatingNetworkInspectorEnabled,
                    onToggleFloatingNetworkInspector, enabled = isNetworkInspectorEnabled, hint = t.showOnScreenDraggablePillWith, compact = true)
            }
            SettingsRule()
            TextButton(onClick = onOpenNetworkInspector, enabled = isNetworkInspectorEnabled,
                modifier = Modifier.fillMaxWidth().searchableSetting(SettingsSection.DIAGNOSTICS, L.settings.systemPages.inspector),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(L.settings.systemPages.inspector, Modifier.padding(end = 8.dp))
                    if (isNetworkInspectorEnabled && LocalSettingsReady.current) {
                        val logs by NetworkInspectorManager.logs.collectAsState()
                        Text(L.components.networkInspector.callsRecorded(logs.size),
                            fontSize = 12.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        SettingsCardRow {
            SearchableSetting(SettingsSection.DIAGNOSTICS, L.settings.dialog.floatingDiagnosticsHud,
                hint = L.settings.dialog.liveOnScreenThreadQueueConnection) {
                SettingsSwitch(t.floatingDiagnosticsHud, isFloatingDiagnosticsEnabled, onToggleFloatingDiagnostics,
                    hint = t.liveOnScreenThreadQueueConnection, compact = true)
            }
        }
        if (setupForeground()) Telemetry()
        ConnectionCard {
            Text(t.crashThisApp, Modifier.searchableSetting(SettingsSection.DIAGNOSTICS, L.settings.dialog.crashThisApp,
                hint = L.settings.dialog.crashThisAppWarning, keywords = "test report debug"), fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(t.crashThisAppWarning, fontSize = 12.5.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { crash = true }, modifier = Modifier.searchableSetting(SettingsSection.DIAGNOSTICS, L.settings.dialog.crashNow)) {
                Text(t.crashNow, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (crash && LocalSettingsPresented.current) AlertDialog(
        onDismissRequest = { crash = false },
        title = { Text(t.crashThisApp) }, text = { Text(t.crashThisAppWarning) },
        confirmButton = {
            TextButton(onClick = { throw RuntimeException("Test crash from Settings > Diagnostics & Performance > Crash this app") }) {
                Text(t.crashNow, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { crash = false }) { Text(L.common.cancel) } }
    )
}

@Composable
private fun Telemetry() {
    DisposableEffect(Unit) {
        AntiGemLiveDiagnostics.attachViewer()
        onDispose { AntiGemLiveDiagnostics.detachViewer() }
    }
    val snapshot by AntiGemLiveDiagnostics.snapshot.collectAsState()
    val t = L.settings.dialog
    ConnectionCard {
        Text(t.currentTelemetrySnapshot, Modifier.searchableSetting(SettingsSection.DIAGNOSTICS,
            L.settings.dialog.currentTelemetrySnapshot, keywords = "JVM threads sockets latency queues connection pool"),
            fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = .2f), thickness = .5.dp)
        val scheme = MaterialTheme.colorScheme
        val healthy = homeAccents()[1]
        with(snapshot) {
            SettingsDetailRow(t.activeJvmThreads, activeJvmThreads.toString())
            SettingsDetailRow(t.agyhubStreamRpcs, t.runAgyrunningQAgyqueued(agyRunning, agyQueued),
                valueColor = if (agyQueued > 0) scheme.error else scheme.onSurface)
            SettingsDetailRow(L.settings.systemPages.bridgeRequests, t.runAgyrunningQAgyqueued(ideRunning, ideQueued),
                valueColor = if (ideQueued > 0) scheme.error else scheme.onSurface)
            SettingsDetailRow(t.agyhubConnectionPool, t.agyconnsSocketsAgyidleconnsIdle(agyConns, agyIdleConns))
            SettingsDetailRow(t.ideBridgeSockets, t.ideconnsSocketsIdeidleconnsIdle(ideConns, ideIdleConns))
            SettingsDetailRow(t.eventLoopIoLatency, if (ioLagMs >= 0) "$ioLagMs ms" else t.err,
                valueColor = if (isLagging || ioLagMs < 0) scheme.error else healthy)
            if (threadGroupSummary.isNotBlank()) {
                HorizontalDivider(color = scheme.onSurface.copy(alpha = .2f), thickness = .5.dp)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t.threadBreakdown, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(threadGroupSummary, fontSize = 11.5.sp, lineHeight = 16.sp, letterSpacing = 0.sp,
                        fontFamily = FontFamily.Monospace, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}
