package ai.antigem.ui.settings

import ai.antigem.data.local.LaunchEnvironment
import ai.antigem.data.local.LaunchEnvironment.Entry
import ai.antigem.data.remote.McpDeviceId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val prettyJson = Json { prettyPrint = true }
private val headerToken = Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]+")

internal fun validMcpHeader(name: String) = headerToken.matches(name) && !McpDeviceId.isHeader(name)

/** A snapshot of the editor, never a binding to the variable store. A non-null URL selects headers. */
internal class McpVariableDraft private constructor(
    private val text: String,
    val endpoint: String?,
    private val json: JsonObject?
) {
    val headers get() = endpoint != null
    private val field = if (headers) "headers" else "env"
    private val members = json?.get(field) as? JsonObject
    private fun key(line: String): String = if (headers) line.substringBefore(':').substringBefore('=').trim()
        else line.substringBefore('=').trim()
    val names = if (json != null) members.orEmpty().keys else text.lineSequence().map(::key).filter { it.isNotEmpty() }.toSet()

    companion object {
        fun parse(text: String, endpoint: String? = null, raw: Boolean = false): McpVariableDraft? {
            if (!raw) return McpVariableDraft(text, endpoint, null)
            val obj = runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
            val url = obj["serverUrl"]
            if (url != null && (url !is JsonPrimitive || !url.isString)) return null
            val serverUrl = (url as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
            val section = obj[if (serverUrl == null) "env" else "headers"]
            if (section != null && section !is JsonObject) return null
            return McpVariableDraft(text, serverUrl, obj)
        }
    }

    fun contains(name: String) = names.any { it.equals(name, ignoreCase = headers) }

    fun insert(entry: Entry, header: String? = null, bearer: Boolean = false, replace: Boolean = false): String? {
        val value = entry.publicValue ?: return null
        if (!LaunchEnvironment.validName(entry.name) || !LaunchEnvironment.validValue(value) || value.trim() != value) return null
        if (headers != (header != null)) return null
        if (header != null && (!validMcpHeader(header) || value.any { it.isISOControl() })) return null
        val name = header ?: entry.name
        if (!replace && contains(name)) return null
        val literal = if (header.equals("Authorization", true) && bearer && !value.startsWith("Bearer ", true))
            "Bearer $value" else value
        if (json != null) {
            val fields = members.orEmpty().filterKeys { !it.equals(name, ignoreCase = headers) } +
                (name to JsonPrimitive(literal))
            val updated = JsonObject(json + (field to JsonObject(fields)))
            return prettyJson.encodeToString(JsonObject.serializer(), updated)
        }

        val line = if (headers) "$name: $literal" else "$name=$literal"
        if (!contains(name)) {
            val separator = if (text.isEmpty() || text.endsWith('\n')) "" else "\n"
            return "$text$separator$line"
        }
        var replaced = false
        return text.lines().mapNotNull {
            when {
                !key(it).equals(name, ignoreCase = headers) -> it
                replaced -> null
                else -> { replaced = true; line }
            }
        }.joinToString("\n")
    }
}

internal fun appendMcpVariable(text: String, entry: Entry): String? =
    McpVariableDraft.parse(text)?.insert(entry)
