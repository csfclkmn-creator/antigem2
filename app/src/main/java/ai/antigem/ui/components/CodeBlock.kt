package ai.antigem.ui.components

import ai.antigem.ui.components.feedselect.isInFeedSelection
import ai.antigem.ui.components.feedselect.rememberFeedText
import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.theme.*
import kotlinx.coroutines.delay
import java.util.regex.Pattern
import ai.antigem.i18n.L
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/**
 * The HTML preview's WebViewClient: the page can't leave the preview by itself. Only http(s) is followed at all (no
 * intent:, app or file links), and when the page (a link or a script) wants to go to another page, [onLink] shows the
 * URL, which opens outside AntiGem only after a tap. Frames inside the page load normally.
 */
private class PreviewWebViewClient(private val onLink: (String) -> Unit) : android.webkit.WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
        val scheme = request.url.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return true
        if (request.isForMainFrame) { onLink(request.url.toString()); return true }
        return false
    }

    // all of the app's WebViews share one renderer: a death left unhandled makes Chromium kill the whole app
    override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
        ChatWebViewCache.onRendererGone(view)
        return true
    }
}

/** Asks before a preview's link opens outside AntiGem, with the full URL shown. */
@Composable
private fun PreviewLinkDialog(url: String?, onDismiss: () -> Unit) {
    if (url == null) return
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(L.components.codeBlock.openLink) },
        text = { Text(url, fontFamily = FontFamily.Monospace, fontSize = 12.sp) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                runCatching {
                    context.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text(L.common.open) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(L.common.cancel) } }
    )
}

fun prepareHtmlForPreview(rawCode: String, isDark: Boolean): String {
    val trimmed = rawCode.trim()
    val isRawSvg = trimmed.startsWith("<svg", ignoreCase = true)

    if (isRawSvg) {
        val bg = if (isDark) "#1E1E2E" else "#F8FAFC"
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes">
                <style>
                    * { box-sizing: border-box; }
                    html, body {
                        margin: 0; padding: 12px;
                        background-color: $bg;
                        display: flex; justify-content: center; align-items: center;
                        min-height: 100vh; overflow: auto;
                    }
                    svg { max-width: 100%; height: auto; display: block; }
                </style>
            </head>
            <body>
                $trimmed
            </body>
            </html>
        """.trimIndent()
    }

    // If it's already a full HTML document, ensure responsive viewport
    if (trimmed.contains("<head", ignoreCase = true)) {
        if (!trimmed.contains("viewport", ignoreCase = true)) {
            return trimmed.replace(
                Regex("<head>", RegexOption.IGNORE_CASE),
                "<head><meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes\">"
            )
        }
        return trimmed
    }

    // Wrap snippet in standard responsive container
    val bg = if (isDark) "#181825" else "#FFFFFF"
    val fg = if (isDark) "#CDD6F4" else "#1E293B"
    return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes">
            <style>
                * { box-sizing: border-box; }
                body {
                    margin: 0; padding: 12px;
                    background-color: $bg;
                    color: $fg;
                    font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
                    overflow-x: hidden;
                }
            </style>
        </head>
        <body>
            $trimmed
        </body>
        </html>
    """.trimIndent()
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CodeBlock(
    code: String,
    language: String = "",
    modifier: Modifier = Modifier
) {
    val copyText = ai.antigem.ui.components.rememberChatCopy()
    val context = LocalContext.current
    var isCopied by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) } // 0 = Code, 1 = Preview
    var reloadKey by remember { mutableStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }

    val codeKey = remember(code, language) {
        "${code.hashCode()}_${language}"
    }
    var isExpanded by remember(codeKey) {
        mutableStateOf(CodeBlockExpansionCache.isExpanded(codeKey, default = false))
    }
    val work = LocalWorkContext.current
    val revealBlock = LocalRevealBlock.current
    val toggleExpand = {
        val next = !isExpanded
        if (next) work?.onExpand?.invoke()
        // Expanding a preview is a manual request for the whole block.
        revealBlock?.let { it.clock.finishPart(it.key(0L)) }
        isExpanded = next
        CodeBlockExpansionCache.setExpanded(codeKey, next)
    }

    // a very long block is highlighted off the main thread (shown plain for a moment) so it never stalls scrolling
    val ink = ThemeManager.colors
    val codeStyle = LocalChatType.current?.code
    val panel = messageInk()
    val background = MaterialTheme.colorScheme.surfaceContainer
    var cachedCode by remember(code, language, ink) {
        mutableStateOf(
            CodeBlockCache.getIfPresent(code, language, ink)
                ?: if (code.length <= CodeBlockCache.ASYNC_HIGHLIGHT_CHARS) CodeBlockCache.getOrCompute(code, language, ink)
                else CodeBlockCache.plain(code)
        )
    }
    if (code.length > CodeBlockCache.ASYNC_HIGHLIGHT_CHARS) {
        LaunchedEffect(code, language, ink) {
            if (CodeBlockCache.getIfPresent(code, language, ink) !== cachedCode) {
                cachedCode = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    CodeBlockCache.getOrCompute(code, language, ink)
                }
            }
        }
    }
    val lineCount = cachedCode.lineCount
    val isLongCode = cachedCode.isLongCode

    val isPreviewable = remember(code, language) {
        isPreviewableCode(code, language)
    }
    val isShellCode = remember(language) {
        language.lowercase().trim() in setOf("bash", "sh", "shell", "zsh", "console", "shellsession", "terminal")
    }
    var showRunDialog by remember { mutableStateOf(false) }

    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(1_400)
            isCopied = false
        }
    }



    Column(
        modifier = modifier
            .fillMaxWidth()
            .blockMargin(6.dp)
            .then(if (panel != null) Modifier.messagePanel(background, panel.border)
                else Modifier.clip(RoundedCornerShape(12.dp)).background(CodeBlockBgDark)
                    .border(1.dp, AppColors.border, RoundedCornerShape(12.dp)))
    ) {
        // Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 34.dp)
                .background(panel?.codeHeader ?: CodeBlockBgDark.copy(alpha = 0.95f))
                .then(if (panel == null) Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    else Modifier.padding(start = 14.dp, end = 4.dp)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Language Badge + Line count
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                // TalkBack: "kotlin code, 12 lines" as a heading (not "K-O-T-L-I-N, bullet, 12 lines")
                modifier = Modifier.weight(1f).clearAndSetSemantics {
                    val lines = L.components.toolOutput.lineCount(lineCount)
                    contentDescription = if (language.isBlank()) "${L.common.code}, $lines" else L.components.a11y.codeBlockLabel(language, lines)
                    heading()
                }
            ) {
                Text(
                    text = if (panel == null) language.ifEmpty { "code" }.uppercase() else language.ifBlank { L.common.code },
                    fontSize = 11.5.sp,
                    fontFamily = if (panel != null && language.isNotBlank()) ChatMono else null,
                    fontWeight = FontWeight.Medium,
                    color = panel?.secondary ?: ClaudeTerracotta,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (lineCount > 1) {
                    Text(
                        text = "· " + L.components.toolOutput.lineCount(lineCount),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontSize = 10.5.sp,
                        color = AppColors.codeText.copy(alpha = 0.5f)
                    )
                }
            }

            // Code / Preview switch, when previewable
            if (isPreviewable) {
                IconButton(
                    onClick = { selectedTab = if (selectedTab == 1) 0 else 1 },
                    modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(28.dp)
                ) {
                    // one button that shows where a tap goes: the eye opens the preview, </> goes back to the code
                    Icon(
                        imageVector = if (selectedTab == 1) Icons.Outlined.Code else Icons.Outlined.Visibility,
                        contentDescription = if (selectedTab == 1) L.components.codeBlock.showCode else L.components.codeBlock.showPreview,
                        tint = if (selectedTab == 1) ClaudeTerracotta else AppColors.codeText.copy(alpha = 0.7f),
                        modifier = Modifier.size(15.dp)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // In Preview Mode: Reload button
                if (selectedTab == 1) {
                    IconButton(
                        onClick = { reloadKey++ },
                        modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = L.components.codeBlock.reloadPreview,
                            tint = AppColors.codeText.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // Fullscreen Button (always present for all code blocks and preview modes)
            IconButton(
                onClick = { isFullscreen = true },
                modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(28.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.OpenInFull,
                    contentDescription = L.components.codeBlock.fullscreen,
                    tint = AppColors.codeText.copy(alpha = 0.7f),
                    modifier = Modifier.size(14.dp)
                )
            }

            // Expand / Collapse toggle for long code
            if (isLongCode && selectedTab == 0) {
                IconButton(
                    onClick = { toggleExpand() },
                    modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(28.dp)
                ) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (isExpanded) L.components.codeBlock.collapseCodeBlock else L.components.codeBlock.expandFullHeight,
                        tint = if (isExpanded) ClaudeTerracotta else AppColors.codeText.copy(alpha = 0.7f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Copy Button
            IconButton(
                onClick = {
                    if (copyText("Copied Code", code)) {
                        isCopied = true
                        Toast.makeText(context, L.components.codeBlock.codeCopiedToClipboard, Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(32.dp)
            ) {
                if (panel != null) {
                    Icon(
                        painter = rememberSymbolPainter(if (isCopied) MiuixIcons.Symbol.Ok else MiuixIcons.Symbol.Copy),
                        contentDescription = if (isCopied) L.common.copied else L.components.codeBlock.copyCode,
                        modifier = Modifier.size(14.dp),
                        tint = if (isCopied) panel.primary else panel.secondary
                    )
                } else if (isCopied) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = L.common.copied,
                        tint = QuotaGreen,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = L.components.codeBlock.copyCode,
                        tint = AppColors.codeText.copy(alpha = 0.7f),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            // Run Button (shell code only): edit the command, then run it in a terminal over the chat
            if (isShellCode) {
                IconButton(
                    onClick = { showRunDialog = true },
                    modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = L.components.codeBlock.runInTerminal,
                        tint = ClaudeTerracotta,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        HorizontalDivider(thickness = .5.dp, color = panel?.border ?: AppColors.border)

        // Body Content
        if (selectedTab == 1 && isPreviewable) {
            // Live Interactive Preview Runner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp, max = 450.dp)
                    .background(Color.White)
            ) {
                key(reloadKey) {
                    val previewHtml = remember(code) {
                        prepareHtmlForPreview(code, isDark = false)
                    }
                    var previewLink by remember { mutableStateOf<String?>(null) }
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                webViewClient = PreviewWebViewClient { previewLink = it }
                                loadDataWithBaseURL("https://localhost", previewHtml, "text/html", "UTF-8", null)
                            }
                        },
                        modifier = Modifier.fillMaxSize().nativeChatContent()
                    )
                    PreviewLinkDialog(previewLink) { previewLink = null }
                }
            }
        } else {
            // Ultra-fast windowed syntax-highlighted code rendering (0.5ms layout, zero frame drops)
            val displayText = if (isExpanded || !isLongCode) cachedCode.fullText else cachedCode.previewText
            val horizontalScroll = rememberScrollState()

            Box(modifier = Modifier.fillMaxWidth()) {
                val inFeed = isInFeedSelection()
                val codeFeed = rememberFeedText(0L)
                val reveal = rememberAnswerReveal(displayText, 0L)
                // Start horizontal scrolling at the first column in either interface direction.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val codeText: @Composable () -> Unit = {
                        Text(
                            text = displayText,
                            color = panel?.base ?: ink.codeText,
                            style = codeStyle ?: androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 19.sp),
                            softWrap = false,
                            onTextLayout = { codeFeed?.onTextLayout?.invoke(it); reveal?.layout(it) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(horizontalScroll)
                                .padding(horizontal = 14.dp, vertical = if (panel == null) 12.dp else 11.dp)
                                .then(reveal?.modifier ?: Modifier)
                                .then(codeFeed?.modifier ?: Modifier)
                        )
                    }
                    if (inFeed) {
                        codeText()
                    } else {
                        // Rebuilt on expand/collapse so a live selection can't point at swapped-out text
                        key(isExpanded) {
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                codeText()
                            }
                        }
                    }
                }
            }

            // Subtle Expand/Collapse footer for long code blocks
            if (isLongCode) {
                HorizontalDivider(thickness = 0.5.dp, color = AppColors.border)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        // TalkBack: "Expanded" / "Collapsed"
                        .semantics { stateDescription = if (isExpanded) L.components.a11y.expanded else L.components.a11y.collapsed }
                        .clickable(role = Role.Button) { toggleExpand() },
                    color = panel?.codeHeader ?: CodeBlockBgDark.copy(alpha = 0.7f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val hiddenLines = (lineCount - CODE_PREVIEW_LINES).coerceAtLeast(1)
                        val footerText = if (isExpanded) L.components.codeBlock.collapseCodeBlock2 else L.components.codeBlock.showAllLinecountLinesHiddenlinesMore(lineCount, hiddenLines)
                        Text(
                            text = footerText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = ClaudeTerracotta,
                            // TalkBack reads it without the ▲ / ▼ ("black down-pointing triangle")
                            modifier = Modifier.clearAndSetSemantics { contentDescription = footerText.replace("▲", "").replace("▼", "").trim() }
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = ClaudeTerracotta,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }

    // Fullscreen Code & Interactive Artifact Modal
    if (showRunDialog) {
        ChatCommandRunDialog(
            command = code.trimEnd().lines().joinToString("\n") { it.removePrefix("$ ") },
            onDismiss = { showRunDialog = false }
        )
    }

    if (isFullscreen) {
        Dialog(
            onDismissRequest = { isFullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = if (selectedTab == 1 && isPreviewable) L.components.codeBlock.previewLanguage(language.uppercase()) else language.ifEmpty { L.common.code }.uppercase(),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (selectedTab == 1 && isPreviewable) L.components.codeBlock.interactiveArtifact else "$lineCount lines",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = { isFullscreen = false }) {
                                Icon(Icons.Default.Close, contentDescription = L.common.close)
                            }
                        },
                        actions = {
                            if (isPreviewable) {
                                IconButton(
                                    onClick = { selectedTab = if (selectedTab == 1) 0 else 1 }
                                ) {
                                    // one button that shows where a tap goes: the eye opens the preview, </> goes back to the code
                                    Icon(
                                        imageVector = if (selectedTab == 1) Icons.Outlined.Code else Icons.Outlined.Visibility,
                                        contentDescription = if (selectedTab == 1) L.components.codeBlock.showCode else L.components.codeBlock.showPreview,
                                        tint = if (selectedTab == 1) ClaudeTerracotta else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (selectedTab == 1) {
                                    IconButton(onClick = { reloadKey++ }) {
                                        Icon(Icons.Default.Refresh, contentDescription = L.common.reload)
                                    }
                                }
                            }

                            var modalCopied by remember { mutableStateOf(false) }
                            LaunchedEffect(modalCopied) {
                                if (modalCopied) {
                                    delay(2000)
                                    modalCopied = false
                                }
                            }

                            IconButton(
                                onClick = {
                                    if (copyText("Copied Code", code)) {
                                        modalCopied = true
                                        Toast.makeText(context, L.components.codeBlock.codeCopiedToClipboard, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (modalCopied) Icons.Default.Check else Icons.Outlined.ContentCopy,
                                    contentDescription = L.components.codeBlock.copyCode,
                                    tint = if (modalCopied) QuotaGreen else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    if (selectedTab == 1 && isPreviewable) {
                        // Fullscreen WebView preview
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.White)
                        ) {
                            key(reloadKey) {
                                val previewHtml = remember(code) {
                                    prepareHtmlForPreview(code, isDark = false)
                                }
                                var previewLink by remember { mutableStateOf<String?>(null) }
                                AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            layoutParams = ViewGroup.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.loadWithOverviewMode = true
                                            settings.useWideViewPort = true
                                            settings.builtInZoomControls = true
                                            settings.displayZoomControls = false
                                            webViewClient = PreviewWebViewClient { previewLink = it }
                                            loadDataWithBaseURL("https://localhost", previewHtml, "text/html", "UTF-8", null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                PreviewLinkDialog(previewLink) { previewLink = null }
                            }
                        }
                    } else {
                        // Fullscreen Code view with line numbers gutter
                        val modalVerticalScroll = rememberScrollState()
                        val modalHorizontalScroll = rememberScrollState()
                        val lineNumbersText = remember(lineCount) {
                            (1..lineCount).joinToString("\n")
                        }

                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(CodeBlockBgDark)
                                    .verticalScroll(modalVerticalScroll)
                            ) {
                                // Line numbers gutter
                                Text(
                                    text = lineNumbersText,
                                    style = codeStyle ?: androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 20.sp),
                                    color = ai.antigem.theme.AppColors.editorMuted,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier
                                        .padding(start = 12.dp, end = 10.dp, top = 14.dp, bottom = 14.dp)
                                        .widthIn(min = 28.dp)
                                        // line numbers: not read as "1 2 3 4 …"
                                        .clearAndSetSemantics { }
                                )

                                // Vertical divider line
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(AppColors.border)
                                )

                                // Syntax-highlighted code
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(modalHorizontalScroll)
                                        .padding(horizontal = 14.dp, vertical = 14.dp)
                                ) {
                                    Text(
                                        text = cachedCode.fullText,
                                        color = panel?.base ?: ink.codeText,
                                        style = codeStyle ?: androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 20.sp),
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
