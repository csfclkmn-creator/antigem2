package ai.antigem.ui.opencode

import androidx.compose.foundation.text.input.rememberTextFieldState
import ai.antigem.ui.models.ModelPickerPanel
import ai.antigem.ui.models.ModelResults
import ai.antigem.ui.models.selectedModelRow
import ai.antigem.ui.models.NoModelMatches
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.agent.opencode.OpenCodeChatBackend
import ai.antigem.domain.model.AgentKind
import ai.antigem.ui.components.OpenCodeAccent
import ai.antigem.ui.models.ProviderChip
import ai.antigem.ui.models.ProviderFilterRow
import ai.antigem.i18n.L

/** OpenCode's model picker: every model of the connected providers, grouped by provider, with provider chips and search. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenCodeModelPicker(backend: OpenCodeChatBackend, onDismiss: () -> Unit) {
    val confirmChoice = ai.antigem.ui.components.rememberChatConfirmation()
    val models by backend.availableModels.collectAsState()
    val selected by backend.selectedModelId.collectAsState()
    val isRunning by backend.isCurrentChatActivelyRunning.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val refreshing by backend.isRefreshingModels.collectAsState()
    val error by backend.modelsError.collectAsState()
    val search = rememberTextFieldState()
    val query = search.text.toString()
    // the provider chip last picked (blank = All); a provider that is gone or hidden shows All
    var filter by remember { mutableStateOf(backend.prefs.pickerProvider()) }
    LaunchedEffect(Unit) { backend.refreshModels() }

    ModelPickerPanel(
        agent = AgentKind.OPENCODE, search = search,
        detail = if (models.isNotEmpty()) L.models.quotaGroupUi.countModels(models.size) else null,
        hint = L.opencode.model.searchModelsOrProviders,
        refreshing = refreshing,
        onRefresh = { backend.refreshModels() }
    ) {
        // one chip per provider (in the list's order), shown once there are two; the search looks inside the picked one
        val byProvider = models.groupBy { it.id.substringBefore('/') }
        val chips = if (byProvider.size < 2) emptyList() else {
            listOf(ProviderChip("", L.models.providerFilter.all, models.size)) +
                byProvider.map { (id, list) -> ProviderChip(id, list.first().baseName.ifBlank { id }, list.size, list.any { it.id == selected }) }
        }
        val shownProvider = filter.takeIf { f -> chips.any { it.key == f } }.orEmpty()
        val filters: (@Composable () -> Unit)? = if (chips.isEmpty()) null else ({
            ProviderFilterRow(chips, shownProvider, OpenCodeAccent) {
                filter = it
                backend.prefs.setPickerProvider(it)
            }
            Spacer(Modifier.height(8.dp))
        })
        val shown = models.filter {
            (shownProvider.isEmpty() || it.id.substringBefore('/') == shownProvider) &&
                (query.isBlank() || it.displayName.contains(query, true) || it.id.contains(query, true) || it.description.contains(query, true))
        }
        val groups = shown.groupBy { it.baseName.ifBlank { it.id.substringBefore('/') } }
        val selectedRow = selectedModelRow(groups.values) { it.id == selected }
        val notice = error != null
        ModelResults(
            if (selectedRow >= 0 && notice) selectedRow + 1 else selectedRow,
            query, shownProvider, filters
        ) {
            if (notice) item {
                error?.let { Text(it, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 6.dp)) }
            }
            if (query.isNotBlank() && shown.isEmpty()) item { NoModelMatches() }
            groups.forEach { (provider, list) ->
                item(key = "h_$provider") {
                    Text(
                        provider.uppercase(), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp)
                    )
                }
                items(list, key = { it.id }) { m ->
                    val isOn = m.id == selected
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isOn) OpenCodeAccent.copy(alpha = .11f) else Color.Transparent,
                        border = if (isOn) BorderStroke(1.dp, OpenCodeAccent.copy(alpha = .32f)) else null,
                        // selectable: TalkBack says "Selected" / "Not selected" (same tap and ripple as clickable)
                        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp).clip(RoundedCornerShape(14.dp)).selectable(selected = isOn, role = Role.RadioButton) {
                            if (isRunning) {
                                android.widget.Toast.makeText(
                                    context,
                                    L.models.modelSelectorBottom.waitForReply,
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                backend.selectModel(m.id)
                                confirmChoice()
                                onDismiss()
                            }
                        }
                    ) {
                        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(m.displayName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    m.description + if (m.isDefault) " · default" else "",
                                    fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isOn) Icon(Icons.Outlined.Check, null, tint = OpenCodeAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}
