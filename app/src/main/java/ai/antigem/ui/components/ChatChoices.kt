package ai.antigem.ui.components

import ai.antigem.i18n.L
import ai.antigem.domain.model.AgentKind
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter

/** Decide at the tap so changing the IME or rotating does not move an open picker to a new host. */
@Composable
private fun canFitChoices(): () -> Boolean {
    val density = LocalDensity.current
    val window = chatMenuWindowSize()
    val safe = WindowInsets.safeDrawing
    val direction = LocalLayoutDirection.current
    return {
        with(density) {
            window.height - safe.getTop(this) - safe.getBottom(this) >= 220.dp.roundToPx() &&
                window.width - safe.getLeft(this, direction) - safe.getRight(this, direction) >= 256.dp.roundToPx() &&
                fontScale <= 1.45f
        }
    }
}

internal class ComposerChoices(val model: ChatAnchor, val attach: ChatAnchor, val controls: ChatAnchor) {
    val prompts = ai.antigem.ui.chat.PromptNav()
    var contextChip by mutableStateOf<ChatAnchor?>(null)
    var controlsOpen by mutableStateOf(false)
    var controlsButton by mutableStateOf<ControlsButtonState?>(null)
    var attachOpen by mutableStateOf(false)
}

internal val LocalComposerChoices = compositionLocalOf<ComposerChoices?> { null }

@Composable
internal fun ProvideComposerChoices(agent: AgentKind, content: @Composable () -> Unit) {
    val model = rememberChatAnchor(agent)
    val attach = rememberChatAnchor(agent)
    val controls = rememberChatAnchor(agent)
    val choices = remember(model, attach, controls) { ComposerChoices(model, attach, controls) }
    CompositionLocalProvider(LocalComposerChoices provides choices, content = content)
}

@Composable
internal fun AttachButton(size: androidx.compose.ui.unit.Dp, openSheet: () -> Unit) {
    val choices = LocalComposerChoices.current
    val fits = canFitChoices()
    androidx.compose.material3.IconButton(
        onClick = { if (choices != null && fits()) choices.attachOpen = true else openSheet() },
        modifier = Modifier.size(size).then(if (choices == null) Modifier else Modifier.chatAnchor(choices.attach, size / 2))
    ) {
        Icon(rememberSymbolPainter(MiuixIcons.Symbol.Add), L.components.chatInputBar.addAttachments, modifier = Modifier.size(24.dp).chatAnchorContent(choices?.attach))
    }
}

@Composable
internal fun ComposerAttachmentMenu(
    onPickImage: () -> Unit,
    onTakePhoto: () -> Unit,
    onPickFile: () -> Unit,
    onPickFromFiles: () -> Unit
) {
    val choices = LocalComposerChoices.current ?: return
    ChatDropdownMenu(
        choices.attach, choices.attachOpen, { choices.attachOpen = false },
        maxWidth = 224.dp, fitContent = true, horizontalAlignment = androidx.compose.ui.Alignment.Start,
        visual = { Icon(rememberSymbolPainter(MiuixIcons.Symbol.Add), null, Modifier.size(24.dp)) }
    ) {
        AttachmentActions(onPickImage, onTakePhoto, onPickFile, onPickFromFiles) { choices.attachOpen = false }
    }
}

/** Keep shared code blocks outside chat silent. Only a successful clipboard write confirms. */
@Composable
internal fun rememberChatCopy(): (String, CharSequence) -> Boolean {
    val context = LocalContext.current
    val feedback = if (LocalChatOverlays.current != null) LocalHapticFeedback.current else null
    return remember(context, feedback) {
        { label, text ->
            ai.antigem.data.clipboard.SafeClipboard.copy(context, label, text).also { copied ->
                if (copied) feedback?.performHapticFeedback(HapticFeedbackType.Confirm)
            }
        }
    }
}

@Composable
internal fun rememberChatConfirmation(): () -> Unit {
    val feedback = if (LocalChatOverlays.current != null) LocalHapticFeedback.current else null
    return { if (feedback != null) feedback.performHapticFeedback(HapticFeedbackType.Confirm) }
}
