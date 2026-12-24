package ai.antigem.ui.agents

import kotlinx.serialization.Serializable
import org.json.JSONObject

/** Bridge answer to `GET /api/<agent>/cli/uninstall-info`. */
@Serializable
data class AgentUninstallInfo(
    val success: Boolean = false,
    val installed: Boolean = false,
    val can_uninstall: Boolean = false,
    val reason: String = "",
    val binary_bytes: Long = 0,
    val binary_paths: List<String> = emptyList(),
    val data_bytes: Long = 0,
    val data_paths: List<String> = emptyList(),
    val method: String = "",
    val error: String? = null
) {
    companion object {
        fun fromJson(o: JSONObject): AgentUninstallInfo {
            fun list(key: String): List<String> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }
            return AgentUninstallInfo(
                success = o.optBoolean("success", false),
                installed = o.optBoolean("installed", false),
                can_uninstall = o.optBoolean("can_uninstall", false),
                reason = o.optString("reason", ""),
                binary_bytes = o.optLong("binary_bytes", 0L),
                binary_paths = list("binary_paths"),
                data_bytes = o.optLong("data_bytes", 0L),
                data_paths = list("data_paths"),
                method = o.optString("method", ""),
                error = o.optString("error").takeIf { it.isNotBlank() }
            )
        }
    }
}
