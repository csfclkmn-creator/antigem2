package ai.antigem.data.remote.core

import org.json.JSONArray
import org.json.JSONObject

/** Contract of the existing Go bridge. No platform defaults or current owner here. */
internal object BridgeProtocol {
    const val PREFIX = "x-ag"
    const val SUFFIX = "_9qx"
    const val TOKEN_LENGTH = 12

    fun framedHeader(token: String) = "$PREFIX$token$SUFFIX"

    fun wsEndpoint(base: String, hubCsrf: Boolean): String {
        val root = base.substringBefore('?').trimEnd('/')
        val url = if (root.endsWith("/ws")) root else "$root/ws"
        return if (hubCsrf) "$url?hub_csrf=1" else url
    }

    fun status(hub: JSONObject): String =
        hub.optString("status", if (hub.optBoolean("active", false)) "online" else "stopped")

    inline fun <T> projects(array: JSONArray, create: (String, String) -> T): List<T> =
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            create(item.getString("name"), item.getString("path"))
        }
}
