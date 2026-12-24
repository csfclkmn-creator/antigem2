package ai.antigem.ui.components

import ai.antigem.data.clipboard.SafeClipboard
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.i18n.L

/**
 * A tool's whole output, for outputs too long to show inside the chat (the card shows the start, see
 * [toolOutputPreview]). Lines are drawn lazily, so only the ones on screen are laid out: even a huge build log or file
 * opens at once and scrolls smoothly.
 */
@Composable
fun ToolOutputDialog(
    title: String,
    output: String,
    sourceLanguage: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var wrapLines by remember { mutableStateOf(true) }
    val rows = remember(output) { toolOutputRows(output) }
    val lineCount = remember(output) { countLines(output) }
    val textColor = if (sourceLanguage != null) MaterialTheme.colorScheme.onSurface
        else ai.antigem.theme.AppColors.onTerminal(ai.antigem.theme.AppColors.editorText)
    val type = ai.antigem.theme.LocalChatType.current
    val style = remember(textColor, type) {
        type?.code?.copy(color = textColor) ?: TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 16.sp, color = textColor)
    }
    // without wrapping every row is as wide as the longest one (a monospace font: characters × one character's width)
    val measurer = rememberTextMeasurer()
    val charWidthPx = remember(style, measurer) { measurer.measure("0", style).size.width }
    val longestRow = remember(rows) { rows.maxOfOrNull { it.length } ?: 0 }
    val listState = rememberLazyListState()
    val sourceRows = sourceLanguage?.let { rememberReadRows(rows, longestRow, it, listState) }
    fun rowText(index: Int) = sourceRows?.value?.get(index) ?: AnnotatedString(rows[index])
    val noWrapWidth = with(LocalDensity.current) { (charWidthPx * longestRow).toDp() } + 8.dp
    val horizontalScroll = rememberScrollState()

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ai.antigem.theme.AppColors.editorBg,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
            modifier = Modifier
                .fillMaxWidth(0.98f)
                .fillMaxHeight(0.9f)
                .padding(8.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            color = ClaudeTerracotta,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = L.components.toolOutput.lineCount(lineCount),
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.6f)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilterChip(
                        selected = wrapLines,
                        onClick = { wrapLines = !wrapLines },
                        label = { Text(if (wrapLines) L.components.rawPayload.wrapOn else L.components.rawPayload.wrapOff, fontSize = 11.5.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.WrapText,
                                contentDescription = L.components.rawPayload.toggleWrap,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ClaudeTerracotta.copy(alpha = 0.25f),
                            selectedLabelColor = Color.White,
                            selectedLeadingIconColor = ClaudeTerracotta,
                            containerColor = ai.antigem.theme.AppColors.editorPanel,
                            labelColor = Color.White.copy(alpha = 0.7f)
                        ),
                        border = BorderStroke(1.dp, if (wrapLines) ClaudeTerracotta.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.1f))
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (sourceLanguage != null) MaterialTheme.colorScheme.surfaceContainer
                        else ai.antigem.theme.AppColors.terminalBg,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    if (wrapLines) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        ) {
                            items(rows.size) { i -> Text(text = rowText(i), style = style) }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                                .horizontalScroll(horizontalScroll)
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .width(noWrapWidth)
                                    .fillMaxHeight()
                            ) {
                                items(rows.size) { i -> Text(text = rowText(i), style = style, softWrap = false, maxLines = 1) }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            if (SafeClipboard.copy(context, "Tool Output", output)) Toast.makeText(context, L.components.agentToolCallCard.outputCopied, Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ai.antigem.theme.AppColors.editorPanel),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = L.common.copy,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(L.components.agentToolCallCard.copyOutput, fontSize = 12.5.sp, color = Color.White)
                    }

                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = ClaudeTerracotta),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(L.common.close, fontSize = 13.sp, color = Color.White)
                    }
                }
            }
        }
    }
}
