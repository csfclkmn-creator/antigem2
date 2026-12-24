// Adapted from Mangi-11/Eta 0fbbd4b, ConversationPaneChrome.kt, GPL-3.0.
package ai.antigem.ui.settings.search

import ai.antigem.i18n.L
import ai.antigem.ui.components.talkBackFocusMark
import ai.antigem.ui.settings.components.settingsMotionEnabled
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.ui.graphics.graphicsLayer
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/** Layout is full width immediately so the IME can attach during expansion.
 * Reveal from the logical end without scaling text or changing cursor geometry. */
@Composable
internal fun SettingsSearchField(
    value: TextFieldValue,
    change: (TextFieldValue) -> Unit,
    focus: FocusRequester,
    expand: Boolean,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    val animate = settingsMotionEnabled() && expand
    val reveal = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (animate) reveal.animateTo(1f, spring(dampingRatio = .88f, stiffness = 360f))
    }
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(onClick = onClose) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, L.settings.search.closeSearch)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Row(Modifier.clip(CircleShape).background(colors.surfaceContainerHigh)
                .layout { measurable, constraints ->
                    val p = measurable.measure(constraints.copy(minWidth = constraints.maxWidth))
                    val start = 48.dp.roundToPx().coerceAtMost(p.width)
                    val width = start + ((p.width - start) * reveal.value.coerceIn(0f, 1f)).roundToInt()
                    layout(width, p.height) { p.placeRelative(width - p.width, 0) }
                }.heightIn(min = 48.dp).padding(start = 18.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = value, onValueChange = change, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                    modifier = Modifier.weight(1f).focusRequester(focus)
                        .semantics { hintText = L.settings.search.searchSettings }.talkBackFocusMark(FIELD_MARK),
                    decorationBox = { field ->
                        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                            if (value.text.isEmpty()) Text(L.settings.search.searchSettings,
                                Modifier.clearAndSetSemantics { }, color = colors.onSurfaceVariant, fontSize = 15.sp)
                            field()
                        }
                    }
                )
                if (value.text.isNotEmpty()) IconButton(onClick = onClear) {
                    Icon(Icons.Outlined.Close, L.settings.search.clearSearch, tint = colors.onSurfaceVariant)
                }
            }
            if (animate) Icon(rememberSymbolPainter(MiuixIcons.Symbol.Search), null,
                Modifier.padding(end = 10.dp).size(28.dp).graphicsLayer {
                    alpha = (1f - reveal.value * 1.8f).coerceIn(0f, 1f)
                }, tint = colors.onSurface)
        }
    }
}
