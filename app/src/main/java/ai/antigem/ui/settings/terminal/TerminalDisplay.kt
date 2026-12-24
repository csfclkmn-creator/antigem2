package ai.antigem.ui.settings.terminal

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import ai.antigem.theme.ThemeTerminal
import ai.antigem.ui.settings.*
import ai.antigem.ui.settings.SettingsSection.*
import ai.antigem.ui.settings.components.*
import ai.antigem.ui.settings.connections.ConnectionCard
import ai.antigem.ui.settings.connections.ConnectionColumn
import ai.antigem.ui.settings.home.DirectoryLinks
import ai.antigem.ui.settings.search.SearchableSetting
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ai.antigem.ui.components.terminalSwipeBand
import ai.antigem.theme.AppColors
import ai.antigem.theme.CustomFonts
import ai.antigem.theme.FontOption
import ai.antigem.theme.FontTarget
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import com.termux.terminal.TerminalColors
import com.termux.terminal.TextStyle
import kotlin.math.roundToInt

private fun cursors() = listOf(
    "BLOCK" to L.settings.shell.blockCursor, "UNDERLINE" to L.settings.dialog.underline,
    "BAR" to L.settings.shell.barCursor
)

/** Only pixels and synthetic text. Match LocalTerminalContent's px clamp and the renderer's
 * quarter-cell caret. Read the resolved palette including colors.properties. */
@Composable
internal fun ShellPreview(prefs: AuthPreferences, size: Int? = null, pill: Boolean? = null, warning: String? = null) {
    val font by prefs.terminalFontSize.collectAsState(initial = prefs.getTerminalFontSizeSync())
    val stored by prefs.terminalCursorStyle.collectAsState(initial = prefs.getTerminalCursorStyleSync())
    val cursor = stored.uppercase().takeIf { it == "BAR" || it == "UNDERLINE" } ?: "BLOCK"
    val face = CustomFonts.terminalFace
    val sample = L.settings.terminal.sample
    val lines = sample.lines().take(3)
    val style = cursors().firstOrNull { it.first == cursor }?.second ?: L.settings.shell.barCursor
    val description = L.settings.terminal.readout(sample, size ?: font, style)
    val palette = remember(ThemeTerminal.version) { TerminalColors.COLOR_SCHEME.mDefaultColors.copyOf() }
    val px = ((size ?: font) * LocalDensity.current.density).roundToInt().coerceIn(16, 60)
    val paint = remember(face, px) { Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px.toFloat() } }
    SettingsPreview(when (pill) {
        true -> L.settings.terminal.pillOn
        false -> L.settings.terminal.pillOff
        null -> if (warning != null) "$description. $warning" else description
    }) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(ThemeTerminal.bg)) {
            Canvas(Modifier.fillMaxWidth().height(116.dp).padding(12.dp)) {
                val step = kotlin.math.ceil(paint.fontSpacing)
                val cell = paint.measureText("X")
                val top = ((this.size.height - step * lines.size) / 2).coerceAtLeast(0f)
                lines.forEachIndexed { i, line ->
                    val y = top + step * i
                    paint.color = palette[TextStyle.COLOR_INDEX_FOREGROUND]
                    drawContext.canvas.nativeCanvas.drawText(line, 0f, y - paint.ascent(), paint)
                    if (i == lines.lastIndex) {
                        val h = if (cursor == "UNDERLINE") step / 4 else step
                        drawRect(Color(palette[TextStyle.COLOR_INDEX_CURSOR]),
                            Offset(paint.measureText(line), y + step - h),
                            Size(if (cursor == "BAR") cell / 4 else cell, h))
                    }
                }
            }
            if (pill == true) Surface(Modifier.align(Alignment.TopEnd).padding(10.dp),
                shape = RoundedCornerShape(20.dp), color = AppColors.editorPanel.copy(.95f)) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(L.settings.terminal.session, color = AppColors.editorText, fontSize = 12.sp)
                    Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(16.dp), tint = AppColors.editorText)
                }
            }
        }
        if (warning != null) Text(warning, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun TextAndCursor(prefs: AuthPreferences, writes: CoroutineScope, open: (SettingsSection) -> Unit) {
    val font by prefs.terminalFontSize.collectAsState(initial = prefs.getTerminalFontSizeSync())
    val stored by prefs.terminalCursorStyle.collectAsState(initial = prefs.getTerminalCursorStyleSync())
    val cursor = stored.uppercase().takeIf { it == "BAR" || it == "UNDERLINE" } ?: "BLOCK"
    var adjusting by remember { mutableStateOf<Int?>(null) }
    ShellPreview(prefs, adjusting)
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_TEXT, L.settings.dialog.fontSize, keywords = "text zoom bigger smaller") {
            Box(Modifier.padding(16.dp)) {
                SettingsSlider(L.settings.dialog.fontSize, (adjusting ?: font).toFloat(), 10f..24f, 13,
                    { L.settings.shell.points(it.roundToInt()) }, { adjusting = it.roundToInt() },
                    onReset = { adjusting = null; writes.launch { prefs.changeTerminalDisplay(size = 14) } },
                    onFinished = {
                        adjusting?.let { value -> writes.launch { prefs.changeTerminalDisplay(size = value) } }
                        adjusting = null
                    }, adjustment = 1f)
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TERMINAL_TEXT, L.settings.dialog.cursorStyle, keywords = "caret block underline bar") {
            SettingsChoice(L.settings.dialog.cursorStyle, cursor, cursors()) {
                writes.launch { prefs.changeTerminalDisplay(cursor = it) }
            }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TERMINAL_TEXT, L.settings.dialog.terminalUseAppTheme,
            hint = L.settings.dialog.terminalUseAppThemeHint, keywords = "colors colours black termux original background palette") {
            SettingsSwitch(L.settings.dialog.terminalUseAppTheme, ThemeTerminal.useAppTheme,
                ThemeTerminal::changeUseAppTheme, hint = L.settings.dialog.terminalUseAppThemeHint)
        }
    }
    ConnectionCard {
        Text(L.settings.shell.address(L.settings.dialog.terminalFont,
            when (CustomFonts.current(FontTarget.TERMINAL).option) {
                FontOption.JETBRAINS -> L.settings.fonts.jetbrains
                FontOption.FILE -> ThemeTerminal.customFontLabel ?: L.settings.fonts.imported
                else -> L.settings.fonts.defaultMono
            }))
    }
    DirectoryLinks(CUSTOM_FONTS to Icons.Outlined.TextFields, open = open)
}

@Composable
internal fun SessionPreferences(prefs: AuthPreferences, writes: CoroutineScope) {
    val pill by prefs.terminalSessionPillEnabled.collectAsState(initial = prefs.getTerminalSessionPillEnabledSync())
    val buffer by prefs.terminalBufferSize.collectAsState(initial = prefs.getTerminalBufferSizeSync())
    val options = listOf(1000, 5000, 10000, 20000, 50000).map {
        it to L.settings.shell.thousands(it / 1000)
    } + (100000 to L.settings.dialog.unlimited)
    ShellPreview(prefs, pill = pill)
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_SESSIONS, L.settings.dialog.floatingSessionPill,
            hint = L.settings.dialog.theSessionNameAtTheTop, keywords = "tab name label") {
            SettingsSwitch(L.settings.dialog.floatingSessionPill, pill,
                { writes.launch { prefs.saveTerminalSessionPillEnabled(it) } }, hint = L.settings.dialog.theSessionNameAtTheTop)
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_SESSIONS, L.settings.dialog.scrollbackBuffer, keywords = "history lines rows unlimited memory") {
            SettingsChoice(L.settings.dialog.scrollbackBuffer, if (buffer <= 0) 100000 else buffer.coerceAtMost(100000),
                options, buffer.toString()) { writes.launch { prefs.changeTerminalDisplay(buffer = it) } }
        }
        Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { Hint(L.settings.terminal.memory) }
    }
}

@Composable
internal fun GesturePreferences(prefs: AuthPreferences, writes: CoroutineScope, open: (SettingsSection) -> Unit) {
    val area by prefs.terminalDrawerSwipeArea.collectAsState(initial = prefs.getTerminalDrawerSwipeAreaSync())
    val show by prefs.terminalDrawerSwipeHint.collectAsState(initial = prefs.getTerminalDrawerSwipeHintSync())
    val options = listOf("TOP" to L.settings.dialog.top, "MIDDLE" to L.settings.dialog.middle, "BOTTOM" to L.settings.dialog.bottom)
    val zone = options.firstOrNull { it.first == area.uppercase() } ?: options.first()
    var expanded by remember(zone, show) { mutableStateOf(false) }
    val accent = MaterialTheme.colorScheme.primary
    val description = L.settings.terminal.edge(zone.second, if (show) L.settings.terminal.marked else L.settings.terminal.unmarked)
    ConnectionCard {
        Text(L.settings.alpha.preview)
        // Physical left edge, including RTL. A 1:5 diagram of the 200 dp Android exclusion.
        Canvas(Modifier.fillMaxWidth().height(144.dp).clip(RoundedCornerShape(10.dp)).background(ThemeTerminal.bg)
            .clearAndSetSemantics { contentDescription = description }
            .pointerInput(zone) {
                var travel = 0f
                var inside = false
                detectHorizontalDragGestures(onDragStart = { point ->
                    val (a, b) = terminalSwipeBand(zone.first, size.height.toFloat(), 0f, 40.dp.toPx())
                    inside = point.x <= 48.dp.toPx() && point.y in a..b
                    travel = 0f
                }, onDragEnd = {
                    if (travel < -24.dp.toPx()) expanded = false
                    else if (inside && travel > 24.dp.toPx()) expanded = true
                }) { _, delta -> travel += delta }
            }) {
            val (top, bottom) = terminalSwipeBand(zone.first, size.height, 0f, 40.dp.toPx())
            val middle = (top + bottom) / 2
            if (expanded) {
                drawRect(accent, size = Size(size.width * .58f, size.height))
                repeat(3) { i ->
                    drawLine(ThemeTerminal.bg, Offset(12.dp.toPx(), (24 + i * 32).dp.toPx()),
                        Offset(size.width * .45f, (24 + i * 32).dp.toPx()), 3.dp.toPx())
                }
            } else {
                drawRect(accent.copy(.35f), Offset(0f, top), Size(48.dp.toPx(), bottom - top))
                if (show) drawRect(Color.Gray.copy(.7f), Offset(2.dp.toPx(), middle - 5.dp.toPx()), Size(3.dp.toPx(), 10.dp.toPx()))
                val ink = ThemeTerminal.on(Color.White)
                val tip = Offset(40.dp.toPx(), middle)
                drawLine(ink, Offset(12.dp.toPx(), middle), tip, 2.dp.toPx())
                for (sign in listOf(-1, 1)) drawLine(ink, tip, Offset(33.dp.toPx(), middle + (sign * 7).dp.toPx()), 2.dp.toPx())
            }
        }
        SearchableSetting(SettingsSection.TERMINAL_GESTURES, L.settings.terminal.tryDrawer) {
            TextButton({ expanded = !expanded }) { Text(if (expanded) L.settings.terminal.hideDrawer else L.settings.terminal.tryDrawer) }
        }
    }
    SettingsCardRow {
        SearchableSetting(SettingsSection.TERMINAL_GESTURES, L.settings.dialog.drawerSwipeArea,
            hint = L.settings.dialog.withGestureNavigationASwipeFrom, keywords = "gesture edge sessions back") {
            SettingsChoice(L.settings.dialog.drawerSwipeArea, zone.first, options) { writes.launch { prefs.saveTerminalDrawerSwipeArea(it) } }
        }
        SettingsRule()
        SearchableSetting(SettingsSection.TERMINAL_GESTURES, L.settings.dialog.showDrawerSwipeHint,
            hint = L.settings.dialog.showDrawerSwipeHintDesc, keywords = "gesture edge indicator bar marker") {
            SettingsSwitch(L.settings.dialog.showDrawerSwipeHint, show, { writes.launch { prefs.saveTerminalDrawerSwipeHint(it) } })
        }
        Box(Modifier.padding(16.dp)) { Hint(L.settings.dialog.withGestureNavigationASwipeFrom) }
    }
    DirectoryLinks(HOME_TERMINAL to Icons.Outlined.Terminal, open = open)
}
