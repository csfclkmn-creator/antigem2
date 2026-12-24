package ai.antigem.ui.models

import ai.antigem.ui.components.AppDropdownMenu
import ai.antigem.domain.model.ModelGroupPrefs
import ai.antigem.domain.model.QuotaAgent
import ai.antigem.ui.components.AgentMenuScope
import androidx.compose.runtime.collectAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.domain.model.QuotaGroup
import ai.antigem.domain.model.QuotaPillWindow
import ai.antigem.domain.model.QuotaWindowUi
import ai.antigem.domain.model.quotaPercentText
import ai.antigem.theme.QuotaAmber
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import ai.antigem.ui.agents.SegmentedSelector
import ai.antigem.i18n.L

/** Green / amber / red by the share left. */
fun quotaLeftColor(remaining: Float): Color = when {
    remaining > 0.5f -> QuotaGreen
    remaining > 0.2f -> QuotaAmber
    else -> QuotaRed
}

internal data class ModelUsage(val title: String, val windows: List<QuotaWindowUi>)

/** The name identifies the subscription or quota group even in the All providers view. */
@Composable
internal fun ModelUsageSummary(usage: ModelUsage) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(bottom = 6.dp)
            .background(colors.onSurface.copy(alpha = .045f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(usage.title, color = colors.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        usage.windows.forEach { window ->
            val time = formatCleanCountdown(window.resetIso, window.countdown)
            val color = quotaLeftColor(window.remaining)
            val fraction by animateFloatAsState(window.remaining.coerceIn(0f, 1f), label = "Remaining quota")
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(window.label, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(colors.onSurface.copy(alpha = .1f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(color, CircleShape))
                }
                Text(L.components.a11y.quotaLeft(quotaPercentText(window.remaining, window.oneDecimal)),
                    color = colors.onSurface, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
                if (time.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Schedule, null, Modifier.size(13.dp), tint = colors.onSurfaceVariant)
                        Spacer(Modifier.width(3.dp))
                        Text(time, color = colors.onSurfaceVariant, fontSize = 11.sp, lineHeight = 16.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Compact usage meter for other quota groups in the results. */
@Composable
fun QuotaMeter(window: QuotaWindowUi, modifier: Modifier = Modifier) {
    val pctText = quotaPercentText(window.remaining, window.oneDecimal)
    val color = quotaLeftColor(window.remaining)
    val fill by animateFloatAsState(window.remaining.coerceIn(0f, 1f), label = "quota_meter")
    val time = formatCleanCountdown(window.resetIso, window.countdown)
    val muted = MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = muted.copy(alpha = 0.04f),
        border = BorderStroke(1.dp, muted.copy(alpha = 0.07f))
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(window.label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = muted.copy(alpha = 0.8f))
            Spacer(Modifier.width(6.dp))
            Box(Modifier.width(30.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(muted.copy(alpha = 0.1f))) {
                Box(Modifier.fillMaxWidth(fill).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color))
            }
            Spacer(Modifier.width(6.dp))
            Text(L.components.a11y.quotaLeft(pctText), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
            if (time.isNotBlank()) {
                Text(" · $time", fontSize = 11.sp, color = muted.copy(alpha = 0.5f), maxLines = 1)
            }
        }
    }
}

/** Section header of a quota group: name, model count, then its limits. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuotaGroupHeader(
    title: String,
    accent: Color,
    count: Int,
    windows: List<QuotaWindowUi>,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = androidx.compose.ui.graphics.lerp(accent, MaterialTheme.colorScheme.onSurface, .58f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            Text(
                if (count == 1) "1 model" else L.models.quotaGroupUi.countModels(count),
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (windows.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                windows.forEach { QuotaMeter(it) }
            }
        }
    }
}

/** "Shown in chat [5h | 7d]": which limit the model pill in the chat shows. */
@Composable
fun PillWindowRow(selected: QuotaPillWindow, accent: Color, modifier: Modifier = Modifier, onSelect: (QuotaPillWindow) -> Unit) {
    Row(modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(L.models.quotaGroupUi.shownInChat, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(
                L.models.quotaGroupUi.shareLeftNextToTheModel,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
            )
        }
        Spacer(Modifier.width(12.dp))
        SegmentedSelector(
            options = listOf(QuotaPillWindow.FIVE_HOUR to "5h", QuotaPillWindow.WEEKLY to "7d"),
            selected = selected,
            accent = accent,
            onSelect = onSelect,
            modifier = Modifier.width(108.dp)
        )
    }
}

internal data class QuotaModel(val key: String, val name: String, val automatic: QuotaGroup?)

/** Quota preferences belong to the sliders menu. Picking a model only reads them. */
@Composable
internal fun AgentMenuScope.QuotaControls(
    agent: QuotaAgent,
    groups: List<QuotaGroup>,
    accent: Color,
    models: () -> List<QuotaModel>
) {
    if (showingChips) return
    val hasWindowChoice = groups.any { it.fiveHour != null }
    if (groups.size < 2 && !hasWindowChoice) return
    val pill by ModelGroupPrefs.pillWindow(agent).collectAsState()
    Section(
        if (groups.size > 1) L.models.quotaGroupUi.editQuotaGroups else L.models.quotaGroupUi.shownInChat,
        Icons.Outlined.Tune,
        if (!hasWindowChoice) "" else if (pill == QuotaPillWindow.WEEKLY) "7d" else "5h",
        accent
    ) {
        val overrides by ModelGroupPrefs.overrides(agent).collectAsState()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hasWindowChoice) PillWindowRow(pill, accent) { ModelGroupPrefs.setPillWindow(agent, it) }
            if (groups.size > 1) {
                Text(L.models.quotaGroupUi.pickWhichLimitEachModelCounts, fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                models().forEach { model ->
                    val assigned = groups.firstOrNull { it.id == overrides[model.key] }
                    Column {
                        Text(model.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        GroupMoveButton(assigned ?: model.automatic, model.automatic, assigned != null, groups, accent) {
                            ModelGroupPrefs.setGroup(agent, model.key, it)
                        }
                    }
                }
            }
        }
    }
}

/** "⇄ Gemini 4 Argon ▾": moves a model to another quota group, or back to the automatic one. */
@Composable
fun GroupMoveButton(
    current: QuotaGroup?,
    automatic: QuotaGroup?,
    isMoved: Boolean,
    groups: List<QuotaGroup>,
    accent: Color,
    onPick: (String?) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurface
    Box {
        Surface(
            onClick = { open = true },
            shape = RoundedCornerShape(8.dp),
            color = accent.copy(alpha = 0.1f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
        ) {
            Row(Modifier.padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.SwapHoriz, null, tint = accent, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
                Text(current?.title ?: L.models.quotaGroupUi.noGroup, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent, maxLines = 1)
                if (isMoved) Text("  · moved", fontSize = 10.5.sp, color = muted.copy(alpha = 0.5f))
                Icon(Icons.Filled.ArrowDropDown, null, tint = accent, modifier = Modifier.size(18.dp))
            }
        }
        AppDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = {
                    Column {
                        Text(L.models.quotaGroupUi.automatic, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(automatic?.title ?: L.models.quotaGroupUi.noGroup, fontSize = 11.5.sp, color = muted.copy(alpha = 0.55f))
                    }
                },
                leadingIcon = { CheckSlot(!isMoved, accent) },
                onClick = { open = false; onPick(null) },
                // the check mark is only visual: TalkBack says "Selected" / "Not selected"
                modifier = Modifier.semantics { selected = !isMoved }
            )
            HorizontalDivider(color = muted.copy(alpha = 0.08f))
            groups.forEach { g ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(g.title, fontSize = 14.sp)
                            val limits = g.headerWindows.joinToString(" · ") { "${it.label} ${quotaPercentText(it.remaining, it.oneDecimal)}" }
                            if (limits.isNotBlank()) Text(limits, fontSize = 11.5.sp, color = muted.copy(alpha = 0.55f))
                        }
                    },
                    leadingIcon = { CheckSlot(isMoved && g.id == current?.id, accent) },
                    onClick = { open = false; onPick(g.id) },
                    modifier = Modifier.semantics { selected = isMoved && g.id == current?.id }
                )
            }
        }
    }
}

@Composable
private fun CheckSlot(on: Boolean, accent: Color) {
    Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
        if (on) Icon(Icons.Filled.Check, null, tint = accent, modifier = Modifier.size(18.dp))
    }
}

/** A quiet check with an explicit active label for screen readers. */
@Composable
fun ActiveModelBadge(accent: Color) {
    Icon(Icons.Filled.Check, L.common.active, tint = accent, modifier = Modifier.size(19.dp))
}
