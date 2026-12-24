package ai.antigem.ui.components

import ai.antigem.ui.foundation.LocalUiWindowChrome
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ChatContextMenu(
    anchor: ChatAnchor,
    expanded: Boolean,
    agentLabel: String,
    title: String,
    icon: @Composable () -> Unit,
    onDismiss: () -> Unit,
    actions: @Composable () -> Unit
) {
    ChatDropdownMenu(
        anchor = anchor,
        expanded = expanded,
        kind = ChatMenuKind.History,
        onDismissRequest = onDismiss,
        visual = { Text(title, maxLines = 1, modifier = Modifier.padding(horizontal = 12.dp)) }
    ) {
        val showAgent = LocalUiWindowChrome.current.windowDpSize.height >= 300.dp
        // The pressed row supplies the title. In short windows give the space to the actions.
        if (showAgent) {
            Row(
                Modifier.padding(horizontal = 18.dp, vertical = 5.dp)
                    .semantics(mergeDescendants = true) { heading() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                icon()
                Text(
                    agentLabel, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ChatMenuDivider()
        }
        actions()
    }
}

@Composable
internal fun ChatMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 3.dp),
        thickness = .5.dp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .13f)
    )
}

@Composable
internal fun ChatMenuRow(
    label: String,
    icon: ImageVector? = null,
    danger: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    ChatMenuRow(label, icon, detail = null, danger = danger, active = active, enabled = enabled, onClick = onClick)
}

@Composable
internal fun ChatMenuRow(
    label: String,
    icon: ImageVector?,
    detail: String?,
    danger: Boolean = false,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val accent = when {
        !enabled -> colors.onSurface.copy(alpha = .45f)
        danger -> colors.error
        active -> colors.primary
        else -> null
    }
    val entry = LocalMenuEntry.current
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(active) { if (active) requester.bringIntoView() }
    Row(
        Modifier.fillMaxWidth().bringIntoViewRequester(requester)
            .semantics { if (active) selected = true }
            .clickable(enabled = enabled, role = Role.Button) {
                if (entry == null || (entry.shown && !entry.accepted)) {
                    entry?.accepted = true
                    onClick()
                }
            }
            .a11yMinTouchTarget(LocalTalkBackOn.current).heightIn(min = 44.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp, lineHeight = 19.sp, color = accent ?: colors.onSurface)
            if (detail != null) {
                Text(detail, fontSize = 12.sp, lineHeight = 16.sp, color = colors.onSurfaceVariant)
            }
        }
        if (active) Icon(Icons.Default.Check, null, Modifier.size(19.dp), tint = colors.primary)
        else if (icon != null) Icon(icon, null, Modifier.size(19.dp), tint = accent ?: colors.onSurfaceVariant)
    }
}
