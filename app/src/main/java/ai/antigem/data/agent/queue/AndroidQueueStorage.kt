package ai.antigem.data.agent.queue

import android.content.Context
import kotlinx.serialization.encodeToString
import java.io.File

/** Private to this device. Only the small index is rewritten on edits and reordering. */
class AndroidQueueStorage(context: Context) : QueueFiles(File(context.noBackupFilesDir, "message-queue")) {
    private val prefs = context.getSharedPreferences("message_queue", Context.MODE_PRIVATE)

    override fun settings() = runCatching {
        json.decodeFromString<QueueSettings>(prefs.getString("settings", "{}")!!)
    }.getOrDefault(QueueSettings())

    override fun configure(settings: QueueSettings) {
        prefs.edit().putString("settings", json.encodeToString(settings)).apply()
    }
}
