package ai.antigem.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.context.GlobalContext
import ai.antigem.data.render.RenderBundle
import ai.antigem.data.render.RenderComponent
import ai.antigem.theme.QuotaGreen
import ai.antigem.ui.components.MarkdownBlockView
import ai.antigem.ui.settings.components.settingsScroll
import ai.antigem.ui.components.mergedIntoRow
import ai.antigem.ui.components.parseMarkdownBlocks
import ai.antigem.ui.components.toggleRowSemantics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.components.LocalTalkBackOn
import ai.antigem.ui.components.a11yMinTouchTarget

import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.outlined.Description
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*

@Composable
internal fun StemRenderingScreen(section: SettingsSection, open: (SettingsSection) -> Unit) {
    val context = LocalContext.current
    remember(context) { RenderBundle.init(context) }
    val installed by RenderBundle.installed.collectAsState()
    val active by RenderBundle.active.collectAsState()
    var format by rememberSaveable { mutableStateOf(RenderComponent.CHEM) }
    var guide by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().settingsScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsGap)) {
        when (section) {
            SettingsSection.STEM_BUNDLE -> BundleSettings(installed)
            SettingsSection.STEM_INSTRUCTIONS -> AgentInstructions()
            else -> {
                SettingsPreview {
                    Text(format.title, style = MaterialTheme.typography.titleSmall)
                    DiagramSample(format, format in active)
                }
                listOf(false, true).forEach { bundled ->
                    Column {
                        if (!bundled) SearchableSetting(SettingsSection.STEM_RENDERING, L.settings.stemRendering.whatToUse,
                            keywords = "STEM chemistry graphs geometry physics mermaid") {
                            SettingsGroupLabel(L.settings.stemRendering.whatToUse)
                        } else SettingsGroupLabel(L.settings.personal.bundle)
                        SettingsCardRow {
                            RenderComponent.entries.filter { it.fromBundle == bundled }.forEachIndexed { i, c ->
                                if (i > 0) SettingsRule()
                                val target = when (c) {
                                    RenderComponent.CHEM -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.chemicalEquations)
                                    RenderComponent.SMILES -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.moleculeStructures)
                                    RenderComponent.FUNCTION_PLOT -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.functionPlots)
                                    RenderComponent.JSXGRAPH -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.interactiveGeometry)
                                    RenderComponent.MATTER -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.physicsSimulations)
                                    RenderComponent.TIKZ -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.tikzCircuitsFigures)
                                    RenderComponent.MERMAID -> Modifier.searchableSetting(SettingsSection.STEM_RENDERING, L.render.bundle.offlineMermaid)
                                }
                                Box(target) {
                                    SettingsSwitch(c.title, c in active, {
                                        format = c
                                        RenderBundle.setEnabled(c, it)
                                    }, enabled = !bundled || installed,
                                        hint = if (bundled && !installed) L.settings.stemRendering.libraryVersionNeedsTheBundle(c.library, c.version) else null)
                                }
                            }
                        }
                    }
                }
                SettingsRowGroup(listOf(
                    SettingsRowItem(Icons.Outlined.CloudDownload, ai.antigem.ui.settings.home.homeAccents()[1], SettingsSection.STEM_BUNDLE.title) { open(SettingsSection.STEM_BUNDLE) },
                    SettingsRowItem(Icons.Outlined.Description, ai.antigem.ui.settings.home.homeAccents()[4], SettingsSection.STEM_INSTRUCTIONS.title) { open(SettingsSection.STEM_INSTRUCTIONS) },
                    SettingsRowItem(Icons.AutoMirrored.Outlined.MenuBook, ai.antigem.ui.settings.home.homeAccents()[0],
                        L.settings.stemRendering.guideSyntaxAndLiveExamples) { guide = true }
                ))
            }
        }
    }
    if (guide && LocalSettingsReady.current) StemGuideDialog(format, active) { guide = false }
}

private fun RenderComponent.syntax() = when (this) {
    RenderComponent.CHEM -> "\\ce{2H2 + O2 -> 2H2O}"
    RenderComponent.SMILES -> "C1CCCCC1"
    RenderComponent.FUNCTION_PLOT -> "y = x²"
    RenderComponent.JSXGRAPH -> "A(0,0), B(1,2), C(3,0)"
    RenderComponent.MATTER -> "Bodies.circle(100, 40, 12)"
    RenderComponent.TIKZ -> "\\draw (0,0) rectangle (2,1);"
    RenderComponent.MERMAID -> "graph LR; A --> B"
}

@Composable
private fun DiagramSample(format: RenderComponent, enabled: Boolean) {
    val ink = MaterialTheme.colorScheme.primary
    Text(format.syntax(), fontFamily = FontFamily.Monospace)
    if (!enabled) return
    if (format == RenderComponent.CHEM) Text("2H₂ + O₂ → 2H₂O", style = MaterialTheme.typography.titleLarge)
    else Canvas(Modifier.fillMaxWidth().height(68.dp)) {
        val u = minOf(size.width / 5, size.height / 2.6f)
        fun p(x: Float, y: Float) = center + Offset(x*u,y*u)
        val pen = 2.dp.toPx()
        fun line(a: Offset, b: Offset) = drawLine(ink, a, b, pen)
        when (format) {
            RenderComponent.SMILES -> {
                fun point(i: Int) = p(kotlin.math.cos(i*Math.PI/3).toFloat(), kotlin.math.sin(i*Math.PI/3).toFloat())
                repeat(6) { line(point(it), point(it+1)) }
            }
            RenderComponent.FUNCTION_PLOT -> {
                line(p(-2f,1f),p(2f,1f)); line(p(0f,1f),p(0f,-1f))
                fun plot(x: Float) = p(x,1f-x*x)
                repeat(56) { line(plot((it-28)/20f), plot((it-27)/20f)) }
            }
            RenderComponent.JSXGRAPH -> {
                val points = listOf(p(-1.5f,1f),p(-.5f,-1f),p(1.5f,1f))
                points.forEachIndexed { i, a -> line(a,points[(i+1)%3]); drawCircle(ink,pen*2,a) }
            }
            RenderComponent.MATTER -> {
                drawCircle(ink,u*.48f,p(0f,-.5f)); line(p(-1.6f,1f),p(1.6f,1f))
            }
            RenderComponent.TIKZ -> drawRect(ink,p(-1.5f,-.75f),androidx.compose.ui.geometry.Size(3*u,1.5f*u),style=Stroke(pen))
            RenderComponent.MERMAID -> {
                listOf(-1.5f,1.5f).forEach { drawCircle(ink,.6f*u,p(it,0f),style=Stroke(pen)) }
                line(p(-.9f,0f),p(.9f,0f)); line(p(.9f,0f),p(.55f,.3f)); line(p(.9f,0f),p(.55f,-.3f))
            }
            else -> Unit
        }
    }
}

@Composable
private fun BundleSettings(installed: Boolean) {
    val context = LocalContext.current
    val status by RenderBundle.status.collectAsState()
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(-1L) }
    var cacheTick by remember { mutableIntStateOf(0) }
    if (LocalSettingsReady.current) LaunchedEffect(installed, cacheTick) {
        cacheBytes = withContext(Dispatchers.IO) { RenderBundle.cacheSizeBytes() }
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    SettingsPreview(label = L.settings.alpha.storage) {
        Text(RenderBundle.BUNDLE_TAG + " · " + if (installed) L.common.installed else L.common.notInstalled)
        Text(L.settings.stemRendering.downloadBundle + " · " + mb(RenderBundle.BUNDLE_SIZE))
        Text(L.settings.alpha.cache + " · " + mb(cacheBytes))
    }
    SearchableSetting(SettingsSection.STEM_BUNDLE, L.settings.stemRendering.offlineBundle, keywords = "download remove tikz cache libraries") {
        SettingsCardRow {
            Column(Modifier.padding(16.dp)) {
                Text(L.settings.stemRendering.offlineBundle, style = MaterialTheme.typography.titleMedium)
                Text(L.settings.stemRendering.heavyOnThePhoneEachDiagram, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                when (val s = status) {
                    is RenderBundle.Status.Downloading -> {
                        val fraction = if (s.total > 0) (s.done.toFloat() / s.total).coerceIn(0f, 1f) else 0f
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(L.settings.stemRendering.downloadingMbOfMb2(mb(s.done), mb(if (s.total > 0) s.total else RenderBundle.BUNDLE_SIZE)), fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
                            TextButton(modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.common.cancel), onClick = { RenderBundle.cancel() }) { Text(L.common.cancel) }
                        }
                    }
                    RenderBundle.Status.Extracting -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        Text(L.settings.stemRendering.unpacking, fontSize = 12.sp, color = muted)
                    }
                    else -> {
                        if (s is RenderBundle.Status.Failed) {
                            Text(s.message, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.height(6.dp))
                        }
                        if (installed) {
                            Column {
                                TextButton(modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.common.remove), onClick = { confirmRemove = true }) { Text(L.common.remove) }
                                Spacer(Modifier.width(8.dp))
                                TextButton(
                                    modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.settings.alpha.clearCache),
                                    onClick = { RenderBundle.clearCache(); cacheTick++ },
                                    enabled = cacheBytes > 0
                                ) { Text(L.settings.alpha.clearCache) }
                            }
                        } else {
                            Button(modifier = Modifier.searchableSetting(SettingsSection.STEM_BUNDLE, L.settings.stemRendering.downloadBundle), onClick = { RenderBundle.download(context) }) {
                                Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (s is RenderBundle.Status.Failed) L.common.tryAgain else L.settings.stemRendering.downloadBundle)
                            }
                        }
                    }
                }
            }
        }

    }
    ai.antigem.ui.settings.search.searchDependency(true, "settings.stemRendering.offlineBundle", L.settings.stemRendering.offlineBundle) {
        when (it) {
            "common.cancel" -> status !is RenderBundle.Status.Downloading
            "settings.alpha.clearCache", "common.remove" -> !installed
            "settings.stemRendering.downloadBundle" -> installed || status !is RenderBundle.Status.Idle
            else -> false
        }
    }
    if (confirmRemove && LocalSettingsPresented.current) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text(L.settings.stemRendering.removeTheBundle) },
            text = { Text(L.settings.stemRendering.blocksThatNeedItShowAs) },
            confirmButton = {
                TextButton(onClick = { RenderBundle.remove(); confirmRemove = false; cacheTick++ }) { Text(L.common.remove) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(L.common.cancel) } }
        )
    }
}

private fun mb(bytes: Long): String = if (bytes < 0) L.settings.alpha.unknown else
    L.settings.alpha.megabytes("%.1f".format(bytes / 1_048_576.0))

@Composable
private fun AgentInstructions() {
    val tell by RenderBundle.tellAgents.collectAsState()
    val active by RenderBundle.active.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingsCardRow {
        SearchableSetting(SettingsSection.STEM_INSTRUCTIONS, L.settings.stemRendering.tellAgentsAboutTheseBlocks,
            hint = L.settings.stemRendering.globalContextFirstMessageOfEach, keywords = "prompt instructions ai") {
            SettingsSwitch(L.settings.stemRendering.tellAgentsAboutTheseBlocks, tell, RenderBundle::setTellAgents,
                hint = L.settings.stemRendering.globalContextFirstMessageOfEach)
        }
    }
    SettingsCardRow {
        SettingsGroupLabel(L.settings.alpha.preview)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            val canRead = GlobalContext.canReadAppFiles
            val prompt = remember(active, tell, canRead) { if (tell) RenderBundle.promptSection(canReadFiles = canRead) else null }
            if (prompt == null) Text(if (tell) L.settings.stemRendering.nothingSwitchedOn else L.settings.stemRendering.offNothingIsSent)
            else {
                Text(L.settings.stemRendering.aShortListOfTheBlocks(if (canRead) L.settings.stemRendering.andWhereTheFullGuideIs else ""),
                    style = MaterialTheme.typography.bodySmall)
                SearchableSetting(SettingsSection.STEM_INSTRUCTIONS, L.settings.stemRendering.showExactlyWhatIsSent) {
                    TextButton({ expanded = !expanded }) {
                        Text(if (expanded) L.settings.stemRendering.hideTheText else L.settings.stemRendering.showExactlyWhatIsSent)
                    }
                }
                if (expanded) SelectionContainer { Text(prompt, fontFamily = FontFamily.Monospace) }
            }
            ai.antigem.ui.settings.search.searchDependency(prompt == null, "settings.stemRendering.tellAgentsAboutTheseBlocks",
                L.settings.stemRendering.tellAgentsAboutTheseBlocks) { it == "settings.stemRendering.showExactlyWhatIsSent" }
        }
    }
}

/** The guide, drawn by the chat's own renderer: every example shows as it will in a chat. */
@Composable
private fun StemGuideDialog(initial: RenderComponent, active: Set<RenderComponent>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var format by rememberSaveable { mutableStateOf(initial) }
    val chapters by produceState<List<String>>(emptyList(), context) {
        value = withContext(Dispatchers.IO) {
            try { RenderBundle.guideText(context).split("\n## ") }
            catch (_: java.io.IOException) { listOf(L.common.failed) }
        }
    }
    val chapter = chapters.getOrNull(format.ordinal + 1).orEmpty()
    val enabled = format in active
    val blocks = remember(chapter, enabled) {
        if (enabled) parseMarkdownBlocks("## " + chapter, emptyList()) else emptyList()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onDismiss, modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(36.dp)) { Icon(Icons.Default.Close, L.common.close) }
                    Spacer(Modifier.width(6.dp))
                    Text(L.settings.stemRendering.stemDiagramsGuide, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                    item {
                        SettingsCardRow {
                            CompositionLocalProvider(ai.antigem.ui.components.LocalChatOverlays provides null) {
                                SettingsChoice(L.settings.alpha.diagram, format, RenderComponent.entries.map { it to it.title }) {
                                    format = it
                                }
                            }
                            SelectionContainer { Text(format.syntax(), Modifier.padding(16.dp), fontFamily = FontFamily.Monospace) }
                            if (format !in active) Text(if (format.fromBundle && !RenderBundle.installed.value)
                                L.settings.alpha.needsBundle else L.settings.stemRendering.allOffAtFirstSwitchedOff,
                                Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (chapters.size <= 1) item { Text(chapters.firstOrNull() ?: L.common.loading) }
                    else {
                        if (enabled) items(blocks) { block ->
                            SelectionContainer { MarkdownBlockView(block = block) }
                        } else item {
                            SelectionContainer { Text(chapter, Modifier.padding(16.dp), fontFamily = FontFamily.Monospace) }
                        }
                        items(listOf(chapters.first(), chapters.last())) { reference ->
                            SelectionContainer { Text(reference, Modifier.padding(16.dp)) }
                        }
                    }
                }
            }
        }
    }
}
