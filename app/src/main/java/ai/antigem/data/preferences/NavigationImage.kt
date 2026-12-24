package ai.antigem.data.preferences

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import coil.imageLoader
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

private const val ICON_SIZE = 128
private val imageKey = Regex("[0-9a-f-]{36}")

internal fun navigationImageFile(context: Context, key: String): File? =
    if (imageKey.matches(key)) File(context.filesDir, "navigation-icons/$key.png") else null

/** Keep just the square thumbnail. The picker grant can expire as soon as the app closes. */
internal suspend fun AuthPreferences.saveChatWithPicture(
    context: Context, chat: NavigationChat, uri: Uri
) = withContext(Dispatchers.IO) {
    val request = ImageRequest.Builder(context).data(uri).size(ICON_SIZE).scale(Scale.FIT)
        .memoryCachePolicy(CachePolicy.DISABLED).diskCachePolicy(CachePolicy.DISABLED)
        .allowHardware(false).build()
    val drawable = (context.imageLoader.execute(request) as? SuccessResult)?.drawable
        ?: error("Cannot load chat picture")
    val width = drawable.intrinsicWidth.coerceAtLeast(1)
    val height = drawable.intrinsicHeight.coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888)
    val scale = ICON_SIZE.toFloat() / minOf(width, height)
    val canvas = Canvas(bitmap)
    canvas.translate((ICON_SIZE - width * scale) / 2, (ICON_SIZE - height * scale) / 2)
    canvas.scale(scale, scale)
    drawable.setBounds(0, 0, width, height)
    drawable.draw(canvas)

    val key = UUID.randomUUID().toString()
    val file = requireNotNull(navigationImageFile(context, key))
    file.parentFile?.mkdirs()
    // Finish the small file and preference update together even if the picker rotates.
    withContext(NonCancellable) {
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            editBottomNavigation { it.withChat(chat.copy(image = key)) }
        } catch (error: Exception) {
            file.delete()
            throw error
        }
    }
}
