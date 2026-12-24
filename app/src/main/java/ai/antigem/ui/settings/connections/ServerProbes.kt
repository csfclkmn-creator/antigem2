package ai.antigem.ui.settings.connections

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

private fun describeNetworkError(e: Throwable): String = when (e) {
    is java.net.UnknownHostException -> L.settings.serversSettings.unknownHostName
    is java.net.SocketTimeoutException -> L.settings.serversSettings.timedOutFirewallOrWrongPort
    is java.net.ConnectException -> L.settings.serversSettings.connectionRefusedIsTheServiceRunning
    is javax.net.ssl.SSLException -> L.settings.serversSettings.tlsProblemValue(e.message?.take(80))
    is java.net.SocketException, is java.io.EOFException ->
        L.settings.serversSettings.theConnectionWasClosedAProxy
    else -> {
        val m = e.message.orEmpty()
        if (m.contains("unexpected end of stream", true) || m.contains("connection reset", true))
            L.settings.serversSettings.theConnectionWasClosedWithNo
        else m.take(100).ifBlank { e.javaClass.simpleName }
    }
}

/** HTTP reachability of the hub address (any answer below 500 means something answers; 502-504 is a proxy that cannot reach the hub). */
internal suspend fun probeHub(url: String, edge: Pair<String, String>? = null): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    try {
        val conn = URL(url).openConnection() as HttpURLConnection
        if (edge != null) conn.instanceFollowRedirects = false
        edge?.let { conn.setRequestProperty(it.first, it.second) }
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        val code = try { conn.responseCode } finally { conn.disconnect() }
        when {
            code in 502..504 -> false to L.settings.serversSettings.theProxyAnsweredCodeItCannot(code)
            code in 200..499 -> true to L.settings.serversSettings.answeredHttpCode(code)
            else -> false to L.settings.serversSettings.answeredHttpCode(code)
        }
    } catch (e: Exception) {
        false to describeNetworkError(e)
    }
}

/** Health + token check of the bridge, using the token typed in the field (even before it is saved). */
internal suspend fun probeBridge(base: String, token: String, edge: Pair<String, String>? = null): Pair<Boolean, String> = withContext(Dispatchers.IO) {
    val client = OkHttpClient.Builder().proxySelector(ai.antigem.data.remote.core.LocalDirectProxySelector)
        .followRedirects(false)
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).callTimeout(15, TimeUnit.SECONDS)
        .build()
    try {
        val health = client.newCall(Request.Builder().url("${base.trimEnd('/')}/api/health").apply { edge?.let { header(it.first, it.second) } }.build()).execute()
        health.use {
            if (!it.isSuccessful) return@withContext false to L.settings.serversSettings.healthCheckAnsweredHttpCode(it.code)
        }
        val header = AuthPreferences.buildFramedHeader(token)
        val info = client.newCall(
            Request.Builder().url("${base.trimEnd('/')}/api/server/info").header(header, "true").apply { edge?.let { header(it.first, it.second) } }.build()
        ).execute()
        info.use {
            when (it.code) {
                200 -> {
                    val json = runCatching { JSONObject(it.body?.string().orEmpty()) }.getOrNull()
                    val os = json?.optString("os").orEmpty()
                    val arch = json?.optString("arch").orEmpty()
                    val home = json?.optString("home").orEmpty()
                    true to if (home.isNotBlank()) L.settings.shell.serverHome("$os/$arch", home) else "$os/$arch"
                }
                401 -> false to L.settings.shell.tokenRejected
                404 -> true to L.settings.serversSettings.reachableOlderBridgeWithoutServerInfo
                429 -> false to L.settings.serversSettings.blockedForAWhileAfterToo
                else -> false to L.settings.serversSettings.infoAnsweredHttpCode(it.code)
            }
        }
    } catch (e: Exception) {
        false to describeNetworkError(e)
    }
}

