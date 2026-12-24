package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.home.HomeChevron
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class SettingsRowItem(
    val icon: @Composable (Modifier) -> Unit,
    val title: String,
    val id: String? = null,
    val onClick: () -> Unit
) {
    constructor(
        icon: ImageVector, tint: Color, title: String,
        id: String? = null, onClick: () -> Unit
    ) : this({ modifier -> Icon(icon, null, tint = tint, modifier = modifier) },
        title, id, onClick)
}

@Composable
fun SettingsRowList(
    groups: List<List<SettingsRowItem>>,
    modifier: Modifier = Modifier
) {
    val fill = settingsCardColor()
    SettingsList(modifier) {
        groups.filter { it.isNotEmpty() }.forEachIndexed { group, rows ->
            navigationGroup(group.toString(), rows, fill)
        }
    }
}

internal fun LazyListScope.navigationGroup(
    group: String, rows: List<SettingsRowItem>, color: Color
) {
    itemsIndexed(rows, key = { index, row -> "nav:$group:${row.id ?: index}" },
        contentType = { _, _ -> "navigation" }) { index, item ->
        SettingsRow(item, index, rows.size, color)
        if (index == rows.lastIndex) Spacer(Modifier.height(SettingsGap))
    }
}

/** Inline variant for short groups embedded in a legacy form. */
@Composable
fun SettingsRowGroup(items: List<SettingsRowItem>) {
    val fill = settingsCardColor()
    Column { items.forEachIndexed { i, item -> SettingsRow(item, i, items.size, fill) } }
}

@Composable
internal fun SettingsRow(
    item: SettingsRowItem, index: Int, count: Int, color: Color
) {
    val scheme = MaterialTheme.colorScheme
    SettingsCardRow(index, count, color, separatorStart = 56.dp) {
        Row(
            Modifier.fillMaxWidth().settingsFocusRing().clickable(role = Role.Button, onClick = item.onClick)
                .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item.icon(Modifier.size(24.dp))
            Text(item.title, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp,
                letterSpacing = 0.sp, fontWeight = FontWeight.Medium, color = scheme.onSurface)
            HomeChevron()
        }
    }
}
