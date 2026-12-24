package ai.antigem.data.local

import ai.antigem.data.security.BoundSecrets
import ai.antigem.domain.model.AgentKind
import android.content.Context
import android.net.LocalServerSocket
import android.os.Process
import android.util.AtomicFile
import java.io.File
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Android owns the settings. Local launchers request one scope over a same-UID socket.
 * This limits ordinary inheritance, not access by other programs running under our UID. */
internal object LaunchEnvironment {
    const val GLOBAL = "global"
    const val MAX_VALUE = 8192
    private const val MAX_BYTES = 96 * 1024
    val agents = AgentKind.entries.filter { it != AgentKind.LOCAL }
    private val names = Regex("[A-Za-z_][A-Za-z0-9_]{0,127}")
    private val reserved = setOf(
        "HOME", "PATH", "PREFIX", "SHELL", "PWD", "TMPDIR", "USER", "USERPROFILE", "TERM",
        "ENV", "BASH_ENV", "IFS", "OPENCODE_PASSWORD", "OPENCODE_SERVER_PASSWORD", "OPENCODE_CONFIG"
    )
    private val keys = BoundSecrets("antigem.environment")
    private lateinit var file: AtomicFile
    private val state = MutableStateFlow<List<Entry>>(emptyList())
    val entries = state.asStateFlow()
    @Volatile var unavailable = false
        private set
    private var serving = false

    @Serializable
    class Entry(val scope: String, val name: String, val privateValue: Boolean, private val stored: String) {
        val publicValue: String? get() = if (privateValue) null else stored
        fun resolve(): String = if (privateValue) keys.decrypt(stored, "$scope/$name") else stored
    }

    fun validName(name: String) = names.matches(name) && name !in reserved &&
        !name.startsWith("LD_") && !name.startsWith("ANTIGEM_") && !name.startsWith("ANDROID_")

    fun validValue(value: String) = value.isNotEmpty() && value.length <= MAX_VALUE &&
        value.none { it == '\u0000' || it == '\n' || it == '\r' }

    private fun validScope(scope: String) = scope == GLOBAL || agents.any { it.name == scope }

    @Synchronized
    fun init(context: Context) {
        if (::file.isInitialized) return
        file = AtomicFile(File(context.noBackupFilesDir, "launch-environment.json"))
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return
        try {
            val data = file.readFully()
            require(data.size <= MAX_BYTES)
            val loaded = Json.decodeFromString<List<Entry>>(data.decodeToString())
            require(loaded.all { validScope(it.scope) && validName(it.name) && (it.privateValue || validValue(it.publicValue.orEmpty())) })
            require(loaded.distinctBy { it.scope to it.name }.size == loaded.size)
            state.value = loaded
            if (loaded.isNotEmpty()) serve()
        } catch (_: Exception) {
            unavailable = true
        }
    }

    /** A null value keeps a masked value unchanged. A null name deletes the record. */
    suspend fun change(previous: Entry?, scope: String, name: String?, value: String?, privateValue: Boolean) =
        withContext(Dispatchers.IO) {
            runCatching {
                synchronized(this@LaunchEnvironment) {
                    check(!unavailable && validScope(scope))
                    val current = state.value
                    check(previous == null || previous in current)
                    val next = current.filterNot { it === previous }.toMutableList()
                    if (name != null) {
                        require(validName(name) && next.none { it.scope == scope && it.name == name })
                        require(privateValue || value != null)
                        val text = value ?: requireNotNull(previous).resolve()
                        require(validValue(text))
                        val stored = if (privateValue) keys.encrypt(text, "$scope/$name") else text
                        next.add(Entry(scope, name, privateValue, stored))
                    }
                    next.sortWith(compareBy<Entry>({ it.scope }, { it.name }))
                    val data = Json.encodeToString(next).encodeToByteArray()
                    require(data.size <= MAX_BYTES)
                    if (next.isNotEmpty()) serve()
                    val output = file.startWrite()
                    try {
                        output.write(data)
                        file.finishWrite(output)
                    } catch (e: Exception) {
                        file.failWrite(output)
                        throw e
                    }
                    state.value = next
                }
            }.isSuccess
        }

    fun hasGlobals() = state.value.any { it.scope == GLOBAL }

    /** Pick the most specific record before decrypting. An overridden global never needs to be read. */
    internal fun select(entries: List<Entry>, scope: String): Map<String, Entry> {
        require(validScope(scope))
        val selected = linkedMapOf<String, Entry>()
        for (entry in entries) if (entry.scope == GLOBAL) selected[entry.name] = entry
        if (scope != GLOBAL) for (entry in entries) if (entry.scope == scope) selected[entry.name] = entry
        return selected
    }

    private fun serve() {
        if (serving) return
        val uid = Process.myUid()
        val server = LocalServerSocket("antigem.launch.$uid")
        serving = true
        thread(name = "AntiGem environment", isDaemon = true) {
            while (true) {
                val client = try { server.accept() } catch (_: Exception) { break }
                runCatching {
                    client.use {
                        if (it.peerCredentials.uid != uid) return@use
                        it.soTimeout = 1500
                        val input = it.inputStream
                        val request = StringBuilder()
                        while (true) {
                            val byte = input.read()
                            if (byte == 10) break
                            require(byte in 32..126 && request.length < 32)
                            request.append(byte.toChar())
                        }
                        val scope = request.toString()
                        val values = select(state.value, scope).mapValues { entry -> entry.value.resolve() }
                        it.outputStream.write(Json.encodeToString(values).encodeToByteArray())
                    }
                }
            }
            runCatching { server.close() }
            synchronized(this@LaunchEnvironment) { serving = false }
        }
    }
}
