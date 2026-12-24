package ai.antigem.ui.settings

import ai.antigem.i18n.L
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.agents.AgentStatusEntry
import ai.antigem.ui.settings.agents.AgentTarget
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.homeAccents
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

internal val LocalToolStatuses = compositionLocalOf<List<AgentStatusEntry>> { emptyList() }
internal val LocalToolSetup = compositionLocalOf<((SettingsSection) -> Unit)?> { null }

// Freeze the project for this Settings visit, including a round trip through REA setup.
@Composable
internal fun toolProject(): String? = rememberSaveable {
    ai.antigem.data.daemon.IdeDaemonManager.activeProject.value?.path?.removePrefix("file://").orEmpty()
}.takeIf { it.isNotBlank() }

@Composable
internal fun ToolTarget(agent: AgentKind, project: String? = toolProject()) {
    val section = when (agent) {
        AgentKind.AGY -> SettingsSection.ANTIGRAVITY
        AgentKind.CLAUDE -> SettingsSection.CLAUDE
        AgentKind.CODEX -> SettingsSection.CODEX
        AgentKind.DSH -> SettingsSection.DSH
        AgentKind.OPENCODE -> SettingsSection.OPENCODE
        else -> return
    }
    val status = LocalToolStatuses.current.firstOrNull { it.agent == agent }
    Column(Modifier.fillMaxWidth()) {
        AgentTarget(section.title)
        if (project != null) Text(L.settings.extensions.currentProject(project), style = MaterialTheme.typography.bodySmall)
        if (status != null) Text(status.label, style = MaterialTheme.typography.bodyMedium,
            color = if (status.isReady || status.pending) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
    }
}

/** Each backend supplies the operations and the supported presets. Only presentation is shared. */
@Composable
internal fun <T> McpPresets(
    items: List<T>,
    count: Int,
    serverList: BringIntoViewRequester,
    label: String,
    modifier: Modifier,
    cell: @Composable (T) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier.weight(1f).semantics { heading() }, fontSize = 14.sp, lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold)
        if (count > 0) {
            val scope = rememberCoroutineScope()
            val view = LocalView.current
            // Bring the first records into view along with the heading.
            TextButton(onClick = {
                scope.launch { serverList.bringIntoView(Rect(0f, 0f, 1f, view.height * .55f)) }
            }) {
                Text(L.codex.mcp.serversCount(count), fontSize = 12.sp)
                Icon(Icons.Outlined.ArrowDownward, null, Modifier.size(16.dp))
            }
        }
    }
    if (count == 0) Spacer(Modifier.height(6.dp))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / (132.dp * LocalDensity.current.fontScale)).toInt().coerceIn(1, 4)
        val rule = MaterialTheme.colorScheme.onSurface.copy(alpha = .16f)
        Column {
            items.chunked(columns).forEachIndexed { index, group ->
                if (index > 0) HorizontalDivider(thickness = .5.dp, color = rule)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    group.forEachIndexed { column, preset ->
                        if (column > 0) VerticalDivider(thickness = .5.dp, color = rule)
                        Box(Modifier.weight(1f).fillMaxHeight(), propagateMinConstraints = true) {
                            cell(preset)
                        }
                    }
                    if (group.size < columns) Spacer(Modifier.weight((columns - group.size).toFloat()))
                }
            }
        }
    }
}

@Composable
internal fun McpPresetCell(
    tag: Modifier, name: String, subtitle: String, icon: ImageVector, added: Boolean,
    enabled: Boolean = true, addedLabel: String = L.common.added,
    onClick: () -> Unit
) {
    val accents = homeAccents()
    val accent = when (icon) {
        Icons.Outlined.Terminal, Icons.Outlined.PhoneAndroid -> accents[1]
        Icons.Outlined.EditNote, Icons.Outlined.BugReport -> accents[2]
        Icons.Outlined.Extension, Icons.Outlined.Pets -> accents[3]
        Icons.Outlined.DeveloperMode, Icons.Outlined.Palette, Icons.Outlined.RecordVoiceOver -> accents[4]
        else -> accents[0]
    }
    Row(tag.fillMaxWidth().settingsFocusRing().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 60.dp).padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = accent)
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold)
            if (added) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(14.dp), tint = accents[1])
                    Text(addedLabel, fontSize = 11.5.sp, lineHeight = 15.sp, color = accents[1])
                }
            } else {
                Text(subtitle, fontSize = 11.5.sp, lineHeight = 15.sp, letterSpacing = 0.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun McpSetupLinks() {
    val setup = LocalToolSetup.current ?: return
    Column {
        SettingsGroupLabel(L.settings.agents.setup)
        ai.antigem.ui.settings.home.DirectoryLinks(
            SettingsSection.ENVIRONMENT to Icons.Outlined.DataObject,
            SettingsSection.ANDROID_AUTOMATION to Icons.Outlined.TouchApp,
            SettingsSection.NETWORK_INTERCEPTOR to Icons.Outlined.NetworkCheck,
            SettingsSection.JARVIS to Icons.Outlined.Mic,
            SettingsSection.WEBVIEW_EXTENSIONS to Icons.Outlined.Extension, open = setup
        )
    }
}

@Composable
internal fun McpPresetRow(
    tag: Modifier, name: String, subtitle: String, icon: ImageVector, added: Boolean,
    enabled: Boolean = true, addedLabel: String = L.settings.dialog.addedTapToEdit,
    onClick: () -> Unit
) {
    Row(tag.fillMaxWidth().settingsFocusRing().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 52.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = homeAccents()[0])
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(if (added) addedLabel else subtitle, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (added) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginChoices(selected: Int, pick: (Int) -> Unit, titles: List<String>, tags: List<Modifier>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        titles.forEachIndexed { index, title ->
            FilterChip(selected == index, { pick(index) }, label = { Text(title) }, modifier = tags[index],
                leadingIcon = if (selected == index) {{ Icon(Icons.Outlined.Check, null) }} else null)
        }
    }
}


/** Keep management buttons outside the switch semantics and below long server names. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConfiguredServer(
    name: String, local: Boolean, checked: Boolean, status: String, color: androidx.compose.ui.graphics.Color,
    address: String?, error: String?, changing: Boolean, enabled: Boolean, toggle: (Boolean) -> Unit,
    transport: String? = if (local) L.codex.mcp.localCommand else L.codex.mcp.remoteHttp,
    extraDetails: (@Composable () -> Unit)? = null,
    actions: @Composable () -> Unit
) {
    var details by rememberSaveable(name) { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    // The overview identifies the target without printing command arguments or URL credentials.
    val summary = remember(address, local) {
        if (local) address?.trim()?.substringBefore(' ')
        else address?.let {
            val uri = android.net.Uri.parse(it)
            uri.encodedAuthority?.let { authority -> "${uri.scheme}://${authority.substringAfterLast('@')}" }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth().settingsFocusRing()
            .toggleable(checked, enabled = enabled && !changing, role = Role.Switch, onValueChange = toggle)
            .heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (local) Icons.Outlined.Terminal else Icons.Outlined.Hub, null,
                Modifier.size(24.dp), tint = if (checked) scheme.primary else scheme.onSurfaceVariant)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 19.sp)
                Text(listOfNotNull(transport, status).joinToString(" · "), fontSize = 12.sp, lineHeight = 16.sp, color = color)
                if (!summary.isNullOrBlank()) Text(summary, fontSize = 11.5.sp, lineHeight = 16.sp,
                    fontFamily = FontFamily.Monospace, color = scheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (changing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Switch(checked = checked, enabled = enabled, onCheckedChange = null)
        }
        if (!error.isNullOrBlank()) Text(error, color = scheme.error, fontSize = 12.sp, lineHeight = 16.sp,
            maxLines = if (details) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (!address.isNullOrBlank() || !error.isNullOrBlank() || extraDetails != null) {
                TextButton({ details = !details }) { Text(if (details) L.common.hide else L.common.details) }
            }
            actions()
        }
        if (details) {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!address.isNullOrBlank()) Text(address, fontSize = 11.5.sp, lineHeight = 16.sp,
                    fontFamily = FontFamily.Monospace)
                extraDetails?.invoke()
            }
        }
    }
}
