package ai.antigem.desktop.render

import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import ai.antigem.i18n.L
import ai.antigem.theme.AppColors
import ai.antigem.theme.ChatMono
import ai.antigem.theme.ChatType
import ai.antigem.theme.LocalChatType
import ai.antigem.theme.SharedThemeState
import ai.antigem.ui.components.AlertType
import ai.antigem.ui.components.CARD_FOLD_DIFF_LINES
import ai.antigem.ui.components.CARD_FOLD_LINES
import ai.antigem.ui.components.ChatActionIcons
import ai.antigem.ui.components.CodeBlockCache
import ai.antigem.ui.components.DiffColors
import ai.antigem.ui.components.ERROR_DETAILS_MAX_CHARS
import ai.antigem.ui.components.ERROR_TEXT_MAX_CHARS
import ai.antigem.ui.components.LocalChatWorkspace
import ai.antigem.ui.components.LocalFileLinkHandler
import ai.antigem.ui.components.MarkdownBlock
import ai.antigem.ui.components.MemoryBlocks
import ai.antigem.ui.components.SafeLinkPolicy
import ai.antigem.ui.components.TableAlignment
import ai.antigem.ui.components.blockGap
import ai.antigem.ui.components.blockMargin
import ai.antigem.ui.components.bullet
import ai.antigem.ui.components.capErrorText
import ai.antigem.ui.components.diffView
import ai.antigem.ui.components.headLines
import ai.antigem.ui.components.highlightDiffView
import ai.antigem.ui.components.isImageFiller
import ai.antigem.ui.components.lineCount
import ai.antigem.ui.components.looksLikeUnifiedDiff
import ai.antigem.ui.components.messageInk
import ai.antigem.ui.components.messagePanel
import ai.antigem.ui.components.numberLines
import ai.antigem.ui.components.parseMarkdownBlocks
import ai.antigem.ui.components.readLanguage
import ai.antigem.ui.components.shortPath
import ai.antigem.ui.components.siteLanguage
import ai.antigem.ui.components.toolOutputPreview
import ai.antigem.ui.components.toolOutputRows
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * Recycled-row-safe UI state for rich desktop blocks (code expand, details, thinking, error details,
 * memory chips, math source toggle, multi-file app tab selection). Scoped per chat/viewer.
 */
internal class DesktopBlockUiState {
    val codeExpanded = mutableStateMapOf<String, Boolean>()
    val detailsExpanded = mutableStateMapOf<String, Boolean>()
    val thoughtsExpanded = mutableStateMapOf<String, Boolean>()
    val errorDetailsExpanded = mutableStateMapOf<String, Boolean>()
    val memoryExpanded = mutableStateMapOf<String, Boolean>()
    val mathSourceShown = mutableStateMapOf<String, Boolean>()
    val appSelectedFile = mutableStateMapOf<String, String>()
}

/**
 * Renders a pre-parsed list of [MarkdownBlock]s on Desktop with zero browser engine / WebView / JCEF.
 */
@Composable
internal fun DesktopMarkdownBlocks(
    blocks: List<MarkdownBlock>,
    messageKey: String,
    uiState: DesktopBlockUiState = remember(messageKey) { DesktopBlockUiState() },
    modifier: Modifier = Modifier,
    onOpenFullOutput: ((title: String, output: String) -> Unit)? = null,
    renderTool: (@Composable (ToolCall) -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        blocks.forEachIndexed { index, block ->
            val previous = if (index > 0) blocks[index - 1] else null
            val gap = blockGap(previous, block)
            if (gap > 0.dp) Spacer(Modifier.height(gap))
            DesktopMarkdownBlockView(
                block = block,
                blockKey = "${messageKey}_$index",
                uiState = uiState,
                onOpenFullOutput = onOpenFullOutput,
                renderTool = renderTool,
            )
        }
    }
}

@Composable
internal fun DesktopMarkdownBlockView(
    block: MarkdownBlock,
    blockKey: String,
    uiState: DesktopBlockUiState = remember(blockKey) { DesktopBlockUiState() },
    onOpenFullOutput: ((title: String, output: String) -> Unit)? = null,
    renderTool: (@Composable (ToolCall) -> Unit)? = null,
) {
    val policy = LocalDesktopRendererPolicy.current
    val rendererKey = "block:${block::class.simpleName}"
    val injectedFault = policy.injectFailure?.invoke(rendererKey)
    if (!policy.enableRichBlocks || injectedFault != null) {
        DesktopRawSourceFallbackCard(
            label = block::class.simpleName ?: "Block",
            source = rawFallbackTextOf(block),
            note = injectedFault?.message ?: L.desktopRender.rendererFallback,
            badge = L.desktopRender.rendererFallback,
            modifier = Modifier.blockMargin(4.dp),
            testTagName = "desktop-block-fallback",
        )
        return
    }

    val type = LocalChatType.current ?: ChatType.answer
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme

    when (block) {
        is MarkdownBlock.Paragraph -> {
            DesktopFormattedInlineText(
                text = if (block.indent > 0) block.text.trimStart() else block.text,
                style = type.body,
                color = ink?.body ?: colors.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (block.indent * 16).dp)
                    .blockMargin(2.dp),
            )
        }

        is MarkdownBlock.Header -> {
            DesktopFormattedInlineText(
                text = block.text,
                style = type.heading(block.level),
                color = ink?.strong ?: colors.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .blockMargin(4.dp),
            )
        }

        is MarkdownBlock.Bullet -> {
            val startPad = (block.indent * 16).dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad)
                    .blockMargin(2.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (ink != null) {
                    Text(
                        text = if (block.indent == 0) "•" else "◦",
                        style = type.body,
                        color = Color.Transparent,
                        modifier = Modifier.bullet(ink, block.indent),
                    )
                } else {
                    Text(
                        text = if (block.indent == 0) "• " else "◦ ",
                        style = type.body,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                }
                DesktopFormattedInlineText(
                    text = block.text,
                    style = type.body,
                    color = ink?.body ?: colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is MarkdownBlock.Numbered -> {
            val startPad = (block.indent * 16).dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad)
                    .blockMargin(2.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = block.number,
                    style = type.body,
                    fontWeight = FontWeight.Medium,
                    color = ink?.marker ?: colors.onSurfaceVariant,
                    modifier = Modifier.padding(end = 6.dp).widthIn(min = 20.dp),
                )
                DesktopFormattedInlineText(
                    text = block.text,
                    style = type.body,
                    color = ink?.body ?: colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is MarkdownBlock.Task -> {
            val startPad = (block.indent * 16).dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = startPad)
                    .blockMargin(2.dp),
                verticalAlignment = Alignment.Top,
            ) {
                val shape = RoundedCornerShape(4.dp)
                val checkBg = if (block.isChecked) (ink?.primary ?: colors.primary) else Color.Transparent
                val checkBorder = ink?.marker ?: colors.outline
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp, end = 8.dp)
                        .size(15.dp)
                        .clip(shape)
                        .then(
                            if (block.isChecked) Modifier.background(checkBg)
                            else Modifier.border(1.4.dp, checkBorder, shape)
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (block.isChecked) {
                        Icon(
                            rememberSymbolPainter(MiuixIcons.Symbol.Ok),
                            contentDescription = null,
                            modifier = Modifier.size(11.dp),
                            tint = colors.onPrimary,
                        )
                    }
                }
                DesktopFormattedInlineText(
                    text = block.text,
                    style = type.body,
                    color = if (block.isChecked) (ink?.secondary ?: colors.onSurfaceVariant) else (ink?.body ?: colors.onSurface),
                    strikethrough = block.isChecked,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        is MarkdownBlock.Blockquote -> {
            val railColor = ink?.rail ?: colors.primary.copy(alpha = 0.45f)
            val fillColor = ink?.quoteFill ?: colors.surfaceVariant.copy(alpha = 0.25f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = (block.indent * 16).dp)
                    .blockMargin(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(fillColor)
                    .drawBehind {
                        val strokeW = 3.dp.toPx()
                        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - strokeW / 2f else strokeW / 2f
                        drawLine(railColor, Offset(x, 0f), Offset(x, size.height), strokeW)
                    }
                    .padding(start = 12.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
            ) {
                DesktopFormattedInlineText(
                    text = block.text,
                    style = type.body.copy(fontStyle = FontStyle.Italic),
                    color = ink?.quote ?: colors.onSurfaceVariant,
                )
            }
        }

        is MarkdownBlock.Alert -> {
            DesktopAlertBlockView(block)
        }

        is MarkdownBlock.HorizontalRule -> {
            HorizontalDivider(
                thickness = 1.dp,
                color = ink?.rule ?: colors.outlineVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            )
        }

        is MarkdownBlock.Table -> {
            DesktopMarkdownTableView(block)
        }

        is MarkdownBlock.Details -> {
            DesktopDetailsBlockView(
                block = block,
                blockKey = blockKey,
                uiState = uiState,
                onOpenFullOutput = onOpenFullOutput,
                renderTool = renderTool,
            )
        }

        is MarkdownBlock.Code -> {
            DesktopCodeBlockView(
                code = block.code,
                language = block.language,
                indent = block.indent,
                complete = block.complete,
                expandedExternal = uiState.codeExpanded[blockKey],
                onToggleExpanded = { uiState.codeExpanded[blockKey] = it },
            )
        }

        is MarkdownBlock.Math -> {
            DesktopMathBlockView(
                latex = block.latex,
                complete = block.complete,
                showSourceExternal = uiState.mathSourceShown[blockKey],
                onToggleSource = { uiState.mathSourceShown[blockKey] = it },
                modifier = Modifier.padding(start = (block.indent * 16).dp),
            )
        }

        is MarkdownBlock.Mermaid -> {
            DesktopRawSourceFallbackCard(
                label = "Mermaid",
                source = block.code,
                note = L.desktopRender.mermaidSourceNote,
                badge = if (block.complete) L.desktopRender.sourceOnlyBadge else L.desktopRender.streamingBadge,
                modifier = Modifier.blockMargin(6.dp),
                testTagName = "desktop-mermaid-fallback",
            )
        }

        is MarkdownBlock.Stem -> {
            DesktopRawSourceFallbackCard(
                label = "${block.kind.label} · ${block.kind.component.title}",
                source = block.code,
                note = L.desktopRender.stemSourceNote,
                badge = if (block.complete) L.desktopRender.sourceOnlyBadge else L.desktopRender.streamingBadge,
                modifier = Modifier.blockMargin(6.dp),
                testTagName = "desktop-stem-fallback-${block.kind.lang}",
            )
        }

        is MarkdownBlock.InteractiveUi -> {
            DesktopInteractiveUiFallbackCard(
                block = block,
                blockKey = blockKey,
                uiState = uiState,
            )
        }

        is MarkdownBlock.MemoryChip -> {
            DesktopMemoryChipView(
                block = block,
                blockKey = blockKey,
                uiState = uiState,
            )
        }

        is MarkdownBlock.Image -> {
            DesktopMarkdownImageView(
                source = block.url,
                alt = block.alt,
            )
        }

        is MarkdownBlock.Video -> {
            DesktopVideoFallbackCard(block)
        }

        is MarkdownBlock.YouTubeVideo -> {
            DesktopYouTubeFallbackCard(block)
        }

        is MarkdownBlock.AgentThought -> {
            DesktopThoughtCard(
                block = block,
                blockKey = blockKey,
                uiState = uiState,
            )
        }

        is MarkdownBlock.AgentTool -> {
            if (renderTool != null) {
                renderTool(block.toolCall)
            } else {
                DesktopStandaloneToolCard(
                    toolCall = block.toolCall,
                    onOpenFullOutput = onOpenFullOutput,
                )
            }
        }

        is MarkdownBlock.AgentError -> {
            DesktopAgentErrorCard(
                block = block,
                blockKey = blockKey,
                uiState = uiState,
            )
        }
    }
}

@Composable
private fun DesktopAlertBlockView(block: MarkdownBlock.Alert) {
    val type = LocalChatType.current ?: ChatType.answer
    val colors = MaterialTheme.colorScheme
    val (accent, icon, defaultTitle) = when (block.type) {
        AlertType.NOTE -> Triple(colors.primary, Icons.Default.Info, L.components.markdown.note)
        AlertType.TIP -> Triple(AppColors.success, Icons.Default.Lightbulb, L.components.markdown.tip)
        AlertType.IMPORTANT -> Triple(Color(0xFF9C6ADE), Icons.Default.ReportProblem, L.components.markdown.important)
        AlertType.WARNING -> Triple(AppColors.warning, Icons.Default.WarningAmber, L.components.markdown.warning)
        AlertType.CAUTION -> Triple(colors.error, Icons.Default.ErrorOutline, L.components.markdown.caution)
    }
    val heading = block.title?.takeIf { it.isNotBlank() } ?: defaultTitle
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (block.indent * 16).dp)
            .blockMargin(4.dp),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(heading, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = accent)
            }
            if (block.text.isNotBlank()) {
                DesktopFormattedInlineText(
                    text = block.text,
                    style = type.body,
                    color = colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun DesktopMarkdownTableView(block: MarkdownBlock.Table) {
    val type = LocalChatType.current ?: ChatType.answer
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    val borderColor = ink?.border ?: colors.outlineVariant
    val headerBg = ink?.tableHeader ?: colors.surfaceVariant.copy(alpha = 0.55f)
    val colCount = maxOf(block.headers.size, block.rows.maxOfOrNull { it.size } ?: 0)
    if (colCount == 0) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (block.indent * 16).dp)
            .blockMargin(6.dp)
            .messagePanel(colors.surfaceContainer, borderColor)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column(Modifier.width(IntrinsicSize.Max)) {
            if (block.headers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(headerBg)
                        .padding(vertical = 8.dp),
                ) {
                    for (c in 0 until colCount) {
                        val align = when (block.alignments.getOrNull(c)) {
                            TableAlignment.CENTER -> TextAlign.Center
                            TableAlignment.RIGHT -> TextAlign.End
                            else -> TextAlign.Start
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 320.dp)
                                .padding(horizontal = 10.dp),
                        ) {
                            DesktopFormattedInlineText(
                                text = block.headers.getOrNull(c).orEmpty(),
                                style = type.table.copy(fontWeight = FontWeight.SemiBold, textAlign = align),
                                color = ink?.strong ?: colors.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = borderColor)
            }
            block.rows.forEachIndexed { rIdx, row ->
                if (rIdx > 0) HorizontalDivider(thickness = 0.5.dp, color = borderColor)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (rIdx % 2 == 1) colors.surfaceVariant.copy(alpha = 0.14f) else Color.Transparent)
                        .padding(vertical = 7.dp),
                ) {
                    for (c in 0 until colCount) {
                        val align = when (block.alignments.getOrNull(c)) {
                            TableAlignment.CENTER -> TextAlign.Center
                            TableAlignment.RIGHT -> TextAlign.End
                            else -> TextAlign.Start
                        }
                        Box(
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 320.dp)
                                .padding(horizontal = 10.dp),
                        ) {
                            DesktopFormattedInlineText(
                                text = row.getOrNull(c).orEmpty(),
                                style = type.table.copy(textAlign = align),
                                color = ink?.body ?: colors.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopDetailsBlockView(
    block: MarkdownBlock.Details,
    blockKey: String,
    uiState: DesktopBlockUiState,
    onOpenFullOutput: ((String, String) -> Unit)?,
    renderTool: (@Composable (ToolCall) -> Unit)?,
) {
    val expanded = uiState.detailsExpanded[blockKey] ?: block.defaultOpen
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    val innerBlocks = remember(block.body, expanded) {
        if (expanded) parseMarkdownBlocks(block.body) else emptyList()
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .blockMargin(4.dp)
            .messagePanel(colors.surfaceContainer, ink?.border ?: colors.outlineVariant)
            .testTag("desktop-details"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { uiState.detailsExpanded[blockKey] = !expanded }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            DesktopFormattedInlineText(
                text = block.summary.ifBlank { "Details" },
                style = MaterialTheme.typography.titleSmall,
                color = ink?.strong ?: colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (!block.complete) {
                Text(
                    L.desktopRender.streamingBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppColors.warning,
                )
            }
        }
        if (expanded && innerBlocks.isNotEmpty()) {
            HorizontalDivider(thickness = 0.5.dp, color = ink?.border ?: colors.outlineVariant)
            Box(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                DesktopMarkdownBlocks(
                    blocks = innerBlocks,
                    messageKey = "${blockKey}_details",
                    uiState = uiState,
                    onOpenFullOutput = onOpenFullOutput,
                    renderTool = renderTool,
                )
            }
        }
    }
}

@Composable
internal fun DesktopCodeBlockView(
    code: String,
    language: String,
    indent: Int = 0,
    complete: Boolean = true,
    expandedExternal: Boolean? = null,
    onToggleExpanded: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val policy = LocalDesktopRendererPolicy.current
    val selectionHost = LocalUiSelectionHost.current
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    val themeColors = SharedThemeState.colors
    val type = LocalChatType.current ?: ChatType.answer

    val fault = policy.injectFailure?.invoke("code")
    if (fault != null) {
        DesktopRawSourceFallbackCard(
            label = language.ifBlank { "Code" },
            source = code,
            note = fault.message ?: L.desktopRender.rendererFallback,
            badge = L.desktopRender.rendererFallback,
            modifier = modifier.padding(start = (indent * 16).dp).blockMargin(6.dp),
            testTagName = "desktop-code-fallback",
        )
        return
    }

    val cleanLang = language.trim()
    val shouldHighlight = policy.enableSyntaxHighlight
    val asyncHighlight = shouldHighlight && code.length > CodeBlockCache.ASYNC_HIGHLIGHT_CHARS

    var cached by remember(code, cleanLang, themeColors, shouldHighlight) {
        mutableStateOf(
            when {
                !shouldHighlight -> CodeBlockCache.plain(code)
                !asyncHighlight -> CodeBlockCache.getOrCompute(code, cleanLang, themeColors)
                else -> CodeBlockCache.getIfPresent(code, cleanLang, themeColors) ?: CodeBlockCache.plain(code)
            }
        )
    }

    LaunchedEffect(code, cleanLang, themeColors, shouldHighlight) {
        if (asyncHighlight && CodeBlockCache.getIfPresent(code, cleanLang, themeColors) == null) {
            cached = withContext(Dispatchers.Default) {
                CodeBlockCache.getOrCompute(code, cleanLang, themeColors)
            }
        }
    }

    var localExpanded by remember(code) { mutableStateOf(false) }
    val expanded = expandedExternal ?: localExpanded
    var copied by remember(code) { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }

    val shownText = if (expanded || !cached.isLongCode) cached.fullText else cached.previewText

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = (indent * 16).dp)
            .blockMargin(6.dp)
            .testTag("desktop-code-block")
            .messagePanel(themeColors.codeBg, ink?.border ?: colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ink?.codeHeader ?: colors.surfaceVariant.copy(alpha = 0.25f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = cleanLang.ifBlank { "text" },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = themeColors.codeText.copy(alpha = 0.85f),
            )
            Text(
                text = "${cached.lineCount} lines",
                style = MaterialTheme.typography.labelSmall,
                color = themeColors.codeText.copy(alpha = 0.55f),
            )
            if (!complete) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = AppColors.warning.copy(alpha = 0.2f),
                ) {
                    Text(
                        L.desktopRender.streamingBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.warning,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(
                onClick = { fullscreen = true },
                modifier = Modifier.size(26.dp),
            ) {
                Icon(
                    Icons.Default.Fullscreen,
                    contentDescription = L.components.codeBlock.fullscreen,
                    tint = themeColors.codeText.copy(alpha = 0.78f),
                    modifier = Modifier.size(16.dp),
                )
            }
            TextButton(
                onClick = { copied = selectionHost.copyText(cleanLang.ifBlank { "code" }, code) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(
                    if (copied) ChatActionIcons.Check else ChatActionIcons.Copy,
                    contentDescription = L.components.codeBlock.copyCode,
                    tint = themeColors.codeText.copy(alpha = 0.85f),
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (copied) L.common.copied else L.common.copy,
                    fontSize = 11.5.sp,
                    color = themeColors.codeText.copy(alpha = 0.85f),
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = themeColors.codeText.copy(alpha = 0.12f))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = shownText,
                style = type.code.copy(color = themeColors.codeText, textDirection = TextDirection.Ltr),
                softWrap = false,
            )
        }
        if (cached.isLongCode) {
            HorizontalDivider(thickness = 0.5.dp, color = themeColors.codeText.copy(alpha = 0.12f))
            val hiddenLines = (cached.lineCount - 10).coerceAtLeast(1)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val next = !expanded
                        localExpanded = next
                        onToggleExpanded?.invoke(next)
                    }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (expanded) L.components.codeBlock.collapseCodeBlock2
                    else L.components.codeBlock.showAllLinecountLinesHiddenlinesMore(cached.lineCount, hiddenLines),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary,
                )
            }
        }
    }

    if (fullscreen) {
        DesktopCodeFullscreenDialog(
            title = cleanLang.ifBlank { "Code" },
            code = code,
            highlighted = cached.fullText,
            onDismiss = { fullscreen = false },
        )
    }
}

@Composable
private fun DesktopCodeFullscreenDialog(
    title: String,
    code: String,
    highlighted: AnnotatedString,
    onDismiss: () -> Unit,
) {
    val selectionHost = LocalUiSelectionHost.current
    val themeColors = SharedThemeState.colors
    var copied by remember(code) { mutableStateOf(false) }
    val numbered = remember(code) { numberLines(code, 1) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(0.9f),
            shape = RoundedCornerShape(14.dp),
            color = themeColors.codeBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = themeColors.codeText, modifier = Modifier.weight(1f))
                    TextButton(onClick = { copied = selectionHost.copyText(title, code) }) {
                        Text(if (copied) L.common.copied else L.common.copy, color = themeColors.codeText)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close, tint = themeColors.codeText)
                    }
                }
                HorizontalDivider(color = themeColors.codeText.copy(alpha = 0.15f))
                val lines = remember(numbered) { numbered.first.split('\n') }
                val gutterWidth = numbered.second
                selectionHost.Selectable {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        itemsIndexed(lines) { _, line ->
                            val cut = minOf(gutterWidth, line.length)
                            val rowText = buildAnnotatedString {
                                withStyle(SpanStyle(color = themeColors.codeText.copy(alpha = 0.45f))) {
                                    append(line, 0, cut)
                                }
                                withStyle(SpanStyle(color = themeColors.codeText)) {
                                    append(line.substring(cut))
                                }
                            }
                            Text(
                                text = rowText,
                                fontFamily = ChatMono,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp,
                                softWrap = false,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopInteractiveUiFallbackCard(
    block: MarkdownBlock.InteractiveUi,
    blockKey: String,
    uiState: DesktopBlockUiState,
) {
    val selectionHost = LocalUiSelectionHost.current
    val fileLinkHandler = LocalFileLinkHandler.current
    val policy = LocalDesktopRendererPolicy.current
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    val themeColors = SharedThemeState.colors

    val hasFiles = block.files.isNotEmpty()
    val fileKeys = remember(block.files) { block.files.keys.toList() }
    val selectedFile = if (hasFiles) {
        val chosen = uiState.appSelectedFile[blockKey]
        if (chosen != null && chosen in block.files) chosen else (block.entry.takeIf { it in block.files } ?: fileKeys.first())
    } else ""

    val activeSource = when {
        block.sitePath.isNotBlank() -> block.sitePath
        hasFiles -> block.files[selectedFile].orEmpty()
        else -> block.htmlCode
    }
    val activeLang = when {
        block.sitePath.isNotBlank() -> "text"
        hasFiles -> siteLanguage(selectedFile)
        else -> "html"
    }

    val highlighted = remember(activeSource, activeLang, themeColors, policy.enableSyntaxHighlight) {
        if (!policy.enableSyntaxHighlight || activeSource.length > CodeBlockCache.ASYNC_HIGHLIGHT_CHARS) {
            CodeBlockCache.plain(activeSource).fullText
        } else {
            CodeBlockCache.getOrCompute(activeSource, activeLang, themeColors).fullText
        }
    }

    var copied by remember(activeSource) { mutableStateOf(false) }
    var copiedAll by remember(block.files) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .blockMargin(6.dp)
            .testTag("desktop-interactive-ui-fallback")
            .messagePanel(colors.surfaceContainer, ink?.border ?: colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ink?.codeHeader ?: colors.surfaceVariant.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = block.title.ifBlank { L.components.markdown.interactiveApp },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ink?.strong ?: colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = colors.secondaryContainer.copy(alpha = 0.75f),
            ) {
                Text(
                    text = L.desktopRender.sourceOnlyBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            if (!block.complete) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = AppColors.warning.copy(alpha = 0.2f),
                ) {
                    Text(
                        text = L.desktopRender.incompleteBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = AppColors.warning,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            if (hasFiles && fileKeys.size > 1) {
                TextButton(
                    onClick = {
                        val combined = block.files.entries.joinToString("\n\n") { (name, content) ->
                            "<!-- $name -->\n$content"
                        }
                        copiedAll = selectionHost.copyText(block.title, combined)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(if (copiedAll) L.common.copied else L.desktopRender.copyAllFiles, fontSize = 11.5.sp)
                }
            }
            TextButton(
                onClick = { copied = selectionHost.copyText(selectedFile.ifBlank { block.title }, activeSource) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(if (copied) ChatActionIcons.Check else ChatActionIcons.Copy, null, Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (copied) L.common.copied else L.desktopRender.copySource, fontSize = 11.5.sp)
            }
        }

        Text(
            text = if (block.sitePath.isNotBlank()) L.desktopRender.sitePathNote else L.desktopRender.htmlNotExecuted,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )

        if (block.sitePath.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = block.sitePath,
                    fontFamily = ChatMono,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = { fileLinkHandler.onOpenFile(block.sitePath) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                ) {
                    Icon(Icons.Outlined.Description, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(L.desktopRender.inspectPath, fontSize = 11.5.sp)
                }
            }
        } else {
            if (hasFiles && fileKeys.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    fileKeys.forEach { fileName ->
                        val active = fileName == selectedFile
                        FilterChip(
                            selected = active,
                            onClick = { uiState.appSelectedFile[blockKey] = fileName },
                            label = { Text(fileName, fontFamily = ChatMono, fontSize = 11.5.sp) },
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = ink?.border ?: colors.outlineVariant)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(themeColors.codeBg)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Text(
                    text = highlighted,
                    fontFamily = ChatMono,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = themeColors.codeText,
                    softWrap = false,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                )
            }
        }
    }
}

@Composable
private fun DesktopMemoryChipView(
    block: MarkdownBlock.MemoryChip,
    blockKey: String,
    uiState: DesktopBlockUiState,
) {
    val info = remember(block.body) { MemoryBlocks.parse(block.body) }
    val expanded = uiState.memoryExpanded[blockKey] == true
    val selectionHost = LocalUiSelectionHost.current
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    var copied by remember(block.body) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .blockMargin(4.dp)
            .testTag("desktop-memory-chip")
            .messagePanel(colors.surfaceContainerHigh.copy(alpha = 0.65f), ink?.border ?: colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { uiState.memoryExpanded[blockKey] = !expanded }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Memory, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
            val title = buildString {
                append(if (info.delete) "Memory removed" else "Memory")
                if (info.file.isNotBlank()) append(": ").append(info.file)
            }
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onSurface, modifier = Modifier.weight(1f))
            if (info.scope.isNotBlank()) {
                Text(info.scope, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            if (!block.complete) {
                Text(L.desktopRender.streamingBadge, style = MaterialTheme.typography.labelSmall, color = AppColors.warning)
            }
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        if (expanded) {
            HorizontalDivider(thickness = 0.5.dp, color = ink?.border ?: colors.outlineVariant)
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (info.description.isNotBlank()) {
                    Text(info.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Text(
                    text = info.text.ifBlank { block.body },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurface,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { copied = selectionHost.copyText("Memory", block.body) }) {
                        Text(if (copied) L.common.copied else L.desktopRender.copySource, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopVideoFallbackCard(block: MarkdownBlock.Video) {
    val selectionHost = LocalUiSelectionHost.current
    val externalOpener = LocalDesktopExternalUrlOpener.current
    val fileLinkHandler = LocalFileLinkHandler.current
    val classified = remember(block.url) { SafeLinkPolicy.classify(block.url) }
    val colors = MaterialTheme.colorScheme
    val ink = messageInk()
    var copied by remember(block.url) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, ink?.border ?: colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().blockMargin(6.dp).testTag("desktop-video-card"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.PlayCircleOutline, contentDescription = null, tint = colors.primary, modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = SafeLinkPolicy.sanitizeDisplayLabel(block.alt).ifBlank { L.desktopRender.videoLink },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (classified.kind == SafeLinkPolicy.LinkKind.BLOCKED) {
                            "${L.desktopRender.blockedLink}: ${classified.reason.orEmpty()}"
                        } else {
                            L.desktopRender.videoBrowserFreeNote
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (classified.kind == SafeLinkPolicy.LinkKind.BLOCKED) colors.error else colors.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = SafeLinkPolicy.sanitizeDisplayLabel(block.url),
                fontFamily = ChatMono,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { copied = selectionHost.copyText("Video link", block.url) }) {
                    Icon(if (copied) ChatActionIcons.Check else ChatActionIcons.Copy, null, Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (copied) L.common.copied else L.desktopRender.copyLink, fontSize = 11.5.sp)
                }
                when (classified.kind) {
                    SafeLinkPolicy.LinkKind.WEB -> {
                        OutlinedButton(onClick = { externalOpener.open(classified.target) }) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(L.desktopRender.openInBrowser, fontSize = 11.5.sp)
                        }
                    }
                    SafeLinkPolicy.LinkKind.FILE -> {
                        OutlinedButton(onClick = { fileLinkHandler.onOpenFile(classified.target) }) {
                            Icon(Icons.Outlined.Description, null, Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(L.desktopRender.inspectPath, fontSize = 11.5.sp)
                        }
                    }
                    else -> {}
                }
            }
        }
    }
}

@Composable
private fun DesktopYouTubeFallbackCard(block: MarkdownBlock.YouTubeVideo) {
    val selectionHost = LocalUiSelectionHost.current
    val externalOpener = LocalDesktopExternalUrlOpener.current
    val canonicalUrl = remember(block) { SafeLinkPolicy.canonicalYouTubeUrl(block) }
    val thumbUrl = remember(block) {
        block.customThumbnailUrl?.takeIf { SafeLinkPolicy.isSafeExternalWebUrl(it) }
            ?: if (SafeLinkPolicy.isSafeYouTubeVideoId(block.videoId)) {
                "https://i.ytimg.com/vi/${block.videoId}/hqdefault.jpg"
            } else null
    }
    val colors = MaterialTheme.colorScheme
    val ink = messageInk()
    var copied by remember(canonicalUrl) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, ink?.border ?: colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().blockMargin(6.dp).testTag("desktop-youtube-card"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.PlayCircleOutline, contentDescription = null, tint = Color(0xFFE53935), modifier = Modifier.size(22.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = SafeLinkPolicy.sanitizeDisplayLabel(block.title.orEmpty()).ifBlank { "YouTube · ${block.videoId}" },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = L.desktopRender.videoBrowserFreeNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            if (thumbUrl != null && LocalDesktopMediaContext.current.allowRemoteNetwork && LocalDesktopRendererPolicy.current.allowRemoteMediaFetch) {
                DesktopMarkdownImageView(
                    source = thumbUrl,
                    alt = "",
                    maxHeight = 200.dp,
                )
            }
            if (canonicalUrl != null) {
                Text(
                    text = canonicalUrl,
                    fontFamily = ChatMono,
                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { copied = selectionHost.copyText("YouTube link", canonicalUrl) }) {
                        Icon(if (copied) ChatActionIcons.Check else ChatActionIcons.Copy, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (copied) L.common.copied else L.desktopRender.copyLink, fontSize = 11.5.sp)
                    }
                    OutlinedButton(onClick = { externalOpener.open(canonicalUrl) }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(L.desktopRender.openInBrowser, fontSize = 11.5.sp)
                    }
                }
            } else {
                Text(L.desktopRender.blockedLink, style = MaterialTheme.typography.labelSmall, color = colors.error)
            }
        }
    }
}

@Composable
private fun DesktopThoughtCard(
    block: MarkdownBlock.AgentThought,
    blockKey: String,
    uiState: DesktopBlockUiState,
) {
    val expanded = uiState.thoughtsExpanded[blockKey] ?: block.isStreaming
    val colors = MaterialTheme.colorScheme
    val ink = messageInk()
    // Render only safe reasoning blocks inside thinking accordions (never nested interactive tools or HTML).
    val safeBlocks = remember(block.thought, expanded) {
        if (!expanded) emptyList()
        else parseMarkdownBlocks(block.thought).map { child ->
            when (child) {
                is MarkdownBlock.InteractiveUi -> MarkdownBlock.Code("html", child.htmlCode, complete = child.complete)
                is MarkdownBlock.AgentTool -> MarkdownBlock.Paragraph(child.toolCall.command)
                else -> child
            }
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .blockMargin(4.dp)
            .testTag("desktop-thought-card")
            .messagePanel(AppColors.thinkingBg.copy(alpha = 0.55f), ink?.border ?: colors.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { uiState.thoughtsExpanded[blockKey] = !expanded }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Outlined.Psychology, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
            val label = buildString {
                append(if (block.isStreaming) "Thinking…" else "Thought")
                block.durationMs?.takeIf { it > 0 }?.let { ms ->
                    append(" · ")
                    if (ms < 1000L) append("${ms}ms") else append("%.1fs".format(ms / 1000.0))
                }
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        if (expanded && safeBlocks.isNotEmpty()) {
            HorizontalDivider(thickness = 0.5.dp, color = ink?.border ?: colors.outlineVariant)
            CompositionLocalProvider(LocalChatType provides ChatType.thinking) {
                Box(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    DesktopMarkdownBlocks(
                        blocks = safeBlocks,
                        messageKey = "${blockKey}_thought",
                        uiState = uiState,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopAgentErrorCard(
    block: MarkdownBlock.AgentError,
    blockKey: String,
    uiState: DesktopBlockUiState,
) {
    val selectionHost = LocalUiSelectionHost.current
    val colors = MaterialTheme.colorScheme
    val detailsExpanded = uiState.errorDetailsExpanded[blockKey] == true
    var copied by remember(block) { mutableStateOf(false) }

    val summaryBody = block.userMessage.ifBlank { block.shortError }
    val cappedSummary = remember(summaryBody) { capErrorText(summaryBody, ERROR_TEXT_MAX_CHARS) }
    val detailsBody = remember(block.fullError, block.rawJson) {
        listOf(block.fullError, block.rawJson).filter { it.isNotBlank() }.joinToString("\n\n")
    }
    val cappedDetails = remember(detailsBody) { capErrorText(detailsBody, ERROR_DETAILS_MAX_CHARS) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.errorContainer.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth().blockMargin(4.dp).testTag("desktop-error-card"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = colors.error, modifier = Modifier.size(18.dp))
                Text(
                    text = block.title.ifBlank { L.components.markdown.error },
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.error,
                    modifier = Modifier.weight(1f),
                )
                block.errorCode?.let { code ->
                    Text("HTTP $code", style = MaterialTheme.typography.labelSmall, color = colors.error)
                }
                TextButton(
                    onClick = {
                        val fullCopy = buildString {
                            appendLine(block.title)
                            if (summaryBody.isNotBlank()) appendLine(summaryBody)
                            if (detailsBody.isNotBlank()) appendLine(detailsBody)
                        }.trim()
                        copied = selectionHost.copyText("Error details", fullCopy)
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(if (copied) L.common.copied else L.common.copy, fontSize = 11.5.sp)
                }
            }
            if (cappedSummary.isNotBlank()) {
                Text(cappedSummary, style = MaterialTheme.typography.bodySmall, color = colors.onSurface)
            }
            if (detailsBody.isNotBlank()) {
                TextButton(
                    onClick = { uiState.errorDetailsExpanded[blockKey] = !detailsExpanded },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                    Text(if (detailsExpanded) L.common.collapse else L.common.expand, fontSize = 11.5.sp)
                }
                if (detailsExpanded) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceContainerLowest, RoundedCornerShape(6.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(8.dp),
                    ) {
                        Text(
                            text = cappedDetails,
                            fontFamily = ChatMono,
                            fontSize = 11.5.sp,
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Rich, browser-free tool output renderer shared across Codex feed cards and standalone/shared chats.
 * Handles unified diffs (colored with line-number gutters & unchanged folding), file reads (syntax highlighted + numbered),
 * bounded previews with lazy full-output dialog, and bounded tool images.
 */
@Composable
internal fun DesktopRichToolOutputBody(
    tool: ToolCall,
    expanded: Boolean,
    readOnly: Boolean,
    onToggleExpanded: () -> Unit,
    requestDetail: (() -> Unit)? = null,
    onOpenFullOutput: ((title: String, output: String) -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val themeColors = SharedThemeState.colors
    val policy = LocalDesktopRendererPolicy.current

    // 1. Render tool images natively through bounded desktop image pipeline.
    if (tool.images.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            tool.images.forEach { att ->
                val src = att.localUri?.takeIf { it.isNotBlank() } ?: att.path
                DesktopMarkdownImageView(
                    source = src,
                    alt = att.name,
                    base64 = att.base64,
                    mimeType = att.mimeType,
                    maxHeight = 240.dp,
                )
            }
        }
    }

    val output = tool.output
    if (output.isBlank() || (tool.images.isNotEmpty() && isImageFiller(output))) {
        if (!readOnly && tool.detailPending && requestDetail != null) {
            OutlinedButton(onClick = {
                if (!expanded) onToggleExpanded()
                requestDetail()
            }) { Text(L.desktopCodex.loadFullOutput) }
        }
        return
    }

    val preview = remember(output) { toolOutputPreview(output) }
    val isDiff = remember(tool.toolType, preview.text) {
        (tool.toolType == ToolType.EDIT_FILE || looksLikeUnifiedDiff(preview.text)) && looksLikeUnifiedDiff(preview.text)
    }
    val readLang = remember(tool) { tool.readLanguage() }

    val formatted: Pair<AnnotatedString, Boolean> = remember(
        preview.text, isDiff, readLang, expanded, themeColors, policy.enableSyntaxHighlight
    ) {
        when {
            isDiff -> {
                val view = diffView(preview.text) { skipped -> "⋯ $skipped unchanged lines ⋯" }
                val totalViewLines = lineCount(view.text)
                val shownStr = if (expanded || totalViewLines <= CARD_FOLD_DIFF_LINES + 3) {
                    view.text
                } else {
                    headLines(view.text, CARD_FOLD_DIFF_LINES)
                }
                val dc = DiffColors(
                    addedText = themeColors.editorAddedText,
                    addedBg = themeColors.editorAddedBg,
                    removedText = themeColors.editorRemovedText,
                    removedBg = themeColors.editorRemovedBg,
                    hunk = themeColors.primary,
                    gutter = themeColors.codeText.copy(alpha = 0.45f),
                )
                highlightDiffView(shownStr, view, dc) to (shownStr.length < view.text.length)
            }
            readLang != null && policy.enableSyntaxHighlight && preview.text.length <= CodeBlockCache.ASYNC_HIGHLIGHT_CHARS -> {
                val totalLines = lineCount(preview.text)
                val shownStr = if (expanded || totalLines <= CARD_FOLD_LINES + 3) {
                    preview.text
                } else {
                    headLines(preview.text, CARD_FOLD_LINES)
                }
                val highlighted = CodeBlockCache.getOrCompute(shownStr, readLang, themeColors).fullText
                val (numbered, gutter) = numberLines(shownStr, 1)
                val combined = buildAnnotatedString {
                    val rawLines = shownStr.split('\n')
                    val numLines = numbered.split('\n')
                    var offset = 0
                    numLines.forEachIndexed { idx, numLine ->
                        if (idx > 0) append('\n')
                        val cut = minOf(gutter, numLine.length)
                        withStyle(SpanStyle(color = themeColors.codeText.copy(alpha = 0.45f))) {
                            append(numLine, 0, cut)
                        }
                        val rawLen = rawLines.getOrNull(idx)?.length ?: 0
                        val end = (offset + rawLen).coerceAtMost(highlighted.length)
                        if (offset < end) append(highlighted.subSequence(offset, end))
                        offset += rawLen + 1
                    }
                }
                combined to (shownStr.length < preview.text.length)
            }
            else -> {
                val shownStr = if (expanded) preview.text else {
                    if (preview.text.contains('\n')) {
                        val totalLines = lineCount(preview.text)
                        if (totalLines > CARD_FOLD_LINES + 3) headLines(preview.text, CARD_FOLD_LINES) else preview.text.take(600)
                    } else {
                        preview.text.take(600)
                    }
                }
                AnnotatedString(shownStr) to (shownStr.length < preview.text.length)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        Text(
            text = formatted.first,
            style = ChatType.thinking.code.copy(textDirection = TextDirection.Ltr),
            color = if (isDiff || readLang != null) themeColors.codeText else colors.onSurfaceVariant,
            softWrap = !isDiff && readLang == null,
        )
    }

    if (readOnly) return

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (tool.detailPending && requestDetail != null) {
            OutlinedButton(onClick = {
                if (!expanded) onToggleExpanded()
                requestDetail()
            }) { Text(L.desktopCodex.loadFullOutput) }
        }
        val canToggleFold = expanded || (!tool.detailPending && (formatted.second || output.length > 600))
        if (canToggleFold) {
            OutlinedButton(onClick = onToggleExpanded) {
                Text(if (expanded) L.common.collapse else L.common.expand)
            }
        }
        if (preview.shortened && onOpenFullOutput != null) {
            TextButton(onClick = { onOpenFullOutput("${tool.name}: ${tool.command}", output) }) {
                Text(L.desktopRender.viewFullOutput, fontSize = 11.5.sp)
            }
        }
    }
}

@Composable
private fun DesktopStandaloneToolCard(
    toolCall: ToolCall,
    onOpenFullOutput: ((String, String) -> Unit)?,
) {
    val workspace = LocalChatWorkspace.current
    val colors = MaterialTheme.colorScheme
    var expanded by remember(toolCall.id) { mutableStateOf(false) }
    val displayCmd = remember(toolCall.command, workspace) { shortPath(toolCall.command, workspace) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = AppColors.codeBg,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth().blockMargin(4.dp).testTag("desktop-tool-card"),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "${toolCall.name} [${toolCall.status}]  $displayCmd",
                style = ChatType.answer.code.copy(textDirection = TextDirection.Ltr),
                color = AppColors.codeText,
            )
            DesktopRichToolOutputBody(
                tool = toolCall,
                expanded = expanded,
                readOnly = false,
                onToggleExpanded = { expanded = !expanded },
                requestDetail = null,
                onOpenFullOutput = onOpenFullOutput,
            )
        }
    }
}

/** Lazy full tool output dialog backed by shared [toolOutputRows] so megabyte outputs never freeze layout. */
@Composable
internal fun DesktopFullOutputDialog(
    title: String,
    output: String,
    onDismiss: () -> Unit,
) {
    val selectionHost = LocalUiSelectionHost.current
    val themeColors = SharedThemeState.colors
    val rows = remember(output) { toolOutputRows(output) }
    var copied by remember(output) { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(0.9f),
            shape = RoundedCornerShape(14.dp),
            color = themeColors.codeBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = themeColors.codeText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${rows.size} rows", style = MaterialTheme.typography.labelSmall, color = themeColors.codeText.copy(alpha = 0.6f))
                    TextButton(onClick = { copied = selectionHost.copyText(title, output) }) {
                        Text(if (copied) L.common.copied else L.common.copy, color = themeColors.codeText)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = L.common.close, tint = themeColors.codeText)
                    }
                }
                HorizontalDivider(color = themeColors.codeText.copy(alpha = 0.15f))
                selectionHost.Selectable {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        itemsIndexed(rows) { _, row ->
                            Text(
                                text = row,
                                fontFamily = ChatMono,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = themeColors.codeText,
                                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun rawFallbackTextOf(block: MarkdownBlock): String = when (block) {
    is MarkdownBlock.Paragraph -> block.text
    is MarkdownBlock.Header -> "${"#".repeat(block.level.coerceIn(1, 6))} ${block.text}"
    is MarkdownBlock.Bullet -> "- ${block.text}"
    is MarkdownBlock.Numbered -> "${block.number} ${block.text}"
    is MarkdownBlock.Task -> (if (block.isChecked) "- [x] " else "- [ ] ") + block.text
    is MarkdownBlock.Blockquote -> "> ${block.text}"
    is MarkdownBlock.Alert -> "[!${block.type.name}] ${block.text}"
    is MarkdownBlock.Code -> block.code
    is MarkdownBlock.Math -> block.latex
    is MarkdownBlock.Mermaid -> block.code
    is MarkdownBlock.Stem -> block.code
    is MarkdownBlock.InteractiveUi -> when {
        block.sitePath.isNotBlank() -> block.sitePath
        block.files.isNotEmpty() -> block.files.entries.joinToString("\n\n") { (k, v) -> "<!-- $k -->\n$v" }
        else -> block.htmlCode
    }
    is MarkdownBlock.MemoryChip -> block.body
    is MarkdownBlock.Image -> "![${block.alt}](${block.url})"
    is MarkdownBlock.Video -> "![${block.alt}](${block.url})"
    is MarkdownBlock.YouTubeVideo -> block.originalUrl
    is MarkdownBlock.Details -> "${block.summary}\n\n${block.body}"
    is MarkdownBlock.Table -> buildString {
        appendLine(block.headers.joinToString(" | "))
        block.rows.forEach { appendLine(it.joinToString(" | ")) }
    }.trimEnd()
    is MarkdownBlock.HorizontalRule -> "---"
    is MarkdownBlock.AgentThought -> block.thought
    is MarkdownBlock.AgentTool -> "${block.toolCall.name} ${block.toolCall.command}\n${block.toolCall.output}".trim()
    is MarkdownBlock.AgentError -> listOf(block.title, block.userMessage, block.shortError, block.fullError)
        .filter { it.isNotBlank() }.joinToString("\n")
}
