package ai.antigem.desktop.render

import ai.antigem.i18n.L
import ai.antigem.theme.ChatMono
import ai.antigem.ui.components.ChatActionIcons
import ai.antigem.ui.components.messageInk
import ai.antigem.ui.components.messagePanel
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Runtime recovery switches for desktop Markdown/media rendering.
 * Setting any flag to false cleanly degrades only that desktop renderer to labeled, copyable raw source
 * without changing the shared parser schema or Android renderers.
 */
@Immutable
internal data class DesktopRendererPolicy(
    val enableMathLayout: Boolean = true,
    val enableImageDecode: Boolean = true,
    val enableSyntaxHighlight: Boolean = true,
    val enableRichBlocks: Boolean = true,
    val allowRemoteMediaFetch: Boolean = true,
    /** Test-only fault injection hook keyed by renderer name ("math", "image", "code", "block:<Type>"). */
    val injectFailure: ((String) -> Throwable?)? = null,
)

internal val LocalDesktopRendererPolicy = compositionLocalOf { DesktopRendererPolicy() }

internal inline fun <T> runDesktopRenderSafe(
    policy: DesktopRendererPolicy,
    rendererKey: String,
    block: () -> T,
): Result<T> {
    policy.injectFailure?.invoke(rendererKey)?.let { return Result.failure(it) }
    return try {
        Result.success(block())
    } catch (t: Throwable) {
        if (t is kotlinx.coroutines.CancellationException) throw t
        Result.failure(t)
    }
}

/**
 * Labeled, copyable, selectable raw source fallback card used for browser-only blocks
 * (Mermaid, STEM, interactive HTML) and whenever a desktop renderer fails or is disabled for recovery.
 */
@Composable
internal fun DesktopRawSourceFallbackCard(
    label: String,
    source: String,
    note: String? = null,
    badge: String? = null,
    modifier: Modifier = Modifier,
    testTagName: String? = null,
) {
    val selectionHost = LocalUiSelectionHost.current
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    var copied by remember(source) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (testTagName != null) Modifier.testTag(testTagName) else Modifier)
            .messagePanel(colors.surfaceContainer, ink?.border ?: colors.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ink?.codeHeader ?: colors.surfaceVariant.copy(alpha = 0.55f))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ink?.strong ?: colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (!badge.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.extraSmall,
                    color = colors.secondaryContainer.copy(alpha = 0.7f),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = { copied = selectionHost.copyText(label, source) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(
                    if (copied) ChatActionIcons.Check else ChatActionIcons.Copy,
                    contentDescription = if (copied) L.common.copied else L.desktopRender.copySource,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (copied) L.common.copied else L.desktopRender.copySource,
                    fontSize = 11.5.sp,
                )
            }
        }
        if (!note.isNullOrBlank()) {
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        HorizontalDivider(thickness = 0.5.dp, color = ink?.border ?: colors.outlineVariant)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Text(
                text = source.ifEmpty { " " },
                fontFamily = ChatMono,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = ink?.base ?: colors.onSurface,
                softWrap = false,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
            )
        }
    }
}
