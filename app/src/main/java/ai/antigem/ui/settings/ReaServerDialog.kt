@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.rea.ReaManager
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.components.bouncyVerticalScroll
import ai.antigem.ui.components.mergedIntoRow
import kotlinx.coroutines.launch
import ai.antigem.i18n.L

/**
 * The REA preset of every agent's MCP settings (Antigravity, Claude Code, OpenCode, Codex): adds or updates an REA MCP server.
 * The user chooses how the agent sees REA's tools (on demand through four small gateway tools, or every tool
 * directly), which tools it may use (tool groups or all), and in on-demand mode which groups to offer directly as
 * well; each choice shows what it does and what it costs in context per request.
 *
 * Agent-neutral: [existing] are this agent's REA servers (name → env), [takenNames] all its server names. [onSave]
 * gets the name and env; the page saves a stdio server with the command [ReaManager.LAUNCHER] in its own format.
 * [canReplace]: the agent can update a server in place (otherwise an existing name must be removed first).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaServerDialog(
    agent: String,
    existing: Map<String, Map<String, String>>,
    takenNames: Set<String>,
    canReplace: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, env: Map<String, String>) -> Unit,
    onOpenRea: (() -> Unit)? = null,
    onOpenGroups: (() -> Unit)? = null
) {
    val context = LocalContext.current
    if (LocalSettingsReady.current) LaunchedEffect(Unit) {
        ReaManager.init(context)
        ReaManager.refreshPage().join()
    }
    val state by ReaManager.state.collectAsState()
    // Opens on the agent's first REA server (to change it) or a free name for a new one
    var name by rememberSaveable { mutableStateOf(existing.keys.firstOrNull() ?: generateSequence(1) { it + 1 }.map { if (it == 1) "rea" else "rea-$it" }.first { it !in takenNames }) }
    val current = existing[name]
    var changed by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf(ReaManager.Mode.ON_DEMAND) }
    var allTools by rememberSaveable { mutableStateOf(false) }
    val chosen = rememberSetupChoices<String>()
    val direct = rememberSetupChoices<String>()
    var fullSchemas by rememberSaveable { mutableStateOf(false) }
    // Load the settings of the REA server the name points at; a new name starts from the recommended settings
    var loadedFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(name, state.ready, state.groups) {
        if (!state.ready || loadedFor == name) return@LaunchedEffect
        if (existing[name] == null && state.groups.isEmpty()) return@LaunchedEffect
        val env = existing[name]
        if (env == null && loadedFor != null) return@LaunchedEffect // typing a new name keeps the choices made
        chosen.clear(); direct.clear()
        if (env != null) {
            mode = ReaManager.modeOf(env)
            val groups = ReaManager.groupsOf(env)
            allTools = groups.isEmpty()
            chosen.addAll(groups)
            direct.addAll(ReaManager.directGroupsOf(env))
            fullSchemas = ReaManager.fullOutputSchemas(env)
        } else {
            // New server: on demand costs the same whatever it allows, so allow every group that works without
            // extra engines (the decompiler session needs Ghidra/IDA/Hopper/Kuna)
            mode = ReaManager.Mode.ON_DEMAND
            allTools = false
            chosen.addAll(state.groups.map { it.id }.filter { it != "decompiler" })
            fullSchemas = false
        }
        loadedFor = name
    }
    val initialGroups = current?.let { ReaManager.groupsOf(it) }
    val nameError = when {
        name.isBlank() -> L.settings.rea.enterAName
        !Regex("[A-Za-z0-9_-]+").matches(name) -> L.settings.rea.lettersDigitsAndOnly
        current == null && name in takenNames -> L.settings.rea.anotherServerHasThisName
        current != null && !canReplace -> L.settings.rea.alreadyAddedToChangeItRemove
        else -> null
    }
    val scope = if (allTools) listOf("all") else chosen.toList()
    val directIds = direct.filter { allTools || it in chosen }
    val usable = state.toolsFor(scope).size
    val directCount = state.toolsFor(scope).intersect(if (directIds.isEmpty()) emptySet() else state.toolsFor(directIds)).size
    val onDemandTokens = state.serverTokens(ReaManager.Mode.ON_DEMAND, scope, directIds, fullSchemas)
    val directTokens = state.serverTokens(ReaManager.Mode.DIRECT, scope, emptyList(), fullSchemas)
    val tokens = if (mode == ReaManager.Mode.ON_DEMAND) onDemandTokens else directTokens
    fun tk(t: Int?) = t?.let { L.settings.shell.tokens(formatTokens(it)) } ?: L.settings.rea.sizeUnknownUntilReaIsInstalled
    val dialogScroll = rememberScrollState()
    val scrollScope = rememberCoroutineScope()

    if (!LocalSettingsReady.current) return
    val dismiss = toolDismiss(changed, close = onDismiss)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (current != null && canReplace) L.settings.rea.reaServerNameAgent(name, agent) else L.settings.rea.addReaToAgent(agent)) },
        text = {
            // The dialog has more than fits on a screen: a scrollbar, a fade at the bottom and a "More options
            // below" button make that visible, so the choices further down are not missed
            Column {
            Box(Modifier.weight(1f, fill = false).scrollIndicator(dialogScroll, AlertDialogDefaults.containerColor)) {
            Column(
                Modifier.bouncyVerticalScroll(dialogScroll).padding(end = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!state.usable) {
                    Text(L.settings.rea.reaIsNotInstalledYetSet, fontSize = 12.5.sp, color = Amber)
                    if (onOpenRea != null) OutlinedButton(onClick = onOpenRea) { Text(L.settings.rea.openReaSetup) }
                }
                if (ai.antigem.data.preferences.AuthPreferences.currentRemoteMode) {
                    Text(
                        L.settings.rea.serverModeIsOnAgentsStart,
                        fontSize = 12.5.sp, color = Amber
                    )
                }
                OutlinedTextField(
                    value = name, onValueChange = { changed = true; name = it.trim() }, singleLine = true,
                    label = { Text(L.settings.rea.serverName) }, isError = nameError != null,
                    supportingText = {
                        Text(nameError ?: if (current != null) L.settings.rea.changesTheExistingReaServerName(name) else if (existing.isNotEmpty()) L.settings.rea.aNewReaServerTypeAn(existing.keys.joinToString()) else L.settings.rea.aNewReaServer)
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(L.settings.rea.howTheAgentSeesReasTools, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                ModeCard(
                    selected = mode == ReaManager.Mode.ON_DEMAND,
                    title = L.settings.rea.onDemand,
                    badge = L.common.recommended,
                    cost = tk(onDemandTokens),
                    text = L.settings.rea.theAgentGets4SmallTools
                ) { changed = true; mode = ReaManager.Mode.ON_DEMAND }
                ModeCard(
                    selected = mode == ReaManager.Mode.DIRECT,
                    title = L.settings.rea.directly,
                    badge = null,
                    cost = tk(directTokens),
                    text = L.settings.rea.everyAllowedToolIsANormal
                ) { changed = true; mode = ReaManager.Mode.DIRECT }

                Text(L.settings.rea.toolsTheAgentMayUse, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().selectable(!allTools, role = Role.RadioButton) { changed = true; allTools = false }) {
                    RadioButton(selected = !allTools, onClick = null, modifier = Modifier.padding(12.dp)); Text(L.settings.rea.chosenToolGroups, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().selectable(allTools, role = Role.RadioButton) { changed = true; allTools = true }) {
                    RadioButton(selected = allTools, onClick = null, modifier = Modifier.padding(12.dp)); Text(L.settings.shell.allTools(state.allToolNames.size), fontSize = 13.sp)
                }
                if (!allTools) {
                    if (state.groups.isEmpty()) {
                        Hint(L.settings.rea.noToolGroupsYetDownloadThe)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            state.groups.forEach { g ->
                                FilterChip(
                                    selected = g.id in chosen,
                                    onClick = { changed = true; if (g.id in chosen) chosen.remove(g.id) else chosen.add(g.id) },
                                    label = {
                                        val cost = if (mode == ReaManager.Mode.DIRECT) state.tokensFor(listOf(g.id))?.let { L.settings.shell.toolCost(formatTokens(it)) }.orEmpty() else ""
                                        Text(L.settings.shell.toolsCost(g.name, g.tools.size, cost), fontSize = 12.sp)
                                    }
                                )
                            }
                        }
                        Hint(
                            if (mode == ReaManager.Mode.ON_DEMAND) L.settings.rea.onDemandAllowingMoreGroupsCosts
                            else L.settings.rea.directlyEachGroupAddsItsSize
                        )
                        val missing = (initialGroups.orEmpty() + chosen + direct).distinct().filter { id -> state.groups.none { it.id == id } }
                        if (missing.isNotEmpty()) Text(L.settings.rea.removedGroupsStillNamedHereJointostring(missing.joinToString()), fontSize = 11.5.sp, color = Amber)
                        if (onOpenGroups != null) TextButton(onClick = onOpenGroups, contentPadding = PaddingValues(0.dp)) { Text(L.settings.rea.editToolGroups, fontSize = 12.5.sp) }
                    }
                }

                if (mode == ReaManager.Mode.ON_DEMAND) {
                    Text(L.settings.rea.alsoOfferDirectlyOptional, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Hint(L.settings.rea.forGroupsTheAgentUsesAll)
                    val offerable = state.groups.filter { allTools || it.id in chosen }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        offerable.forEach { g ->
                            FilterChip(
                                selected = g.id in direct,
                                onClick = { changed = true; if (g.id in direct) direct.remove(g.id) else direct.add(g.id) },
                                label = {
                                    val cost = state.tokensFor(listOf(g.id))?.let { L.settings.shell.addedCost(formatTokens(it)) }.orEmpty()
                                    Text(L.settings.shell.groupCost(g.name, cost), fontSize = 12.sp)
                                }
                            )
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(L.settings.rea.valueOfContextPerRequest(tk(tokens).replaceFirstChar { it.uppercase() }), fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Text(
                            if (mode == ReaManager.Mode.ON_DEMAND) (if (directCount > 0) L.settings.rea.countToolsUsableDirectcountOffered(usable, directCount) else L.settings.rea.countToolsUsableAllThroughThe(usable))
                            else L.settings.rea.usableToolsEachOneAnMcp(usable),
                            fontSize = 12.sp
                        )
                        if (mode == ReaManager.Mode.ON_DEMAND && directTokens != null) {
                            Text(L.settings.rea.directlyTheSameToolsWouldCost(tk(directTokens)), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                        }
                        if (tokens != null && tokens > 40_000) Text(L.settings.rea.thatIsALotAgentsGet, fontSize = 11.5.sp, color = Amber)
                    }
                }
                Row(verticalAlignment = Alignment.Top, modifier = Modifier.clickable { changed = true; fullSchemas = !fullSchemas }.semantics { role = Role.Checkbox; toggleableState = ToggleableState(fullSchemas) }) {
                    Checkbox(checked = fullSchemas, onCheckedChange = null, modifier = Modifier.mergedIntoRow())
                    Column(Modifier.padding(top = 12.dp)) {
                        Text(L.settings.rea.fullOutputSchemas, fontSize = 13.sp)
                        Text(
                            L.settings.rea.describesTheShapeOfEveryRea(ReaManager.FULL_SCHEMA_FACTOR),
                            fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                    }
                }
                Hint(L.settings.rea.changesApplyWhenTheServerRestarts)
            }
            }
            if (dialogScroll.canScrollForward) {
                TextButton(
                    onClick = { scrollScope.launch { dialogScroll.animateScrollTo(dialogScroll.maxValue) } },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Icon(Icons.Outlined.KeyboardDoubleArrowDown, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text(L.settings.rea.moreOptionsBelow, fontSize = 12.5.sp)
                }
            }
            }
        },
        confirmButton = {
            TextButton(
                enabled = state.ready && nameError == null && (allTools || chosen.isNotEmpty()),
                onClick = {
                    onSave(
                        name,
                        ReaManager.serverEnv(
                            if (allTools) emptyList() else chosen.toList(), fullSchemas, mode,
                            directGroups = if (mode == ReaManager.Mode.ON_DEMAND) directIds else emptyList(),
                            base = current.orEmpty()
                        )
                    )
                }
            ) { Text(L.common.save) }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(L.common.cancel) } }
    )
}

/** One choice of how the agent sees the tools: a selectable card with what it does and what it costs. */
@Composable
private fun ModeCard(selected: Boolean, title: String, badge: String?, cost: String, text: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f),
        border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(end = 10.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected = selected, onClick = onClick)
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    badge?.let { Pill(it, QuotaGreen) }
                }
                Text(L.settings.rea.costPerRequest(cost), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary)
                Text(text, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            }
        }
    }
}

/**
 * Compose has no scrollbar of its own: draws a thin thumb on the right of a scrolling area and fades its bottom edge
 * into [background] while there is more below, so it is clear the content continues.
 */
internal fun Modifier.scrollIndicator(state: ScrollState, background: Color): Modifier = drawWithContent {
    drawContent()
    val max = state.maxValue
    if (max <= 0 || max == Int.MAX_VALUE) return@drawWithContent
    if (state.canScrollForward) {
        val fade = 36.dp.toPx()
        drawRect(
            brush = Brush.verticalGradient(listOf(background.copy(alpha = 0f), background), startY = size.height - fade, endY = size.height),
            topLeft = Offset(0f, size.height - fade),
            size = Size(size.width, fade)
        )
    }
    val track = size.height - 8.dp.toPx()
    val thumbH = (track * size.height / (size.height + max)).coerceAtLeast(24.dp.toPx())
    val thumbY = 4.dp.toPx() + (track - thumbH) * state.value / max
    val thumbW = 4.dp.toPx()
    drawRoundRect(
        color = Color.Gray.copy(alpha = 0.55f),
        topLeft = Offset(size.width - thumbW, thumbY),
        size = Size(thumbW, thumbH),
        cornerRadius = CornerRadius(thumbW / 2)
    )
}

