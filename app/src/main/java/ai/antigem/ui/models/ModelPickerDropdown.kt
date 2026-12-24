// Model picker geometry and selection offset adapted from Mangi-11/Eta 0fbbd4b,
// AgentModelPicker.kt, 2026-12-16, GPL-3.0.
package ai.antigem.ui.models

import ai.antigem.domain.model.AgentKind
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import ai.antigem.ui.components.AgentLogo
import ai.antigem.ui.components.ChatDropdownMenu
import ai.antigem.ui.components.ChatMenuKind
import ai.antigem.ui.components.LocalComposerChoices
import ai.antigem.ui.components.LocalMenuEntry
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.accent
import ai.antigem.ui.components.label
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Leave room for search, provider filters and usage even for a single model.
internal fun modelPickerHeightCap(count: Int) =
    if (count in 1..8) minOf(620.dp, 224.dp + 64.dp * count) else 620.dp

/** Stay registered through the reverse transform, including when opened via /model. */
@Composable
internal fun ModelPickerDropdown(
    expanded: Boolean,
    name: String,
    onDismiss: () -> Unit,
    modelCount: Int = 0,
    content: @Composable (dismiss: () -> Unit) -> Unit
) {
    val choices = LocalComposerChoices.current ?: return
    ChatDropdownMenu(
        anchor = choices.model,
        expanded = expanded,
        onDismissRequest = onDismiss,
        kind = ChatMenuKind.Models,
        maxHeight = modelPickerHeightCap(modelCount),
        horizontalAlignment = Alignment.CenterHorizontally,
        visual = {
            Text(name, style = ChatType.effort, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    ) {
        val entry = LocalMenuEntry.current
        content {
            if (entry == null || (entry.shown && !entry.accepted)) {
                entry?.accepted = true
                onDismiss()
            }
        }
    }
}

/** One pinned search field. When the IME leaves little space the toolbar shares
 * its row, without moving the field to a different composition or losing focus. */
@Composable
internal fun ModelPickerPanel(
    agent: AgentKind,
    search: TextFieldState,
    detail: String?,
    hint: String = L.models.modelSelectorBottom.search,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val title = "${agent.label()} · ${L.common.selectModel}"
    val tools: @Composable RowScope.() -> Unit = {
        if (onRefresh != null) {
            IconButton(onRefresh, Modifier.size(if (LocalTalkBackOn.current) 48.dp else 38.dp), enabled = !refreshing) {
                if (refreshing) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp, color = agent.accent())
                else Icon(Icons.Outlined.Refresh, L.common.refresh, Modifier.size(19.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().semantics { paneTitle = title }) {
        val roomy = maxHeight >= with(LocalDensity.current) { 320.sp.toDp() }
        val tiny = maxHeight < 156.dp
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = if (tiny) 2.dp else 8.dp)) {
            if (roomy) {
                Row(Modifier.fillMaxWidth().padding(start = 5.dp).heightIn(min = 38.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AgentLogo(agent, Modifier.size(19.dp))
                    Spacer(Modifier.width(8.dp))
                    Row(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(agent.label(), style = ChatType.section, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        if (!detail.isNullOrBlank()) {
                            Text("  ·  $detail", style = ChatType.subtitle, color = colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    tools()
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { ModelSearch(search, hint) }
                if (!roomy) tools()
            }
            if (!tiny) Spacer(Modifier.height(4.dp))
            content()
        }
    }
}

/** Keep usage in sight even if the selected model is far down the list.
 * In landscape the summary can scroll away to make room for results. */
@Composable
internal fun ColumnScope.ModelResults(
    index: Int,
    query: String,
    provider: String,
    filters: (@Composable () -> Unit)?,
    usage: ModelUsage? = null,
    content: LazyListScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val density = LocalDensity.current
        val summary = usage?.takeIf { it.windows.isNotEmpty() }
        val filterHeight = if (filters == null) 0.dp else 46.dp
        val usageHeight = if (summary == null) 0.dp else with(density) {
            (38 + 23 * summary.windows.size).sp.toDp()
        }
        val inlineFilters = filters != null && maxHeight < with(density) { 136.sp.toDp() }
        val inlineUsage = summary != null && maxHeight - filterHeight - usageHeight < with(density) { 96.sp.toDp() }
        val resultsHeight = maxHeight - filterHeight - usageHeight
        val rowsBefore = with(density) {
            when {
                resultsHeight >= 200.sp.toDp() -> 2
                resultsHeight >= 140.sp.toDp() -> 1
                else -> 0
            }
        }
        val start = when {
            inlineUsage -> 0
            inlineFilters && index >= 0 -> index + 1
            else -> index
        }
        Column(Modifier.fillMaxSize()) {
            if (!inlineFilters) filters?.invoke()
            if (!inlineUsage && summary != null) ModelUsageSummary(summary)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                state = rememberModelListState(start, query, provider, rowsBefore),
                contentPadding = PaddingValues(bottom = 4.dp)
            ) {
                if (inlineFilters) item { filters?.invoke() }
                if (inlineUsage && summary != null) item { ModelUsageSummary(summary) }
                content()
            }
        }
    }
}

/** Group captions affect scrolling, never the number of choices for the popup. */
internal inline fun <T> selectedModelRow(
    groups: Collection<List<T>>,
    offset: Int = 0,
    headers: Boolean = true,
    selected: (T) -> Boolean
): Int {
    var index = offset
    for (group in groups) {
        if (headers) index++
        val row = group.indexOfFirst(selected)
        if (row >= 0) return index + row
        index += group.size
    }
    return -1
}

@Composable
private fun rememberModelListState(index: Int, query: String, provider: String, rowsBefore: Int): LazyListState {
    val start = (index - rowsBefore).coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    var filter by remember { mutableStateOf(query to provider) }
    var positioned by remember { mutableStateOf(index >= 0) }
    LaunchedEffect(index, query, provider) {
        if (filter != (query to provider)) {
            filter = query to provider
            positioned = true
            state.scrollToItem(0)
        } else if (!positioned && index >= 0) {
            positioned = true
            // A provider may finish loading after the menu opens.
            if (!state.canScrollBackward && !state.isScrollInProgress) state.scrollToItem(start)
        }
    }
    return state
}
