package ai.antigem.data.agent.opencode

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okio.ByteString.Companion.encodeUtf8

/** Deliberately no generated toString containing the single-use credential. */
class OpenCodeWebLink private constructor(val origin: String, code: String) {
    val url = "$origin/auth/connect/$code"

    /** OpenCode v2 uses the base64url-encoded server key in its web session route. */
    fun chatUrl(sessionId: String?): String? {
        if (sessionId == null || !sessionPattern.matches(sessionId)) return null
        val key = origin.encodeUtf8().base64Url().trimEnd('=')
        return "$origin/server/$key/session/$sessionId"
    }

    companion object {
        private val sessionPattern = Regex("ses_[A-Za-z0-9_-]{1,128}")
        private val codePattern = Regex("[A-Za-z0-9_-]{22,128}")
        private val originPattern = Regex("""http://127((?:\.(?:0|[1-9][0-9]{0,2})){3}):([1-9][0-9]{0,4})""")

        internal fun fromPair(pair: JsonObject?): OpenCodeWebLink? {
            val origin = pair.str("origin") ?: return null
            val match = originPattern.matchEntire(origin) ?: return null
            if (match.groupValues[1].drop(1).split('.').any { it.toInt() > 255 }) return null
            if (match.groupValues[2].toInt() !in 1024..65535) return null
            val code = (pair?.get("code") as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
            val lifetime = pair.long("expires_in") ?: return null
            if (!codePattern.matches(code) || lifetime !in 1L..300L) return null
            return OpenCodeWebLink(origin, code)
        }
    }
}
