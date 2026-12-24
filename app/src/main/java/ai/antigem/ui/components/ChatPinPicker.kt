package ai.antigem.ui.components

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.preferences.NavigationChat
import ai.antigem.data.preferences.navigationImageFile
import ai.antigem.data.preferences.saveChatWithPicture
import ai.antigem.i18n.L
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class ChatPinActions(
    val chats: Map<String, NavigationChat>,
    val edit: (NavigationChat) -> Unit,
    val unpin: (NavigationChat) -> Unit
)

internal val LocalChatPinActions = compositionLocalOf<ChatPinActions?> { null }

@Composable
internal fun rememberChatPinActions(prefs: AuthPreferences, chats: Map<String, NavigationChat>): ChatPinActions {
    val edit = rememberChatPinPicker(prefs)
    val scope = rememberCoroutineScope()
    return remember(prefs, chats, edit, scope) {
        ChatPinActions(chats, edit) { chat ->
            scope.launch {
                try {
                    prefs.editBottomNavigation { current ->
                        if (current.shortcutKey(chat.id, chat.agent) != null) current.withoutChat(chat.id) else current
                    }
                    AppToastHelper.showToast(L.settings.bottomNav.removed, ChatToastType.SUCCESS)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    AppToastHelper.showToast(L.settings.bottomNav.removeFailed, ChatToastType.ERROR)
                }
            }
        }
    }
}

internal fun chatPinIcon(key: String): ImageVector = when (key) {
    "chat" -> Icons.Outlined.Chat
    "star" -> Icons.Outlined.StarOutline
    "heart" -> Icons.Outlined.FavoriteBorder
    "work" -> Icons.Outlined.WorkOutline
    "idea" -> Icons.Outlined.Lightbulb
    "code" -> Icons.Outlined.Code
    "rocket" -> Icons.Outlined.RocketLaunch
    else -> Icons.Outlined.BookmarkBorder
}

@Composable
internal fun NavigationIcon(
    icon: ImageVector, image: String?, label: String?, modifier: Modifier, tint: Color = LocalContentColor.current
) {
    val file = image?.let { navigationImageFile(LocalContext.current, it) }
    if (file == null) {
        Icon(icon, label, modifier, tint)
        return
    }
    val painter = rememberAsyncImagePainter(file)
    Box(modifier) {
        Image(painter, label, Modifier.fillMaxSize().clip(RoundedCornerShape(25)))
        if (painter.state !is AsyncImagePainter.State.Success) {
            Icon(icon, null, Modifier.fillMaxSize(), tint)
        }
    }
}

/** The picker belongs to the window or Settings page, so dismissing a popup never loses its target. */
@Composable
internal fun rememberChatPinPicker(prefs: AuthPreferences): (NavigationChat) -> Unit {
    var target by rememberSaveable { mutableStateOf<NavigationChat?>(null) }
    target?.let { chat ->
        key(chat.key) { ChatPinDialog(chat, prefs) { target = null } }
    }
    return remember { { chat: NavigationChat -> target = chat } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatPinDialog(chat: NavigationChat, prefs: AuthPreferences, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var icon by rememberSaveable { mutableStateOf(chat.icon) }
    var image by rememberSaveable { mutableStateOf(chat.image) }
    var picked by rememberSaveable { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val picker = rememberFilePickerLauncher(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            picked = uri
            failed = false
        }
    }
    val t = L.settings.bottomNav
    val icons = listOf("bookmark" to t.bookmark, "chat" to L.common.chat, "star" to t.star,
        "heart" to t.heart, "work" to t.work, "idea" to t.idea, "code" to L.common.code, "rocket" to t.rocket)
    AlertDialog(
        onDismissRequest = { if (!busy) dismiss() },
        title = { Text(t.chatIcon) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(chat.title.ifBlank { L.common.chat }, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center) {
                    icons.forEach { (key, name) ->
                        val selected = picked == null && image == null && icon == key
                        Box(Modifier.size(54.dp).selectable(selected, enabled = !busy, role = Role.RadioButton) {
                            icon = key
                            image = null
                            picked = null
                            failed = false
                        }, contentAlignment = Alignment.Center) {
                            Icon(chatPinIcon(key), name, Modifier.size(24.dp),
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            if (selected) Icon(Icons.Outlined.Check, null, Modifier.align(Alignment.BottomEnd).size(16.dp),
                                MaterialTheme.colorScheme.primary)
                        }
                    }
                }
                TextButton(enabled = !busy, onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    val preview = picked ?: image?.let { navigationImageFile(context, it) }
                    if (preview != null) {
                        AsyncImage(preview, null, Modifier.size(24.dp).clip(RoundedCornerShape(25)),
                            contentScale = ContentScale.Crop)
                    } else Icon(Icons.Outlined.Image, null, Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(L.settings.chatWallpaper.choosePicture)
                }
                if (failed) Text(t.saveFailed, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val shortcut = chat.copy(icon = icon, image = image)
                        val picture = picked
                        if (picture == null) prefs.editBottomNavigation { it.withChat(shortcut) }
                        else prefs.saveChatWithPicture(context, shortcut, picture)
                        dismiss()
                        AppToastHelper.showToast(t.saved, ChatToastType.SUCCESS)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(20.dp)) else Text(L.common.save)
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text(L.common.cancel) } }
    )
}
