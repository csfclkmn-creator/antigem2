package ai.antigem.data.agent.codex

import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Platform-neutral Codex preferences contract consumed by [CodexChatBackend]. */
interface CodexSettings {
    /** Model id for new chats; blank = Codex's default model. */
    val model: StateFlow<String>
    /** Reasoning effort ("low", "medium", "high", …); blank = the model's default. */
    val effort: StateFlow<String>
    /** [CodexPolicy.MODE_READ_ONLY], [CodexPolicy.MODE_ASK], [CodexPolicy.MODE_AUTO] or [CodexPolicy.MODE_FULL]. */
    val permissionMode: StateFlow<String>

    fun setModel(id: String)
    fun setEffort(effort: String)
    fun setPermissionMode(mode: String)
    fun pickerProvider(): String = ""
    fun setPickerProvider(id: String) {}
}

/** Codex approval and sandbox policy mappings shared across Android and desktop. */
object CodexPolicy {
    /** Reads the project; asks before any change or command that needs more. */
    const val MODE_READ_ONLY = "read-only"
    /** Edits the project; asks before every command that is not a known safe one. */
    const val MODE_ASK = "ask"
    /** Codex's default: edits and runs commands inside the project; asks before going outside it or online. */
    const val MODE_AUTO = "auto"
    /** No sandbox and no questions. */
    const val MODE_FULL = "full"

    val MODES = listOf(MODE_READ_ONLY, MODE_ASK, MODE_AUTO, MODE_FULL)

    /** `approvalPolicy` of a mode (thread/start, turn/start). */
    fun approvalPolicy(mode: String): String = when (mode) {
        MODE_ASK -> "untrusted"
        MODE_FULL -> "never"
        else -> "on-request"
    }

    /** `sandbox` of a mode for thread/start. */
    fun sandboxMode(mode: String): String = when (mode) {
        MODE_READ_ONLY -> "read-only"
        MODE_FULL -> "danger-full-access"
        else -> "workspace-write"
    }

    /** `sandboxPolicy` of a mode for turn/start (applies to that turn and the next ones). */
    fun sandboxPolicy(mode: String): JsonElement = when (mode) {
        MODE_READ_ONLY -> buildJsonObject { put("type", "readOnly"); put("networkAccess", false) }
        MODE_FULL -> buildJsonObject { put("type", "dangerFullAccess") }
        else -> buildJsonObject {
            put("type", "workspaceWrite")
            put("writableRoots", JsonArray(emptyList()))
            put("networkAccess", false)
            put("excludeTmpdirEnvVar", false)
            put("excludeSlashTmp", false)
        }
    }

    fun approvalPolicyJson(mode: String): JsonElement = JsonPrimitive(approvalPolicy(mode))
}
