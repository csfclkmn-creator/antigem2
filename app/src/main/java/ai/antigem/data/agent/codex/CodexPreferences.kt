package ai.antigem.data.agent.codex

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Codex choices the app remembers: the model and reasoning effort for new chats, and the approval mode. */
class CodexPreferences(context: Context) : CodexSettings {
    private val prefs = context.applicationContext.getSharedPreferences("codex_prefs", Context.MODE_PRIVATE)

    private val _model = MutableStateFlow(prefs.getString(KEY_MODEL, "").orEmpty())
    /** Model id for new chats; blank = Codex's default model. */
    override val model: StateFlow<String> = _model.asStateFlow()

    private val _effort = MutableStateFlow(prefs.getString(KEY_EFFORT, "").orEmpty())
    /** Reasoning effort ("low", "medium", "high", …); blank = the model's default. */
    override val effort: StateFlow<String> = _effort.asStateFlow()

    private val _permissionMode = MutableStateFlow(prefs.getString(KEY_MODE, MODE_AUTO) ?: MODE_AUTO)
    /** [MODE_READ_ONLY], [MODE_ASK], [MODE_AUTO] or [MODE_FULL]. */
    override val permissionMode: StateFlow<String> = _permissionMode.asStateFlow()

    override fun setModel(id: String) {
        prefs.edit().putString(KEY_MODEL, id).apply()
        _model.value = id
    }

    override fun setEffort(effort: String) {
        prefs.edit().putString(KEY_EFFORT, effort).apply()
        _effort.value = effort
    }

    /** The model picker's provider chip last picked ("" = All). */
    override fun pickerProvider(): String = prefs.getString(KEY_PICKER_PROVIDER, "").orEmpty()

    override fun setPickerProvider(id: String) {
        prefs.edit().putString(KEY_PICKER_PROVIDER, id).apply()
    }

    override fun setPermissionMode(mode: String) {
        prefs.edit().putString(KEY_MODE, mode).apply()
        _permissionMode.value = mode
    }

    companion object {
        private const val KEY_MODEL = "model"
        private const val KEY_EFFORT = "effort"
        private const val KEY_MODE = "permission_mode"
        private const val KEY_PICKER_PROVIDER = "picker_provider"

        /** Reads the project; asks before any change or command that needs more. */
        const val MODE_READ_ONLY = CodexPolicy.MODE_READ_ONLY
        /** Edits the project; asks before every command that is not a known safe one. */
        const val MODE_ASK = CodexPolicy.MODE_ASK
        /** Codex's default: edits and runs commands inside the project; asks before going outside it or online. */
        const val MODE_AUTO = CodexPolicy.MODE_AUTO
        /** No sandbox and no questions. */
        const val MODE_FULL = CodexPolicy.MODE_FULL

        val MODES = CodexPolicy.MODES

        /** `approvalPolicy` of a mode (thread/start, turn/start). */
        fun approvalPolicy(mode: String): String = CodexPolicy.approvalPolicy(mode)

        /** `sandbox` of a mode for thread/start. */
        fun sandboxMode(mode: String): String = CodexPolicy.sandboxMode(mode)

        /** `sandboxPolicy` of a mode for turn/start (applies to that turn and the next ones). */
        fun sandboxPolicy(mode: String): JsonElement = CodexPolicy.sandboxPolicy(mode)

        fun approvalPolicyJson(mode: String): JsonElement = CodexPolicy.approvalPolicyJson(mode)
    }
}
