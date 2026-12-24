package ai.antigem.ui.settings.components

import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.LocalSettingsSearchNav
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp

/** Keep fields, launchers and effects in the visit. Only rendering belongs in a recyclable item. */
internal class SettingsFormScope {
    class Part(val key: String, val type: String, val keys: List<String>, val body: @Composable () -> Unit)
    val parts = mutableListOf<Part>()

    fun part(key: String, type: String, vararg keys: String, body: @Composable () -> Unit) {
        parts.add(Part(key, type, keys.toList(), body))
    }
}

@Composable
internal fun SettingsForm(
    actions: (@Composable () -> Unit)? = null,
    build: SettingsFormScope.() -> Unit
) {
    val parts = SettingsFormScope().apply(build).parts
    val nav = LocalSettingsSearchNav.current
    val target = nav?.target
    val index = if (target == null) -1 else parts.indexOfFirst { target.row in it.keys }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = index.coerceAtLeast(0))
    if (nav != null && target != null && ai.antigem.ui.settings.LocalSettingsReady.current) LaunchedEffect(target, index) {
        if (index >= 0) state.scrollToItem(index)
        else if (nav.target == target) nav.missing(target)
    }
    Column(Modifier.fillMaxSize()) {
        SettingsList(Modifier.weight(1f), state) {
            items(parts, key = { it.key }, contentType = { it.type }) { part ->
                Column(Modifier.fillMaxWidth().padding(bottom = SettingsGap)) { part.body() }
            }
        }
        if (actions != null) Box(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = SettingsGap)) {
            SettingsCardRow { Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) { actions() } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSlider(
    title: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int,
    format: (Float) -> String, onChange: (Float) -> Unit, onReset: (() -> Unit)? = null,
    onFinished: (() -> Unit)? = null, typography: Boolean = false, adjustment: Float? = null,
    numericButtons: Boolean = false
) {
    val c = MaterialTheme.colorScheme
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    @Composable fun adjust(up: Boolean) {
        val description = when {
            numericButtons && up -> L.settings.alpha.increaseValue(title)
            numericButtons -> L.settings.alpha.decreaseValue(title)
            up -> L.settings.alpha.larger
            else -> L.settings.alpha.smaller
        }
        IconButton({
            val increment = adjustment ?: .01f
            onChange((value + if (up) increment else -increment).coerceIn(range))
            onFinished?.invoke()
        }, enabled = if (up) value < range.endInclusive else value > range.start,
            modifier = Modifier.semantics { contentDescription = description }) {
            if (numericButtons) Icon(if (up) Icons.Outlined.Add else Icons.Outlined.Remove, null)
            else Text(L.settings.alpha.letter, Modifier.clearAndSetSemantics {}, fontSize = if (up) 23.sp else 13.sp)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium)
            Text(format(value), Modifier.weight(1f, fill = false).widthIn(min = if (typography) 56.dp else 0.dp),
                color = c.primary, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
            if (onReset != null) TextButton(onClick = onReset) { Text(L.settings.dialog.reset) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (typography || adjustment != null) adjust(false)
            // Match Material's controlled slider so presets and Reset also move the custom thumb.
            val sliderState = remember(steps, range) { SliderState(value, steps, range) }
            sliderState.value = value
            Slider(
                state = sliderState,
                onValueChange = onChange,
                onValueChangeFinished = onFinished,
                modifier = Modifier.weight(1f).settingsFocusRing().heightIn(min = 48.dp).semantics {
                    contentDescription = title
                    stateDescription = format(value)
                },
                thumb = { Box(Modifier.size(20.dp).background(c.primary, CircleShape)) },
                track = {
                    Canvas(Modifier.fillMaxWidth().height(6.dp)) {
                        // Material places the thumb in logical coordinates. Mirror the fill to match.
                        fun x(t: Float) = size.width * if (layoutDirection == LayoutDirection.Rtl) 1f - t else t
                        val y = center.y
                        drawLine(c.onSurface.copy(.14f), Offset(0f,y), Offset(size.width,y), size.height, StrokeCap.Round)
                        drawLine(c.primary, Offset(x(0f),y), Offset(x(fraction),y), size.height, StrokeCap.Round)
                        if (typography) {
                            val at = x((1f - range.start) / (range.endInclusive - range.start))
                            drawLine(c.onSurfaceVariant, Offset(at,y + 7.dp.toPx()), Offset(at,y + 11.dp.toPx()),
                                2.dp.toPx(), StrokeCap.Round)
                        }
                    }
                })
            if (typography || adjustment != null) adjust(true)
        }
    }
}

@Composable
internal fun SettingsField(
    label: String, value: String, modifier: Modifier = Modifier, secret: Boolean = false,
    number: Boolean = false, error: String? = null, example: String? = null, changed: (String) -> Unit
) {
    OutlinedTextField(
        value, changed, modifier, singleLine = true, label = { Text(label) },
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = when {
            secret -> KeyboardType.Password
            number -> KeyboardType.Number
            else -> KeyboardType.Text
        }),
        isError = error != null,
        supportingText = if (error != null || example != null) ({ Text(error ?: example.orEmpty()) }) else null
    )
}
