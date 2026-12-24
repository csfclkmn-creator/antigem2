package ai.antigem.data.local

import android.content.Context
import android.content.SharedPreferences
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Only the phone's Settings editor writes these. Never load commands from project files. */
@Serializable
internal data class StartupCommand(
    val id: String,
    val title: String,
    val command: String,
    val enabled: Boolean,
    val delaySeconds: Int = DEFAULT_DELAY_SECONDS
) {
    companion object {
        const val DEFAULT_DELAY_SECONDS = 3
    }

    fun valid() = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false) &&
        delaySeconds >= 0 &&
        title.isNotBlank() && title.length <= 64 && title.none { it.isISOControl() } &&
        command.isNotBlank() && command.length <= 4096 && command.none { it.isISOControl() }

    fun remainingDelayMs(elapsedMs: Long) = (delaySeconds * 1_000L - elapsedMs).coerceAtLeast(0L)

    override fun toString() = "StartupCommand(id=$id, enabled=$enabled)"
}

internal object TerminalStartup {
    private const val KEY = "commands"
    private var prefs: SharedPreferences? = null
    private val saved = MutableStateFlow<List<StartupCommand>>(emptyList())
    val commands = saved.asStateFlow()

    // Main thread. A process may open both the chat and the standalone terminal activity.
    fun load(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences("terminal_startup", Context.MODE_PRIVATE)
        saved.value = runCatching {
            Json.decodeFromString<List<StartupCommand>>(store.getString(KEY, null) ?: "[]")
                .filter { it.valid() }.distinctBy { it.id }
        }.getOrDefault(emptyList())
        prefs = store
    }

    fun update(old: StartupCommand?, replacement: StartupCommand?): Boolean {
        val current = saved.value
        if (old != null && old !in current) return false
        if (replacement != null && (!replacement.valid() ||
                current.any { it != old && (it.id == replacement.id || it.command == replacement.command) })) return false
        val next = current.toMutableList()
        when {
            replacement == null -> next.remove(old ?: return false)
            old == null -> next.add(replacement)
            else -> next[current.indexOf(old)] = replacement
        }
        val store = prefs ?: return false
        store.edit().putString(KEY, Json.encodeToString(next)).apply()
        saved.value = next
        return true
    }
}

/** The first visible launch owns the snapshot. A later resume, edit or reconnect never starts a new batch. */
internal class StartupBatch {
    private var claimed = false
    fun claim(commands: List<StartupCommand>): List<StartupCommand> {
        if (claimed) return emptyList()
        claimed = true
        return commands.filter { it.enabled && it.valid() }.distinctBy { it.id }.sortedBy { it.delaySeconds }
    }
}
