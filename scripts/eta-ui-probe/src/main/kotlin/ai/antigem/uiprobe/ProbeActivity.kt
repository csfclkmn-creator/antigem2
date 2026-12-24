package ai.antigem.uiprobe

import android.app.ActivityManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.*
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.material.*
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

// Isolated compatibility fixture. No agent, network, file access or production state.
class ProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val lowRam = getSystemService(ActivityManager::class.java).isLowRamDevice
        setContent {
            val systemDark = isSystemInDarkTheme()
            var dark by rememberSaveable { mutableStateOf(systemDark) }
            var requested by rememberSaveable { mutableStateOf(!lowRam) }
            val available = Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated &&
                isRuntimeShaderSupported()
            val colors = remember(dark) {
                if (dark) darkColorScheme().copy(
                    surface = Color(0xFF141414), background = Color(0xFF141414),
                    surfaceVariant = Color(0xFF1C1C1C)
                ) else lightColorScheme().copy(surfaceVariant = Color(0xFFF3F3F3))
            }
            SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            MaterialTheme(colorScheme = if (dark) androidx.compose.material3.darkColorScheme()
                else androidx.compose.material3.lightColorScheme()) {
                MiuixTheme(colors = colors) {
                    SampleChat(dark, available, available && requested,
                        onTheme = { dark = !dark }, onBlur = { requested = !requested })
                }
            }
        }
    }
}

@Composable
private fun SampleChat(
    dark: Boolean, available: Boolean, live: Boolean, onTheme: () -> Unit, onBlur: () -> Unit
) {
    val colors = MiuixTheme.colorScheme
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var notes by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var menu by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    var footerPx by remember { mutableIntStateOf(0) }
    val backdrop = if (live) rememberLayerBackdrop(backgroundColor = colors.surface) else null
    val anchor = rememberGlassPopupAnchor()
    fun jumpTo(index: Int) {
        scope.launch { list.animateScrollToItem(index) }
    }
    val actions = listOf(
        (if (live) "Turn blur off" else "Turn blur on") to onBlur,
        "Jump to first message" to { jumpTo(0) },
        "Jump to latest" to { jumpTo(samples.lastIndex + notes.size) }
    )
    // Let the feed and its blur reach the window edge. Only the controls clear the status bar.
    val safe = WindowInsets.safeDrawing
    val topInset = safe.asPaddingValues().calculateTopPadding()
    val headerHeight = topInset + 60.dp
    Box(
        Modifier.fillMaxSize().background(colors.surface)
            .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
    ) {
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize()
                .then(if (backdrop == null) Modifier else Modifier.layerBackdrop(backdrop))
                .scrollEndHaptic(),
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = headerHeight + 10.dp,
                bottom = with(density) { footerPx.toDp() } + 14.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(samples.size) { i ->
                val (question, answer) = samples[i]
                Prompt(question)
                Text(answer, style = MiuixTheme.textStyles.body1.copy(
                    lineHeight = 25.sp, letterSpacing = 0.1.sp, lineHeightStyle = lineBox
                ), color = colors.onSurface.copy(alpha = if (dark) .88f else .86f))
            }
            items(notes.size) { Prompt(notes[it]) }
        }
        HeaderFade(backdrop, headerHeight)
        Row(Modifier.fillMaxWidth().height(headerHeight).padding(top = topInset).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            HeaderButton(onClick = onTheme, backdrop = backdrop) {
                Icon(rememberSymbolPainter(MiuixIcons.Symbol.Theme), "Switch theme",
                    Modifier.size(28.dp), tint = colors.onSurface)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Chat preview", fontSize = 15.5.sp, lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(if (live) colors.primary else colors.outline, CircleShape))
                    Spacer(Modifier.width(4.dp))
                    Text(when {
                        !available -> "Blur unavailable"
                        live -> "Live glass"
                        else -> "Basic surface"
                    }, fontSize = 11.5.sp, lineHeight = 14.sp, color = colors.onSurface.copy(alpha = .65f))
                }
            }
            Box {
                HeaderButton(
                    onClick = { menu = true }, backdrop = backdrop,
                    modifier = if (live) Modifier.glassPopupAnchor(anchor, 22.dp, floating = true) else Modifier
                ) {
                    MoreIcon(if (live) Modifier.glassPopupAnchorContent(anchor) else Modifier)
                }
                if (!live) {
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        actions.forEachIndexed { index, (label, action) ->
                            DropdownMenuItem(
                                text = { Text(if (index == 0 && !available) "Blur unavailable" else label) },
                                enabled = index > 0 || available,
                                onClick = { menu = false; action() }
                            )
                        }
                    }
                }
            }
        }
        Composer(Modifier.align(Alignment.BottomCenter).onSizeChanged { footerPx = it.height }, backdrop, dark) {
            notes = notes + it
            list.requestScrollToItem(samples.size + notes.lastIndex)
        }
        if (live) {
            GlassTransformPopup(
                show = menu, onDismissRequest = { menu = false }, anchor = anchor,
                backdrop = backdrop, anchorContent = { MoreIcon(Modifier) }
            ) {
                actions.forEach { (label, action) ->
                    GlassPopupItem(text = label, onClick = { menu = false; action() })
                }
            }
        }
    }
}

@Composable
private fun HeaderButton(
    onClick: () -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (backdrop == null) {
        Box(
            modifier.size(44.dp).clip(CircleShape).background(MiuixTheme.colorScheme.surfaceContainer)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center
        ) { content() }
    } else {
        GlassIconButton(onClick = onClick, backdrop = backdrop, modifier = modifier, content = content)
    }
}

private val lineBox = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private val samples = listOf(
    "Why does my list jump?" to
        "The first row changes when the next batch loads. Give each row a stable key so the same line stays under your finger.",
    "What about the keyboard?" to
        "Measure the composer after the keyboard opens. Reserve that space once at the end of the list so the final line stays visible.",
    "How do I test the header?" to
        "Scroll this sentence behind the title. Look at the top edge where the letters soften and the title stays sharp.",
    "Can I turn the blur off?" to
        "Open the three dots and switch to the basic surface. Your position and anything you typed should stay right where you left them.",
    "And the dark colors?" to
        "Tap the theme button at the top left. The canvas should turn charcoal and the bubbles should remain a little lighter.",
    "Does the example send anything?" to
        "No. The arrow adds a note to this preview only. Try typing a second line, then close the keyboard and scroll to the top."
)

@Composable
private fun MoreIcon(modifier: Modifier) {
    Icon(rememberSymbolPainter(MiuixIcons.Symbol.More), "Preview options",
        modifier.size(28.dp), tint = MiuixTheme.colorScheme.onSurface)
}

@Composable
private fun HeaderFade(backdrop: Backdrop?, headerHeight: Dp) {
    val surface = MiuixTheme.colorScheme.surface
    val effect = if (backdrop == null) {
        Modifier.background(GlassTopAppBarDefaults.bandBrush(surface))
    } else {
        val tint = remember(surface) { listOf(BlendColorEntry(surface.copy(alpha = .2f))) }
        Modifier.progressiveTextureBlur(
            backdrop = backdrop, shape = RectangleShape,
            blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
            gradient = ProgressiveBlur.Top.copy(curve = .25f),
            colors = BlurDefaults.blurColors(blendColors = tint)
        ).background(Brush.verticalGradient(
            0f to surface.copy(alpha = .50f), .25f to surface.copy(alpha = .44f),
            .50f to surface.copy(alpha = .32f), .75f to surface.copy(alpha = .16f),
            .90f to surface.copy(alpha = .05f), 1f to Color.Transparent
        ))
    }
    val extra = if (backdrop == null) GlassTopAppBarDefaults.BandOverhang else 20.dp
    Box(Modifier.fillMaxWidth().height(headerHeight + extra).then(effect))
}

@Composable
private fun Prompt(text: String) {
    val colors = MiuixTheme.colorScheme
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Text(text, color = colors.onSurface,
            style = MiuixTheme.textStyles.body1.copy(lineHeight = 23.sp, lineHeightStyle = lineBox),
            modifier = Modifier.widthIn(max = 316.dp)
                .background(colors.surfaceContainerHigh, RoundedCornerShape(22.dp, 22.dp, 4.dp, 22.dp))
                .padding(horizontal = 16.dp, vertical = 10.5.dp))
    }
}

@Composable
private fun Composer(modifier: Modifier, backdrop: Backdrop?, dark: Boolean, onAdd: (String) -> Unit) {
    val colors = MiuixTheme.colorScheme
    val input = rememberTextFieldState()
    val shape = remember { GlassShape(24.dp) }
    val panel = if (backdrop == null) {
        Modifier.background(colors.surfaceContainer, shape).border(.5.dp, colors.outline, shape)
    } else {
        Modifier.glassPanel(
            backdrop = backdrop, shape = shape, style = GlassDefaults.style(dark),
            material = GlassMaterials.puredThinGlass(dark),
            stroke = GlassEdgeStrokes.forTheme(dark, GlassEdgeStrokes.SmallLight, GlassEdgeStrokes.SmallDark),
            shadow = GlassShadows.Regular, shading = false
        )
    }
    val style = MiuixTheme.textStyles.body1.copy(
        color = colors.onSurface, lineHeight = 22.sp, lineHeightStyle = lineBox
    )
    val surface = colors.surface
    Box(modifier.fillMaxWidth().background(Brush.verticalGradient(
        0f to Color.Transparent, .26f to surface.copy(alpha = .86f),
        .55f to surface.copy(alpha = .98f), 1f to surface
    )).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 10.dp)) {
        Column(panel.padding(horizontal = 10.dp, vertical = 8.dp)) {
            // Preserve AntiGem's 120 dp minimum: 56 dp editor, 48 dp actions, 16 dp padding.
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 5.dp)) {
                if (input.text.isEmpty()) {
                    Text("Write a note…", style = style, color = colors.onSurface.copy(alpha = .55f))
                }
                BasicTextField(
                    state = input, modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                    textStyle = style, cursorBrush = SolidColor(colors.primary),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Local preview", modifier = Modifier.weight(1f).padding(start = 6.dp),
                    fontSize = 12.5.sp, color = colors.onSurface.copy(alpha = .65f))
                val enabled = input.text.isNotBlank()
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled, role = Role.Button) {
                    onAdd(input.text.toString())
                    input.clearText()
                }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(32.dp).background(
                        if (enabled) colors.primary else colors.surfaceContainerHighest, CircleShape
                    ), contentAlignment = Alignment.Center) {
                        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Send), "Add note",
                            Modifier.size(19.dp), tint = if (enabled) colors.onPrimary else colors.onSurface)
                    }
                }
            }
        }
    }
}
