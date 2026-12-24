// Attachment entrance adapted from Mangi-11/Eta 0fbbd4b, AgentChatFileAttachments.kt, 2026-12-16, GPL-3.0.
package ai.antigem.ui.components

import ai.antigem.domain.model.AiModel
import ai.antigem.domain.model.ChatAttachment
import ai.antigem.i18n.L
import ai.antigem.theme.ChatType
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import java.io.File

@Composable
private fun Modifier.attachmentEntrance(): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        scaleX = .9f + .1f * p
        scaleY = scaleX
        translationY = (1f - p) * 6.dp.toPx()
    }
}

@Composable
internal fun ComposerAttachments(
    attachments: List<ChatAttachment>,
    isUploadingAttachment: Boolean,
    attachmentProgress: Map<String, Float>,
    onRemoveAttachment: (String) -> Unit,
    onRetryAttachment: (String) -> Unit,
    selectedModel: AiModel,
    onOpenModelSelector: () -> Unit
) {
    val context = LocalContext.current
    val fileLinkHandler = LocalFileLinkHandler.current
    var previewImageUrl by remember(LocalChatKey.current) { mutableStateOf<String?>(null) }
    previewImageUrl?.let { url ->
        FullScreenImageDialog(imageUrl = url, title = L.components.chatInputBar.attachmentPreview,
            onDismiss = { previewImageUrl = null })
    }
    val scroll = rememberLazyListState()
    var previousCount by remember { mutableIntStateOf(0) }
    LaunchedEffect(attachments.size, isUploadingAttachment) {
        if (attachments.size > previousCount) {
            scroll.animateScrollToItem(attachments.lastIndex + if (isUploadingAttachment) 1 else 0)
        }
        previousCount = attachments.size
    }
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 4.dp),
        state = scroll,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isUploadingAttachment) item(key = "preparing") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = L.components.chatInputBar.preparingAttachment,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(attachments, key = { it.id }) { att ->
            val isImg = isImageAttachment(att)
            val copyProgress = attachmentProgress[att.id]

            val localUri = att.localUri
            val attachmentUrl = att.url
            val imgSource = remember(att) {
                when {
                    !localUri.isNullOrBlank() -> localUri
                    !attachmentUrl.isNullOrBlank() -> attachmentUrl
                    att.path.isNotBlank() -> if (att.path.startsWith("file://") || att.path.startsWith("http")) att.path else "file://${att.path}"
                    else -> null
                }
            }

            val failed = att.reference && att.path.isBlank() && copyProgress == null
            Surface(
                modifier = Modifier.animateItem(
                    fadeInSpec = null,
                    placementSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    fadeOutSpec = tween(120)
                ).attachmentEntrance().widthIn(max = 250.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(.5.dp, if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline.copy(alpha = .55f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Clickable preview + name container
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clickable(role = Role.Button, onClickLabel = if (failed) L.common.retry else L.common.open) {
                                if (failed) {
                                    onRetryAttachment(att.id)
                                    return@clickable
                                }
                                if (att.reference && !isImg) {
                                    // a file on the agent's machine: opened like any file link (encoded, the handler decodes);
                                    // still copying: nothing to open yet
                                    if (att.path.isNotBlank()) fileLinkHandler.onOpenFile(java.net.URLEncoder.encode(att.path, "UTF-8"))
                                    return@clickable
                                }
                                val ext = (att.name.ifBlank { att.path }).substringAfterLast('.', "").lowercase()
                                val isText = att.mimeType?.startsWith("text/") == true ||
                                        att.mimeType?.contains("json") == true ||
                                        att.mimeType?.contains("javascript") == true ||
                                        att.mimeType?.contains("xml") == true ||
                                        att.mimeType?.contains("yaml") == true ||
                                        att.mimeType?.contains("toml") == true ||
                                        ext in listOf("txt", "md", "markdown", "kt", "kts", "java", "py", "js", "ts", "jsx", "tsx", "html", "css", "json", "xml", "yaml", "yml", "toml", "sh", "bash", "c", "cpp", "h", "hpp", "rs", "go", "sql", "gradle", "properties", "conf", "ini", "log", "env")
                                if (isImg && imgSource != null) {
                                    previewImageUrl = imgSource
                                } else if (isText) {
                                    val targetPath = when {
                                        att.path.isNotBlank() -> att.path
                                        !localUri.isNullOrBlank() -> localUri
                                        else -> att.name
                                    }
                                    fileLinkHandler.onOpenFile(targetPath)
                                } else {
                                    try {
                                        val uri = when {
                                            !attachmentUrl.isNullOrBlank() && (attachmentUrl.startsWith("content://") || attachmentUrl.startsWith("file://")) -> Uri.parse(attachmentUrl)
                                            att.path.isNotBlank() && File(att.path).exists() -> {
                                                val file = File(att.path)
                                                androidx.core.content.FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    file
                                                )
                                            }
                                            !attachmentUrl.isNullOrBlank() -> Uri.parse(attachmentUrl)
                                            else -> null
                                        }
                                        if (uri != null) {
                                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(uri, att.mimeType ?: "*/*")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(intent, L.components.chatInputBar.openName(att.name)))
                                        } else {
                                            Toast.makeText(context, att.name, Toast.LENGTH_SHORT).show()
                                        }
                                    } catch (e: Exception) {
                                        Toast.makeText(context, L.components.chatInputBar.cannotOpenMessage(e.message), Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                            .padding(start = 5.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isImg && imgSource != null) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            ) {
                                AsyncImage(
                                    model = imgSource,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        } else if (att.isAudio) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp).padding(start = 4.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp).padding(start = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.widthIn(max = 130.dp)) {
                            Text(
                                text = att.name,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // a file sent by path: its size, or how far its copy to the agent's machine is
                            if (failed) {
                                Text("${L.common.failed} · ${L.common.retry}", style = ChatType.subtitle,
                                    color = MaterialTheme.colorScheme.error, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            } else if (copyProgress != null) {
                                Text(
                                    text = "Copying ${(copyProgress * 100).toInt()}%",
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                LinearProgressIndicator(
                                    progress = { copyProgress },
                                    modifier = Modifier
                                        .width(110.dp)
                                        .padding(top = 2.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(2.dp)),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else if (att.reference && att.size > 0) {
                                Text(
                                    text = ai.antigem.data.files.FileKinds.formatSize(att.size),
                                    fontSize = 10.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(2.dp))
                    IconButton(
                        onClick = { onRemoveAttachment(att.id) },
                        modifier = Modifier.a11yMinTouchTarget(LocalTalkBackOn.current).size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = L.components.a11y.removeName(att.name),
                            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }
    }
    // a text-only model gets no image: OpenCode tells it the file could not be read. Sending stays allowed.
    if (selectedModel.supportsImages == false && attachments.any { isImageAttachment(it) }) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .a11yMinTouchTarget(LocalTalkBackOn.current)
                .clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClickLabel = L.components.chatInputBar.switchModel, onClick = onOpenModelSelector)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.ImageNotSupported,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = L.components.chatInputBar.displaynameCantReadImagesSoIt(selectedModel.displayName),
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

}

/** An attachment shown and sent as a picture; an image sent only by path (too big to shrink, TIFF, …) counts as a file. */
private fun isImageAttachment(att: ChatAttachment): Boolean =
    !(att.reference && att.base64.isNullOrBlank()) && (
        att.isImage || att.name.endsWith(".jpg", true) || att.name.endsWith(".png", true) ||
            att.name.endsWith(".jpeg", true) || att.name.endsWith(".webp", true) ||
            att.name.endsWith(".gif", true) || att.mimeType?.startsWith("image/") == true
        )
