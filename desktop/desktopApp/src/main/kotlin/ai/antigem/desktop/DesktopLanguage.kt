package ai.antigem.desktop

import ai.antigem.i18n.I18n
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** One publisher for the process-wide L accessors, including edits to the active language. */
internal object DesktopLanguage {
    data class State(val id: String = "en", val rtl: Boolean = false, val version: Int = 0)

    var state by mutableStateOf(State())
        private set

    private val packs by lazy { LanguagePacks.forCurrentUser() }
    private val changes = Mutex()

    suspend fun apply(id: String, source: LanguagePacks = packs): Boolean =
        change(id, activate = true) { source.load(id) }

    suspend fun saveUserPack(id: String, bytes: ByteArray, source: LanguagePacks = packs): Boolean =
        change(id, activate = false) { source.saveUserPack(id, bytes) }

    private suspend fun change(id: String, activate: Boolean, prepare: () -> LanguageTable): Boolean = changes.withLock {
        val next = try {
            withContext(Dispatchers.IO) { prepare() }
        } catch (_: IOException) {
            return@withLock false
        } catch (_: IllegalArgumentException) {
            return@withLock false
        }
        withContext(Dispatchers.Main.immediate) {
            if (activate || state.id == id) {
                I18n.pluralOf = next.pluralOf
                I18n.table = next.texts
                state = State(id, next.rtl, state.version + 1)
            }
        }
        true
    }
}
