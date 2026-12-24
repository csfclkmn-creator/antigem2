package ai.antigem.data.files.storage

import ai.antigem.data.files.ExplorerEntry
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import android.content.Context
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A snapshot of the Files connection. Never look up a new destination for an old selection. */
internal class StorageEndpoint(ctx: Context) {
    private val base = AuthPreferences.currentBridgeHttpUrl.trimEnd('/')
    private val header = AuthPreferences.currentFramedHeader
    private val edge = AuthPreferences.edgeHeader()
    private val pcId = AuthPreferences.pcOverride?.pcId
    private val remote = AuthPreferences.isRemoteEndpoint()
    private val ubuntu = !remote && AuthPreferences(ctx).isChrootModeSync()
    val local get() = !remote && !ubuntu
    val title = when {
        ubuntu -> "Ubuntu · chroot"
        pcId != null -> AuthPreferences.pcOverride?.pcName ?: L.common.server
        remote -> L.common.server
        else -> "AntiGem · Termux"
    }

    fun current() = base == AuthPreferences.currentBridgeHttpUrl.trimEnd('/') &&
        header == AuthPreferences.currentFramedHeader && pcId == AuthPreferences.pcOverride?.pcId &&
        remote == AuthPreferences.isRemoteEndpoint() && edge == AuthPreferences.edgeHeader()

    suspend fun connect(expected: String? = null): StorageBridge {
        val info = request(JSONObject().put("op", "owner"))
        require(expected == null || expected == info.getString("instance")) { L.storage.wrongHost }
        require(info.getBoolean("chroot") == ubuntu && info.getBoolean("termux") == local) { L.storage.wrongHost }
        return StorageBridge(this, info.getString("instance"), info.getString("root"), info.getString("home"),
            info.getString("os") == "windows")
    }

    suspend fun request(body: JSONObject, progress: ((ScanProgress) -> Unit)? = null): JSONObject {
        check(current()) { L.storage.wrongHost }
        val req = Request.Builder().url("$base/api/fs/storage").header(header, "true").apply {
            edge?.let { (name, value) -> header(name, value) }
        }.post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(req)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(IOException(L.storage.unavailable, e))
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        response.use {
                            when (it.code) {
                                404, 405 -> error(L.files.fileExplorerApi.theIdeBridgeIsOutdatedRestart)
                                409 -> error(L.storage.wrongHost)
                                401, 403 -> error(L.storage.blocked)
                            }
                            check(it.isSuccessful) { L.storage.unavailable }
                            val source = requireNotNull(it.body).source()
                            while (continuation.isActive) {
                                val data = JSONObject(source.readUtf8LineStrict(24L * 1024 * 1024))
                                check(current()) { L.storage.wrongHost }
                                if (data.has("error")) error(L.storage.blocked)
                                val event = data.optJSONObject("progress")
                                if (event == null) {
                                    continuation.resume(data)
                                    return
                                }
                                progress?.invoke(ScanProgress(event.getLong("Count"), event.getLong("Bytes"),
                                    event.getString("Path"), event.groups()))
                            }
                        }
                    } catch (e: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }
                }
            })
        }
    }

    companion object {
        private val client by lazy {
            OkHttpClient.Builder().proxySelector(ai.antigem.data.remote.core.LocalDirectProxySelector)
                .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
                .connectTimeout(5, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
        }
    }
}

private fun JSONObject.groups(): Map<SpaceGroup, Long> {
    val groups = getJSONObject("Groups")
    return SpaceGroup.entries.filter { groups.has(it.name) }.associateWith { groups.getLong(it.name) }
}

private fun JSONObject.rows(key: String): List<JSONObject> {
    val array = optJSONArray(key) ?: return emptyList()
    return List(array.length()) { array.getJSONObject(it) }
}

/** Keep drive roots and UNC shares distinct even on a Unix client. */
internal open class HostPaths(private val windows: Boolean) {
    fun file(path: String): File {
        val wire = if (windows) path.replace('\\', '/') else path
        return File(if (wire.startsWith("//")) "/UNC/" + wire.drop(2) else wire)
    }
    fun path(file: File): String = when {
        windows && file.path.startsWith("/UNC/") -> "//" + file.path.drop(5)
        windows && file.path.endsWith(':') -> file.path + "/"
        else -> file.path
    }
    fun native(file: File) = if (windows) path(file).replace('/', '\\') else path(file)
}

/** Paths on this owner are host names only. No File I/O or Android file providers are used for them. */
internal class StorageBridge(
    val endpoint: StorageEndpoint, private val instance: String, val root: String, val home: String,
    windows: Boolean
) : HostPaths(windows) {
    val location = StorageLocation(file(root), endpoint.title, bridge = this)
    private fun message(op: String) = JSONObject().put("op", op).put("instance", instance)
    private fun item(row: JSONObject): SpaceItem = SpaceItem(file(row.getString("Path")), row.getLong("Bytes"),
        row.getBoolean("Directory"), row.getLong("Logical"), row.getLong("Modified"),
        row.optLong("Change").takeIf { it > 0 }, row.optString("Inode").toLongOrNull() ?: 0L,
        if (endpoint.local) null else this, row.optString("Version"), row.getBoolean("Writable"))

    suspend fun scan(folder: File, progress: (ScanProgress) -> Unit): ScanReport {
        val response = endpoint.request(message("scan").put("path", path(folder)), progress)
        val data = response.getJSONObject("report")
        val groups = data.groups()
        val byGroup = data.getJSONObject("Grouped")
        val since = data.optLong("Since")
        return ScanReport(folder, data.getLong("Bytes"), data.getLong("Logical"), data.getLong("Count"),
            data.getInt("Skipped"), groups, groups.keys.associateWith { byGroup.rows(it.name).map(::item) },
            data.rows("Children").map(::item), data.rows("Largest").map(::item), data.rows("Folders").map(::item),
            data.rows("Cleanup").map(::item), data.rows("Growth").map(::item), since,
            data.optLong("Delta").takeIf { since > 0 }, data.rows("Trend").map {
                SpaceSample(it.getLong("Time"), it.getLong("Bytes"))
            }, response.optLong("free"))
    }

    suspend fun prepare(entries: List<ExplorerEntry>): List<SpaceItem> = withContext(Dispatchers.IO) {
        check(!endpoint.local)
        val rows = JSONArray()
        for (e in entries) rows.put(JSONObject().put("Path", e.path))
        endpoint.request(message("inspect").put("actions", rows)).rows("items").map(::item)
    }

    private fun records(data: JSONObject) = data.rows("records").map {
        BinItem(it.getString("ID"), file(it.getString("Path")), location, it.getLong("Time"),
            it.optLong("Bytes").takeIf { n -> n >= 0 }, it.getBoolean("Directory"))
    }
    suspend fun list() = withContext(Dispatchers.IO) { records(endpoint.request(message("list"))) }

    private suspend fun batch(op: String, rows: List<JSONObject>): BinResult {
        val data = endpoint.request(message(op).put("actions", JSONArray(rows)))
        val error = when (data.optString("failure")) {
            "changed" -> L.storage.changed
            "conflict" -> L.storage.hostConflict
            else -> L.storage.blocked
        }
        val done = records(data)
        return BinResult(done, List(rows.size - done.size) { error })
    }

    suspend fun remove(items: List<SpaceItem>, permanent: Boolean) = withContext(Dispatchers.IO) {
        require(items.all { it.bridge === this@StorageBridge && it.writable })
        batch(if (permanent) "delete" else "trash", items.map {
            JSONObject().put("Path", path(it.file)).put("Version", it.version).put("Bytes", it.bytes)
        })
    }
    suspend fun finish(items: List<BinItem>, purge: Boolean, target: File?) = withContext(Dispatchers.IO) {
        require(items.all { it.location.bridge === this@StorageBridge })
        batch(if (purge) "purge" else "restore", items.map {
            JSONObject().put("ID", it.id).put("Destination", target?.let(::path).orEmpty())
        })
    }
}
