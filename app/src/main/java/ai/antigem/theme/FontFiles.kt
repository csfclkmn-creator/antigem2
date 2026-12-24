package ai.antigem.theme

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Shared by the Termux file and private appearance fonts. Call on Dispatchers.IO. */
internal object FontFiles {
    fun load(file: File): Typeface? =
        if (hasValidFontSize(file.length()) && hasValidFontHeader(file)) decodeTypeface(file) else null

    fun replace(context: Context, uri: Uri, target: File): Pair<Typeface, String?>? {
        val parent = target.parentFile ?: return null
        return runCatching {
            parent.mkdirs()
            val tmp = File.createTempFile("font-", ".tmp", parent)
            try {
                val input = context.contentResolver.openInputStream(uri) ?: return null
                input.use { source ->
                    tmp.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val count = source.read(buffer)
                            if (count < 0) break
                            total += count
                            if (total > MAX_FONT_BYTES) return null
                            out.write(buffer, 0, count)
                        }
                    }
                }
                val face = load(tmp) ?: return null
                val name = queryDisplayName(context, uri)?.takeIf { it.isNotBlank() }
                // Same directory, so a failed rename leaves any previous working font in place.
                if (!tmp.renameTo(target)) return null
                face to name
            } finally {
                tmp.delete()
            }
        }.getOrNull()
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun decodeTypeface(file: File): Typeface? = try {
        val tf = Typeface.createFromFile(file)
        if (tf != null && tf !== Typeface.DEFAULT) tf else null
    } catch (_: Throwable) {
        null
    }
}
