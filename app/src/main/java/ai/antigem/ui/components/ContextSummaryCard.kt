package ai.antigem.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ai.antigem.i18n.L
import ai.antigem.data.clipboard.SafeClipboard
import android.widget.Toast
import kotlinx.coroutines.delay

// Adapted from Mangi-11/Eta 0fbbd4b, ContextCompactionSheet.kt (GPL-3.0).
// AntiGem keeps the summary in the transcript so its selection and editing controls stay local.
@Composable
private fun CompactionMarker(label: String, expanded: Boolean = false, onToggle: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    val action = if (onToggle == null) Modifier else Modifier
        .semantics { stateDescription = if (expanded) L.components.a11y.expanded else L.components.a11y.collapsed }
        .clickable(role = Role.Button, onClickLabel = if (expanded) L.common.collapse else L.common.expand,
            onClick = onToggle)
        .a11yMinTouchTarget(LocalTalkBackOn.current)
    Row(
        Modifier.clip(shape).background(colors.surfaceContainer)
            .border(.5.dp, messageInk()?.border ?: colors.onSurface.copy(alpha = .1f), shape)
            .then(action).padding(start = 12.dp, end = if (onToggle == null) 12.dp else 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onToggle == null) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 1.5.dp)
        else Icon(Icons.Outlined.Compress, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(label, Modifier.weight(1f, fill = false), fontSize = 12.5.sp, lineHeight = 18.sp,
            fontWeight = FontWeight.Medium, color = colors.onSurfaceVariant)
        if (onToggle != null) WorkChevron(expanded)
    }
}

@Composable
fun ActiveContextSummaryCard(
    summaryText: String,
    /** Null: the summary is the agent's own (Antigravity's checkpoint) and can't be edited or removed here. */
    onEditSummary: ((String) -> Unit)?,
    onDeleteSummary: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Optional checkpoint number and coverage supplied by the agent. */
    caption: String? = null,
    /** The summary is Markdown (Antigravity's checkpoints): drawn formatted when expanded. */
    markdown: Boolean = false
) {
    var isExpanded by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2000)
            copied = false
        }
    }
    val context = LocalContext.current

    val work = LocalWorkContext.current
    val colors = MaterialTheme.colorScheme
    val labels = L.components.contextSummaryCard
    val title = if (caption.isNullOrBlank()) labels.contextCompacted else "${labels.contextCompacted} · $caption"
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        CompactionMarker(title, isExpanded) {
            if (!isExpanded) work?.onExpand?.invoke()
            isExpanded = !isExpanded
        }
        AnimatedVisibility(visible = isExpanded, enter = WorkEnter, exit = WorkExit) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).messagePanel()) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp).heightIn(min = 40.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (onEditSummary != null) labels.activeSummary else labels.contextMemory,
                        Modifier.weight(1f).padding(vertical = 6.dp), fontSize = 13.sp, lineHeight = 18.sp,
                        fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                    val target = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(36.dp)
                    IconButton(
                        onClick = {
                            if (SafeClipboard.copy(context, "Context summary", summaryText)) {
                                copied = true
                                Toast.makeText(context, L.common.copied, Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = target
                    ) {
                        Icon(if (copied) ChatActionIcons.Check else ChatActionIcons.Copy, L.common.copy,
                            Modifier.size(16.dp), tint = if (copied) colors.primary else colors.onSurfaceVariant)
                    }
                    if (onEditSummary != null) IconButton({ showEditDialog = true }, modifier = target) {
                        Icon(ChatActionIcons.Edit, labels.editSummary, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    }
                    if (onDeleteSummary != null) IconButton(onDeleteSummary, modifier = target) {
                        Icon(Icons.Outlined.DeleteOutline, labels.deleteSummary, Modifier.size(18.dp), tint = colors.error)
                    }
                }
                HorizontalDivider(thickness = .5.dp, color = colors.onSurface.copy(alpha = .1f))
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp)) {
                    if (markdown) {
                        MarkdownContent(content = summaryText)
                    } else {
                        SelectionContainer {
                            Text(summaryText, fontSize = 13.sp, lineHeight = 19.sp, color = colors.onSurface)
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog && onEditSummary != null) {
        EditSummaryDialog(
            initialText = summaryText,
            onSave = {
                onEditSummary(it)
                showEditDialog = false
            },
            onDismiss = { showEditDialog = false }
        )
    }
}

/**
 * In-Chat Alert Banner displayed when message threshold X is exceeded.
 */
@Composable
fun ContextSummarizeAlertBanner(
    messageCount: Int,
    windowLimit: Int,
    onSummarizeNow: () -> Unit,
    onPostpone: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var showPostponeMenu by remember { mutableStateOf(false) }

    Column(
        modifier.fillMaxWidth()
            .then(if (ai.antigem.theme.LocalChatType.current == null) Modifier.padding(horizontal = 16.dp, vertical = 6.dp) else Modifier)
            .messagePanel().padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Compress,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = L.components.contextSummaryCard.contextThresholdReachedMessagecountMsgs(messageCount),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = L.components.contextSummaryCard.summarizingOlderConversationTurnsKeeps(windowLimit),
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                TextButton(
                    onClick = { showPostponeMenu = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).height(32.dp)
                ) {
                    Text(L.components.contextSummaryCard.notNow, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                AppDropdownMenu(
                    expanded = showPostponeMenu,
                    onDismissRequest = { showPostponeMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(L.components.contextSummaryCard.askAfter5Messages) },
                        onClick = {
                            onPostpone(5)
                            showPostponeMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(L.components.contextSummaryCard.askAfter10Messages) },
                        onClick = {
                            onPostpone(10)
                            showPostponeMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(L.components.contextSummaryCard.askAfter20Messages) },
                        onClick = {
                            onPostpone(20)
                            showPostponeMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(L.components.contextSummaryCard.neverForThisSession) },
                        onClick = {
                            onPostpone(1000)
                            showPostponeMenu = false
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Button(
                onClick = onSummarizeNow,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).height(32.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(L.components.contextSummaryCard.summarize, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * Live Progress Banner shown while AI is actively summarizing context.
 */
@Composable
fun LiveSummarizingCard(
    modelName: String,
    pendingQueuedMessage: String? = null,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CompactionMarker(L.components.contextSummaryCard.summarizingContextWithModelname(modelName))
        if (!pendingQueuedMessage.isNullOrBlank()) {
            Text(
                L.components.contextSummaryCard.queuedValueValue2WillSendImmediately(
                    pendingQueuedMessage.take(80), if (pendingQueuedMessage.length > 80) "…" else ""
                ),
                fontSize = 12.sp, lineHeight = 17.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Dialog to edit the summary text directly.
 */
@Composable
fun EditSummaryDialog(
    initialText: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editedText by remember { mutableStateOf(initialText) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.75f)
                .padding(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.EditNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = L.components.contextSummaryCard.editContextMemory,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = L.components.contextSummaryCard.modifyOrAddCustomNotesTo,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(L.common.cancel)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSave(editedText.trim()) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(L.components.contextSummaryCard.saveSummary)
                    }
                }
            }
        }
    }
}
