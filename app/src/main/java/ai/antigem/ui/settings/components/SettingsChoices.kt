package ai.antigem.ui.settings.components

import ai.antigem.i18n.L
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuRow
import ai.antigem.ui.components.chatAnchor
import ai.antigem.ui.components.chatAnchorValue
import ai.antigem.ui.components.rememberChatAnchor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun SettingsSwitch(
    title: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true, hint: String? = null,
    compact: Boolean = false
) {
    val feedback = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth().settingsFocusRing().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = {
            onChange(it)
            feedback.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
        })
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)) {
            Text(title, fontSize = if (compact) 14.sp else 16.sp, lineHeight = if (compact) 19.sp else 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
            if (hint != null) Text(hint, fontSize = if (compact) 12.sp else 13.sp, lineHeight = if (compact) 16.sp else 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
internal fun <T> SettingsChoice(title: String, value: T, options: List<Pair<T, String>>, onChoose: (T) -> Unit) =
    SettingsChoice(title, value, options, L.common.loading, onChoose)

@Composable
internal fun <T> SettingsChoice(title: String, value: T, options: List<Pair<T, String>>, fallback: String, onChoose: (T) -> Unit) {
    val anchor = rememberChatAnchor(title)
    val visible = ai.antigem.ui.settings.LocalSettingsPresented.current
    val sheet = inSettingsPage() && options.size > 6
    val feedback = LocalHapticFeedback.current
    var open by remember(anchor) { mutableStateOf(false) }
    var restoreFocus by remember(anchor) { mutableStateOf(false) }
    LaunchedEffect(open, visible) {
        if (sheet && open) restoreFocus = true
        if (!open && restoreFocus) {
            restoreFocus = false
            withFrameNanos { }
            if (visible && anchor.attached) anchor.focus.requestFocus()
        }
    }
    Row(
        Modifier.fillMaxWidth().chatAnchor(anchor, valueRow = true).settingsFocusRing().clickable(role = Role.Button) {
            if (!open) {
                open = true
                feedback.performHapticFeedback(HapticFeedbackType.ContextClick)
            }
        }.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f).padding(end = 8.dp), fontSize = 16.sp, lineHeight = 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.weight(1f, fill = false).chatAnchorValue(anchor), verticalAlignment = Alignment.CenterVertically) {
            Text(options.firstOrNull { it.first == value }?.second ?: fallback, Modifier.weight(1f, fill = false),
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
        LaunchedEffect(visible) { if (!visible) open = false }
        if (sheet && open && visible) {
            SettingsChoiceSheet(title, value, options, onDismiss = { open = false }) {
                open = false
                onChoose(it)
                feedback.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        } else ChatDropdownMenu(anchor, open && visible && !sheet, { open = false }, valueRow = true) {
            options.forEach { (item, label) ->
                ChatMenuRow(label, active = item == value) {
                    open = false
                    onChoose(item)
                    feedback.performHapticFeedback(HapticFeedbackType.Confirm)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SettingsChoiceSheet(
    title: String,
    value: T,
    options: List<Pair<T, String>>,
    onDismiss: () -> Unit,
    onChoose: (T) -> Unit
) {
    SettingsSheet(onDismiss) {
        SettingsGroupLabel(title)
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().imePadding()) {
            items(options.size, key = { it }, contentType = { "choice" }) { index ->
                val (item, label) = options[index]
                ChatMenuRow(label, active = value == item) { onChoose(item) }
            }
        }
    }
}

@Composable
internal fun <T> TargetGrid(value: T, options: List<Pair<T, String>>, onChoose: (T) -> Unit) {
    val scale = LocalDensity.current.fontScale
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 21.sp)
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup().padding(6.dp)) {
        val width = with(LocalDensity.current) {
            options.maxOf { measurer.measure(it.second, style).size.width }.toDp() + 44.dp
        }
        val columns = when {
            scale >= 1.7f -> 1
            maxWidth >= width * options.size -> options.size
            options.size == 4 && maxWidth >= width * 2 -> 2
            else -> 1
        }
        Column {
            options.chunked(columns).forEach { group ->
                Row(Modifier.fillMaxWidth()) {
                    group.forEach { (item, label) ->
                        val selected = item == value
                        Row(Modifier.weight(1f).settingsFocusRing()
                            .selectable(selected, role = Role.RadioButton) { onChoose(item) }
                            .heightIn(min = 48.dp).padding(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                            if (selected) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(label, style = style, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CheckedSetting(label: String, selected: Boolean, family: FontFamily? = null,
    enabled: Boolean = true, sample: String? = null, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().settingsFocusRing()
        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = choose)
        .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontFamily = family, fontSize = 16.sp,
            fontWeight = FontWeight.Medium, lineHeight = 21.sp)
        if (sample != null) Text(sample, fontFamily = family, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
        else Spacer(Modifier.size(24.dp))
    }
}

@Composable
internal fun VisualChoice(label: String, selected: Boolean, select: () -> Unit, sample: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().settingsFocusRing().selectable(selected, role = Role.RadioButton, onClick = select)
        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { sample() }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        RadioButton(selected, null)
    }
}
