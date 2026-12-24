package ai.antigem.ui.models

import ai.antigem.i18n.L
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ModelSearch(
    state: TextFieldState,
    hint: String = L.models.modelSelectorBottom.search
) {
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val input = LocalInputModeManager.current
    // Never type a filter into the hidden draft. Opening from a closed touch
    // keyboard keeps it closed until the search field is tapped.
    LaunchedEffect(requester) {
        if (ime.getBottom(density) > 0 || input.inputMode == InputMode.Keyboard) requester.requestFocus()
    }
    val scheme = MaterialTheme.colorScheme
    BasicTextField(
        state = state, lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface, fontSize = 13.sp),
        cursorBrush = SolidColor(scheme.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { keyboard?.hide() },
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).focusRequester(requester)
            .background(scheme.onSurface.copy(alpha = .07f), RoundedCornerShape(16.dp))
            .semantics { contentDescription = hint },
        decorator = { field ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(17.dp), tint = scheme.onSurfaceVariant)
                Box(Modifier.weight(1f)) {
                    if (state.text.isEmpty()) Text(hint, fontSize = 13.sp, color = scheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (state.text.isNotEmpty()) {
                    IconButton(onClick = { state.clearText() }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.Close, L.common.clear, Modifier.size(17.dp))
                    }
                }
            }
        }
    )
}

@Composable
internal fun NoModelMatches() {
    Text(L.models.modelSelectorBottom.noMatches, Modifier.padding(vertical = 16.dp, horizontal = 6.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
}
