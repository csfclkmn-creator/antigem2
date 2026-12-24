package ai.antigem.ui.components

import ai.antigem.data.daemon.ProjectItem
import ai.antigem.data.remote.HostFileUri
import ai.antigem.i18n.L
import ai.antigem.ui.ide.BridgeHome
import ai.antigem.ui.ide.shortenHome
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectPickerDialog(
    projects: List<ProjectItem>,
    activeProject: ProjectItem?,
    onSelectProject: (ProjectItem?) -> Unit,
    onBrowseFolder: () -> Unit,
    onCloneRepo: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    cloudSection: (LazyListScope.() -> Unit)? = null,
    cloudSelected: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val bridgeHome by BridgeHome.home.collectAsState()
    // New chat can be opened before the IDE has read the bridge's home.
    LaunchedEffect(Unit) { BridgeHome.load() }
    val activePath = activeProject?.path?.takeIf { it.isNotBlank() && !cloudSelected }
    // Leave one row above the selection. With cloud projects, start at their header.
    val initialIndex = remember {
        if (cloudSection != null || activePath == null) 0
        else projects.indexOfFirst { it.path == activePath }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    ChatPickerSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    L.chat.screen.chooseProject, Modifier.weight(1f).semantics { heading() },
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold
                )
                if (onRefresh != null) {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Outlined.Refresh, L.common.refresh, Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Outlined.Close, L.common.close, Modifier.size(20.dp))
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                state = listState,
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                cloudSection?.invoke(this)
                item {
                    ProjectChoiceRow(
                        title = L.components.projectPickerBottom.noWorkspace,
                        icon = Icons.Outlined.Public,
                        isSelected = !cloudSelected && activePath == null
                    ) {
                        onSelectProject(null)
                        onDismiss()
                    }
                }
                items(projects, key = { it.path }) { project ->
                    // Only the label is shortened. Selection, list identity and the bridge use the original path.
                    val path = remember(project.path, context, bridgeHome) {
                        shortenHome(HostFileUri.toPath(project.path), context, bridgeHome)
                    }
                    ProjectChoiceRow(
                        title = project.name.ifBlank { HostFileUri.name(project.path).ifBlank { L.common.workspace } },
                        icon = Icons.Outlined.Folder,
                        isSelected = project.path == activePath,
                        detail = path,
                        detailFont = FontFamily.Monospace
                    ) {
                        onSelectProject(project)
                        onDismiss()
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (onCloneRepo != null) {
                    ProjectAction(L.components.projectPickerBottom.cloneRepo, Icons.Outlined.CloudDownload) {
                        onDismiss()
                        onCloneRepo()
                    }
                }
                ProjectAction(L.ide.activeFilePathBar.openFolder, Icons.Outlined.FolderOpen) {
                    onDismiss()
                    onBrowseFolder()
                }
            }
        }
    }
}

@Composable
internal fun ProjectChoiceRow(
    title: String,
    icon: ImageVector,
    isSelected: Boolean,
    detail: String? = null,
    detailFont: FontFamily? = null,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) colors.primary.copy(alpha = .12f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = isSelected }
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (isSelected) colors.primary else colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(
                title, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (!detail.isNullOrBlank()) {
                Text(
                    detail, fontSize = 12.sp, lineHeight = 17.sp, fontFamily = detailFont,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.MiddleEllipsis
                )
            }
        }
        if (isSelected) Icon(Icons.Outlined.Check, null, Modifier.size(19.dp), tint = colors.primary)
    }
}

@Composable
private fun RowScope.ProjectAction(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).chatGlass(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Text(label, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    }
}
