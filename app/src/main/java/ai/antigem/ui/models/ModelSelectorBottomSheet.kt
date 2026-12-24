package ai.antigem.ui.models

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.AgyQuotaGroups
import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ModelFamily
import ai.antigem.domain.model.ModelGroupPrefs
import ai.antigem.domain.model.ModelQuota
import ai.antigem.domain.model.QuotaWindowUi
import ai.antigem.domain.model.QuotaAgent
import ai.antigem.domain.model.QuotaGroup
import ai.antigem.domain.model.QuotaSummaryResponse
import ai.antigem.theme.QuotaAmber
import ai.antigem.theme.QuotaGreen
import ai.antigem.theme.QuotaRed
import ai.antigem.ui.components.AgyAccent
import ai.antigem.ui.components.ClaudeAccent
import kotlin.math.roundToInt
import ai.antigem.i18n.L

/** Group tiers under the base model name and carry the compatible tier on selection. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgyModelPicker(
    selectedModelId: String,
    availableModels: List<AiModel>,
    quotas: List<ModelQuota>,
    quotaSummary: QuotaSummaryResponse? = null,
    isRefreshing: Boolean = false,
    isRunning: Boolean = false,
    onRefresh: () -> Unit = {},
    onSelectModel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val confirmChoice = ai.antigem.ui.components.rememberChatConfirmation()
    val context = LocalContext.current
    remember { ModelGroupPrefs.init(context) }
    val overrides by ModelGroupPrefs.overrides(QuotaAgent.AGY).collectAsState()
    val search = rememberTextFieldState()
    val query = search.text.toString()
    val pick: (String) -> Unit = { id ->
        if (isRunning) {
            android.widget.Toast.makeText(context, L.models.modelSelectorBottom.waitForReply, android.widget.Toast.LENGTH_SHORT).show()
        } else {
            onSelectModel(id)
            confirmChoice()
            onDismiss()
        }
    }

    val groups = remember(quotaSummary) { AgyQuotaGroups.groups(quotaSummary) }
    val families = remember(availableModels) { groupModelsByBaseName(availableModels) }
    val current = remember(families, selectedModelId) {
        families.firstOrNull { family -> family.variants.any { it.model.id == selectedModelId } }
    }
    val active = current?.variants?.firstOrNull { it.model.id == selectedModelId }
    val currentLevel = active?.let { it.model.levelKey.ifBlank { it.tierLabel } }.orEmpty()
    val sections = remember(groups, families, overrides) {
        if (groups.isEmpty()) {
            listOf(AgySection(null, families))
        } else {
            val byGroup = families.groupBy { AgyQuotaGroups.groupOf(it.variants.first().model, groups, overrides)?.id }
            groups.mapNotNull { g -> byGroup[g.id]?.let { AgySection(g, it) } } +
                listOfNotNull(byGroup[null]?.let { AgySection(null, it) })
        }
    }
    val shown = remember(sections, query) {
        val term = query.trim()
        if (term.isEmpty()) sections else sections.mapNotNull { section ->
            val matches = if (section.group?.title?.contains(term, true) == true) section.families
                else section.families.filter { it.matchesSearch(term) }
            if (matches.isEmpty()) null else section.copy(families = matches)
        }
    }
    val quotaById = remember(quotas) { quotas.associateBy { it.modelId } }
    val currentGroup = sections.firstOrNull { current != null && current in it.families }?.group
    val summary = currentGroup?.takeIf { it.headerWindows.isNotEmpty() }?.let { ModelUsage(it.title, it.headerWindows) }
        ?: quotaById[selectedModelId]?.let { ModelUsage(current?.baseName ?: L.claude.chatControls.usage, it.pickerWindows()) }
    ModelPickerPanel(
        agent = AgentKind.AGY, search = search,
        detail = if (ai.antigem.data.agent.agy.AgyProvider.enabled()) L.agyProvider.active
            else if (availableModels.isNotEmpty()) L.models.quotaGroupUi.countModels(families.size) else L.models.modelSelectorBottom.noModelsLoaded,
        refreshing = isRefreshing,
        onRefresh = onRefresh
    ) {
        val selectedRow = selectedModelRow(shown.map { it.families }) { it.baseId == current?.baseId }
        ModelResults(selectedRow, query, "", null, summary) {
            if (availableModels.isEmpty()) item("no_models") { NoModelsCard() }
            if (availableModels.isNotEmpty() && shown.isEmpty()) item("empty") { NoModelMatches() }
            shown.forEach { section ->
                val accent = section.group?.let(::agyGroupColor) ?: AgyAccent
                item(key = "h_${section.group?.id ?: "_none"}") {
                    QuotaGroupHeader(
                        title = section.group?.title ?: L.common.models,
                        accent = accent,
                        count = section.families.size,
                        windows = section.group?.takeUnless { it.id == currentGroup?.id }?.headerWindows.orEmpty(),
                        modifier = Modifier.animateItem()
                    )
                }
                items(section.families, key = { "m_${it.baseId}" }) { family ->
                    AgyModelCard(
                        family = family,
                        selectedModelId = selectedModelId,
                        currentLevel = currentLevel,
                        quotas = if (section.group == null && family != current) quotaById else emptyMap(),
                        accent = accent,
                        onSelect = pick,
                        modifier = Modifier.padding(vertical = 1.dp).animateItem()
                    )
                }
            }
        }
    }
}

private data class AgySection(val group: QuotaGroup?, val families: List<SubGroupedModel>)

private fun agyGroupColor(g: QuotaGroup): Color = when {
    g.id == "argon" || g.title.contains("argon", ignoreCase = true) -> Color(0xFF9B6BDF)
    g.id == "claude_gpt" || g.title.contains("claude", ignoreCase = true) || g.title.contains("gpt", ignoreCase = true) -> ClaudeAccent
    g.id == "gemini" || g.title.contains("gemini", ignoreCase = true) -> AgyAccent
    else -> Color(0xFF14B8A6)
}

@Composable
private fun NoModelsCard() {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = ai.antigem.theme.AppColors.card,
        modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
    ) {
        Column(Modifier.padding(18.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(L.models.modelSelectorBottom.noModelsLoaded2, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(2.dp))
            Text(
                L.models.modelSelectorBottom.connectYourGoogleAccountInSettings,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

private fun ModelQuota.pickerWindows(): List<QuotaWindowUi> = listOfNotNull(
    remainingFraction?.let { QuotaWindowUi("5h", it, resetTime, resetCountdown, pillOneDecimal) },
    weeklyRemainingFraction?.let { QuotaWindowUi("7d", it, countdown = weeklyResetCountdown, oneDecimal = pillOneDecimal) }
)

@Composable
private fun AgyModelCard(
    family: SubGroupedModel,
    selectedModelId: String,
    currentLevel: String,
    quotas: Map<String, ModelQuota>,
    accent: Color,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isActive = family.variants.any { it.model.id == selectedModelId }
    val target = family.pickVariant(selectedModelId, currentLevel)
    Surface(
        onClick = { onSelect(target.model.id) },
        shape = RoundedCornerShape(14.dp),
        color = if (isActive) accent.copy(alpha = .11f) else Color.Transparent,
        border = if (isActive) BorderStroke(1.dp, accent.copy(alpha = .32f)) else null,
        // TalkBack: "Selected" / "Not selected"
        modifier = modifier.fillMaxWidth().semantics { this.selected = isActive }
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        family.baseName,
                        fontSize = 14.sp,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (family.description.isNotBlank()) {
                        Text(
                            family.description,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isActive) {
                    Spacer(Modifier.width(8.dp))
                    ActiveModelBadge(accent)
                }
            }
            quotas[target.model.id]?.pickerWindows()?.forEach { window ->
                QuotaMeter(window, Modifier.padding(top = 5.dp))
            }
        }
    }
}

private fun tierRank(label: String): Int = when (label.lowercase()) {
    "minimal", "extra low" -> 0
    "low" -> 1
    "medium", "med" -> 2
    "high" -> 3
    "xhigh", "extra high" -> 4
    "max" -> 5
    else -> 6
}

/** The variant with the chat's current thinking [level] (its id, "high", or its name), if the model has it. */
private fun variantWithLevel(variants: List<ModelVariant>, level: String): ModelVariant? =
    level.takeIf { it.isNotBlank() }?.let { l ->
        variants.firstOrNull { it.model.levelKey.equals(l, ignoreCase = true) } ?: variants.firstOrNull { it.tierLabel.equals(l, ignoreCase = true) }
    }

/** Tapping a card (not a tier) picks the server's default tier, else Medium, else the first. */
private fun defaultVariant(variants: List<ModelVariant>): ModelVariant =
    variants.firstOrNull { it.model.isDefault } ?: variants.firstOrNull { tierRank(it.model.levelKey.ifBlank { it.tierLabel }) == 2 } ?: variants.first()

/** One model's tier (High, Medium, Low) as a selectable variant. */
data class ModelVariant(
    val model: AiModel,
    val tierLabel: String
)

/** A model with all its thinking tiers. */
data class SubGroupedModel(
    val baseId: String,
    val baseName: String,
    val description: String,
    val family: ModelFamily,
    val variants: List<ModelVariant>
)

internal fun SubGroupedModel.matchesSearch(term: String): Boolean =
    baseName.contains(term, true) || variants.any {
        it.model.id.contains(term, true) || it.model.displayName.contains(term, true) || it.model.description.contains(term, true)
    }

internal fun SubGroupedModel.pickVariant(selectedId: String, level: String): ModelVariant =
    variants.firstOrNull { it.model.id == selectedId } ?: variantWithLevel(variants, level) ?: defaultVariant(variants)

internal fun groupModelsByBaseName(models: List<AiModel>): List<SubGroupedModel> {
    val map = LinkedHashMap<String, MutableList<AiModel>>()
    for (model in models) map.getOrPut(AgyQuotaGroups.modelKey(model)) { mutableListOf() }.add(model)

    return map.map { (baseId, modelList) ->
        val first = modelList.first()
        val cleanBaseName = first.baseName.ifBlank {
            first.displayName.replace(Regex("\\s*\\((High|Medium|Low|Med|Thinking)\\)", RegexOption.IGNORE_CASE), "").trim()
        }
        val variants = modelList.map { m ->
            val label = m.tier?.ifBlank { null } ?: m.levelKey.ifBlank { null } ?: when {
                m.key.endsWith("-high", ignoreCase = true) || m.id.endsWith("-high", ignoreCase = true) || m.displayName.contains("High", ignoreCase = true) -> "High"
                m.key.endsWith("-medium", ignoreCase = true) || m.key.endsWith("-med", ignoreCase = true) || m.id.endsWith("-medium", ignoreCase = true) || m.displayName.contains("Medium", ignoreCase = true) -> "Medium"
                m.key.endsWith("-low", ignoreCase = true) || m.id.endsWith("-low", ignoreCase = true) || m.displayName.contains("Low", ignoreCase = true) -> "Low"
                else -> ""
            }
            ModelVariant(m, if (label.equals("Med", ignoreCase = true)) "Medium" else label)
        }
        SubGroupedModel(
            baseId = baseId,
            baseName = cleanBaseName,
            description = first.description,
            family = first.family,
            variants = variants.distinctBy { it.model.id }.sortedBy { tierRank(it.model.levelKey.ifBlank { it.tierLabel }) }
        )
    }
}

/**
 * Helpers to format clean, modern quota lines like "5h · 15% · 2h 4m" and "Weekly · 85% · 3d 21h".
 */
fun formatCleanCountdown(isoString: String?, rawCountdown: String? = null): String {
    if (!isoString.isNullOrBlank()) {
        try {
            val clean = isoString.substringBefore('.').substringBefore('Z')
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val target = sdf.parse(clean)?.time
            if (target != null) {
                val diffMs = target - System.currentTimeMillis()
                if (diffMs <= 0) return L.common.ready
                val totalMins = diffMs / (1000 * 60)
                val days = totalMins / (60 * 24)
                val hours = (totalMins % (60 * 24)) / 60
                val mins = totalMins % 60
                return when {
                    days > 0 && hours > 0 -> L.models.modelSelectorBottom.daysDHoursH(days, hours)
                    days > 0 -> L.models.modelSelectorBottom.daysD(days)
                    hours > 0 && mins > 0 -> L.models.modelSelectorBottom.hoursHMinsM(hours, mins)
                    hours > 0 -> L.models.modelSelectorBottom.hoursH(hours)
                    else -> L.models.modelSelectorBottom.minsM(mins)
                }
            }
        } catch (_: Exception) {}
    }
    if (!rawCountdown.isNullOrBlank()) {
        return rawCountdown.removePrefix("Resets in ").removePrefix("Reset in ").removePrefix("• ").trim()
    }
    return ""
}

fun buildQuotaSummaryLine(
    windowLabel: String,
    fraction: Float?,
    resetTime: String?,
    rawCountdown: String?
): String? {
    if (fraction == null) return null
    val pct = (fraction * 100f).roundToInt().coerceIn(0, 100)
    val time = formatCleanCountdown(resetTime, rawCountdown)
    return if (time.isNotBlank()) {
        "$windowLabel · $pct% · $time"
    } else {
        "$windowLabel · $pct%"
    }
}

@Composable
fun QuotaBadgeChip(
    text: String,
    fraction: Float?,
    modifier: Modifier = Modifier
) {
    val pct = fraction?.let { (it * 100f).roundToInt().coerceIn(0, 100) } ?: 100
    val dotColor = when {
        pct > 50 -> QuotaGreen
        pct > 20 -> QuotaAmber
        else -> QuotaRed
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                letterSpacing = 0.1.sp
            )
        }
    }
}
