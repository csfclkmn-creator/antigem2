// Compared with Mangi-11/Eta 0fbbd4b AgentChatInputBar.kt, AgentChatFileAttachments.kt
// and AgentChatQueueStrip.kt (GPL-3.0). AntiGem keeps its taller editor and separate Stop.
package ai.antigem.desktop.shell

import ai.antigem.data.agent.PromptText
import ai.antigem.data.agent.opencode.*
import ai.antigem.desktop.render.DesktopMediaContext
import ai.antigem.desktop.session.*
import ai.antigem.i18n.L
import ai.antigem.i18n.L.desktopCodex as C
import ai.antigem.theme.ChatType
import ai.antigem.ui.chat.*
import ai.antigem.ui.components.StopGenerationDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import java.awt.Component
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

private suspend fun mentionPaths(context: DesktopMediaContext, query: String): List<String> {
    val root = context.workspaceUri?.removePrefix("file://")?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: return emptyList()
    val client = context.bridgeHttpClient ?: return emptyList()
    val base = context.bridgeBaseUrl ?: return emptyList()
    if (query.isBlank() || query.length > 256) return emptyList()
    delay(160)
    return withContext(Dispatchers.IO) {
        val url = "$base/api/fs/search".toHttpUrl().newBuilder()
            .addQueryParameter("dir", root).addQueryParameter("q", query)
            .addQueryParameter("files", "0").addQueryParameter("hidden", if (query.startsWith('.')) "1" else "0")
            .addQueryParameter("limit", "8").build()
        val call = client.newCall(Request.Builder().url(url).build())
        suspendCancellableCoroutine { result ->
            result.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: java.io.IOException) {
                    result.resumeWith(Result.success(emptyList()))
                }
                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val paths = runCatching {
                        response.use {
                            if (!it.isSuccessful) return@use emptyList()
                            val data = it.body.byteStream().readNBytes(128 * 1024)
                            Json.parseToJsonElement(data.decodeToString()).obj().a("items").orEmpty()
                                .mapNotNull { entry -> entry.obj().str("path") }
                                .filter { path -> path.startsWith("$root/") && ".." !in path.split('/', '\\') &&
                                    path.none(Char::isISOControl) }
                                .distinct().take(8).map { path -> mentionText(path, root) }
                        }
                    }.getOrDefault(emptyList())
                    result.resumeWith(Result.success(paths))
                }
            })
        }
    }
}

internal fun Transferable.attachmentBatch(): AttachmentBatch? = when {
    isDataFlavorSupported(DataFlavor.javaFileListFlavor) ->
        AttachmentBatch((getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>())
    isDataFlavorSupported(DataFlavor.imageFlavor) -> AttachmentBatch(image = getTransferData(DataFlavor.imageFlavor) as Image)
    else -> null
}

@Composable
internal fun ConfirmAction(label: String, warning: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(label) }, text = { Text(warning) },
        confirmButton = { Button(onClick = { dismiss(); confirm() }) { Text(label) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(L.common.cancel) } })
}

@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
internal fun ComposerPanel(snapshot: DesktopCodexSnapshot, controller: DesktopCodexController, parent: Component?) {
    val input = snapshot.input ?: return
    val editor = snapshot.editor ?: return
    if (snapshot.currentConversation?.readOnly != false || snapshot.currentConversation.id != editor.id) return
    key(input) {
        val colors = MaterialTheme.colorScheme
        val focus = remember { FocusRequester() }
        val manager = LocalFocusManager.current
        var help by remember { mutableStateOf(false) }
        var focused by remember { mutableStateOf(false) }
        var stopping by remember(snapshot.turn) { mutableStateOf(false) }
        var compact by remember { mutableStateOf(false) }
        val field = input.field
        val files = editor.message?.attachments.orEmpty()
        val pending = input.pending
        val canSend = !input.sending && pending == null && !snapshot.codexState.isBlocking &&
            !snapshot.isLoadingConversation && field.composition == null && (field.text.isNotBlank() || files.isNotEmpty())
        var dismissed by remember(field) { mutableStateOf(false) }
        val suggest = focused && field.composition == null && !dismissed
        val slash = if (suggest) slashTrigger(field.text, field.selection) else null
        val mention = if (suggest) mentionTrigger(field.text, field.selection) else null
        var paths by remember(mention, snapshot.mediaContext.workspaceUri) { mutableStateOf(emptyList<String>()) }
        LaunchedEffect(mention, snapshot.mediaContext.workspaceUri) {
            if (mention != null) paths = mentionPaths(snapshot.mediaContext, mention.query)
        }
        val choices = when {
            slash != null -> snapshot.suggestions.asSequence()
                .filter { it.type != "app" && (editor.local == null || it.command !in setOf("/fork", "/review", "/compact")) }
                .filter { it.name.contains(slash.query, ignoreCase = true) }
                .take(8).map { it.command + " " to it.description }.toList()
            mention != null -> paths.map { it to "" }
            else -> emptyList()
        }
        var index by remember(choices) { mutableIntStateOf(0) }
        LaunchedEffect(input.focusRequest) { focus.requestFocus() }

        fun change(next: TextFieldValue) = controller.changeDraft(input, next)
        fun insert(value: String) {
            if (field != input.field) return
            val start = slash?.index ?: mention?.index ?: return
            change(field.insertComposerText(value, TextRange(start, field.selection.end)))
            focus.requestFocus()
        }
        fun send() {
            if (!canSend) return
            when (PromptText.collapse(field.text).trim().substringBefore(' ').lowercase()) {
                "/compact" -> compact = true
                "/stop" -> if (snapshot.turn != null) stopping = true else input.error = C.commandUnavailable
                else -> controller.sendDraft(snapshot)
            }
        }
        fun receive(transferable: Transferable?): Boolean {
            val batch = try { transferable?.attachmentBatch() } catch (_: Exception) {
                input.error = C.attachmentError
                return true
            } ?: return false
            controller.attach(input, batch)
            return true
        }
        val drop = remember(input) {
            object : DragAndDropTarget {
                override fun onDrop(event: DragAndDropEvent) = receive(event.awtTransferable)
            }
        }
        Column(Modifier.widthIn(max = MaxChatContentWidth).fillMaxWidth()) {
            if (choices.isNotEmpty()) {
                val scroll = rememberScrollState()
                val density = androidx.compose.ui.platform.LocalDensity.current
                LaunchedEffect(index) { scroll.scrollTo(with(density) { (index * 40).dp.roundToPx() }) }
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(scroll)) {
                    choices.forEachIndexed { i, (value, description) ->
                        Row(Modifier.fillMaxWidth().height(40.dp)
                            .background(if (index == i) colors.secondaryContainer else colors.surface)
                            .semantics { selected = index == i }.clickable { insert(value) }.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(value, maxLines = 1, color = colors.onSurface)
                            Text(description, style = ChatType.subtitle, maxLines = 1, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(ComposerCornerRadius),
                color = colors.surfaceContainer,
                border = BorderStroke(0.5.dp, colors.outline.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().heightIn(min = ComposerMinTotalHeight)
                    .dragAndDropTarget({ event ->
                        val data = event.awtTransferable
                        input.pending == null && !input.sending && (data.isDataFlavorSupported(DataFlavor.javaFileListFlavor) ||
                            data.isDataFlavorSupported(DataFlavor.imageFlavor))
                    }, drop),
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                    input.error?.let { error ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(error, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, color = colors.error)
                            TextButton({ input.error = null }) { Text(L.common.close) }
                        }
                    }
                    if (files.isNotEmpty() || pending != null) Row(Modifier.horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically) {
                        files.forEach { file ->
                            key(file.id) {
                                InputChip(selected = false, enabled = !input.sending,
                                    onClick = { controller.removeFile(input, file.id) },
                                    label = { Text(file.name, maxLines = 1) },
                                    trailingIcon = { Text("×", Modifier.semantics { contentDescription = C.remove }) })
                            }
                        }
                        if (pending != null) {
                            CircularProgressIndicator(Modifier.size(18.dp))
                            if (!pending.committing) TextButton({ pending.cancelled = true }) { Text(L.common.cancel) }
                        }
                    }
                    // TextFieldValue delivers text, selection and IME composition together before the
                    // next key event. The journal and send guard both consume that same revision.
                    BasicTextField(
                        value = field, onValueChange = ::change, maxLines = 6,
                        readOnly = input.sending,
                        textStyle = ChatType.editor.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        modifier = Modifier.fillMaxWidth().heightIn(min = ComposerMinEditorHeight)
                            .padding(horizontal = 6.dp, vertical = 5.dp).testTag("composer")
                            .semantics { contentDescription = C.messageHint }
                            .focusRequester(focus).onFocusChanged { focused = it.isFocused }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown || input.field.composition != null) return@onPreviewKeyEvent false
                                when {
                                    event.key == Key.Escape -> {
                                        when {
                                            choices.isNotEmpty() -> dismissed = true
                                            help -> help = false
                                            else -> manager.clearFocus()
                                        }
                                    }
                                    (event.isCtrlPressed || event.isMetaPressed) && event.key == Key.V ->
                                        return@onPreviewKeyEvent receive(runCatching { Toolkit.getDefaultToolkit().systemClipboard.getContents(null) }.getOrNull())
                                    event.isAltPressed || event.isCtrlPressed || event.isMetaPressed -> return@onPreviewKeyEvent false
                                    event.key == Key.Tab -> {
                                        if (choices.isNotEmpty() && !event.isShiftPressed) insert(choices[index].first)
                                        else manager.moveFocus(if (event.isShiftPressed) FocusDirection.Previous else FocusDirection.Next)
                                    }
                                    event.isShiftPressed -> return@onPreviewKeyEvent false
                                    choices.isNotEmpty() && event.key == Key.DirectionDown -> index = (index + 1) % choices.size
                                    choices.isNotEmpty() && event.key == Key.DirectionUp -> index = (index + choices.lastIndex) % choices.size
                                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                                        if (choices.isNotEmpty()) insert(choices[index].first) else send()
                                    }
                                    else -> return@onPreviewKeyEvent false
                                }
                                true
                            },
                        decorationBox = { inner ->
                            Box {
                                if (field.text.isEmpty()) Text(C.messageHint, style = ChatType.editor, color = colors.onSurfaceVariant)
                                inner()
                            }
                        },
                    )
                    if (help) Text(C.shortcuts, style = ChatType.subtitle, color = colors.onSurfaceVariant)
                    FlowRow(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(enabled = pending == null && !input.sending, onClick = {
                            val picker = FileDialog(parent as? Frame, C.attach, FileDialog.LOAD)
                            try {
                                picker.isMultipleMode = true
                                picker.isVisible = true
                                if (picker.files.isNotEmpty()) controller.attach(input, AttachmentBatch(picker.files.toList()))
                            } finally { picker.dispose() }
                            input.focusRequest++
                        }) { Text(C.attach) }
                        TextButton({ help = !help }) { Text(C.keys) }
                        if (snapshot.isStreaming) {
                            TextButton({ stopping = true }, enabled = snapshot.turn != null) { Text(C.stop, color = colors.error) }
                        }
                        Button(onClick = ::send, enabled = canSend) {
                            Text(if (snapshot.isStreaming || snapshot.queueView != null) C.queue else C.send)
                        }
                    }
                }
            }
        }
        if (stopping) StopGenerationDialog(onDismiss = { stopping = false }, onConfirm = {
            stopping = false
            controller.stop(snapshot)
            input.focusRequest++
        })
        if (compact) ConfirmAction("/compact", C.compactWarning, { compact = false }) { controller.sendDraft(snapshot, confirmed = true) }
    }
}
