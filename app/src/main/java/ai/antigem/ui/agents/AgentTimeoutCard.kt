package ai.antigem.ui.agents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.i18n.L
import ai.antigem.ui.claude.ClaudeCard

private const val MIN_CUSTOM_TIMEOUT_SEC = 10
private const val MAX_CUSTOM_TIMEOUT_SEC = 86_400

/** Formats a timeout duration cleanly for chips and badges ("90 s", "3 min", "15 min", or [zeroLabel] for 0). */
fun formatTimeoutDuration(seconds: Int, zeroLabel: String): String = when {
    seconds <= 0 -> zeroLabel
    seconds >= 120 && seconds % 60 == 0 -> L.agents.timeout.minutesShort(seconds / 60)
    else -> L.agents.timeout.secondsShort(seconds)
}

/**
 * Shared response-timeout card shown at the top of each API coding agent's Providers page (OpenCode, Claude Code,
 * Codex, DeepSeek Harness). Offers quick duration presets plus a custom seconds input.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentTimeoutCard(
    seconds: Int,
    presets: List<Int>,
    zeroLabel: String,
    accent: Color,
    subtitle: String,
    saving: Boolean = false,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isCustomValue = seconds > 0 && seconds !in presets
    var customOpen by remember { mutableStateOf(false) }
    var customText by remember(seconds) { mutableStateOf(if (seconds > 0) seconds.toString() else "") }
    var customError by remember(seconds) { mutableStateOf<String?>(null) }

    val chipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = accent.copy(alpha = 0.18f),
        selectedLabelColor = accent
    )

    fun applyCustom() {
        val v = customText.trim().toIntOrNull()
        if (v == null || v < MIN_CUSTOM_TIMEOUT_SEC) {
            customError = L.agents.timeout.minSecondsError
            return
        }
        val clamped = v.coerceAtMost(MAX_CUSTOM_TIMEOUT_SEC)
        customError = null
        customOpen = false
        onSelect(clamped)
    }

    ClaudeCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Timer, null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(L.agents.timeout.responseTimeout, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
            if (saving) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
            } else {
                Text(
                    formatTimeoutDuration(seconds, zeroLabel),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            subtitle,
            fontSize = 11.5.sp,
            lineHeight = 15.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            presets.forEach { preset ->
                val selected = !customOpen && seconds == preset
                FilterChip(
                    selected = selected,
                    enabled = !saving,
                    onClick = {
                        customOpen = false
                        customError = null
                        if (seconds != preset) onSelect(preset)
                    },
                    label = { Text(formatTimeoutDuration(preset, zeroLabel), fontSize = 12.sp) },
                    colors = chipColors
                )
            }
            FilterChip(
                selected = customOpen || isCustomValue,
                enabled = !saving,
                onClick = {
                    customOpen = !customOpen
                    customError = null
                    if (customOpen && customText.isBlank() && seconds > 0) customText = seconds.toString()
                },
                label = {
                    val text = if (isCustomValue && !customOpen) {
                        "${L.agents.timeout.custom} (${formatTimeoutDuration(seconds, zeroLabel)})"
                    } else {
                        L.agents.timeout.custom
                    }
                    Text(text, fontSize = 12.sp)
                },
                colors = chipColors
            )
        }
        if (customOpen) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customText,
                    onValueChange = {
                        customText = it.filter(Char::isDigit).take(5)
                        customError = null
                    },
                    label = { Text(L.agents.timeout.customSecondsLabel, fontSize = 12.sp) },
                    placeholder = { Text("300") },
                    singleLine = true,
                    isError = customError != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { applyCustom() }),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { applyCustom() },
                    enabled = !saving && customText.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White)
                ) {
                    Text(L.agents.timeout.apply, fontSize = 12.5.sp)
                }
            }
            customError?.let { err ->
                Text(err, fontSize = 11.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
