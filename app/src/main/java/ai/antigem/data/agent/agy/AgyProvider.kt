package ai.antigem.data.agent.agy

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyAccounts
import ai.antigem.data.remote.services.AgyAuthService
import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.system.Os
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** One persistent provider choice for the phone's managed hub, shared by both windows. */
object AgyProvider {
    enum class Problem { STORAGE, RESTART, RUNNING }
    data class State(
        val saved: Boolean = false,
        val enabled: Boolean = false,
        val busy: Boolean = false,
        val pending: Boolean = false,
        val problem: Problem? = null,
        val generation: Long = 0
    )

    private const val ALIAS = "antigem.agy.gemini"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val current = MutableStateFlow(State())
    val state = current.asStateFlow()
    private lateinit var app: Context
    private lateinit var file: AtomicFile
    private lateinit var prefs: AuthPreferences
    // Only the ciphertext survives a request. Never expose it through UI, logs or a bridge response.
    private var ciphertext = ""
    @Volatile private var socketPath: String? = null

    fun init(context: Context, preferences: AuthPreferences) {
        app = context.applicationContext
        prefs = preferences
        file = AtomicFile(File(app.noBackupFilesDir, "agy-provider.json"))
        try {
            val data = JSONObject(file.readFully().decodeToString())
            ciphertext = data.getString("key")
            val enabled = data.getBoolean("enabled")
            current.value = State(saved = ciphertext.isNotEmpty(), enabled = enabled, pending = enabled)
        } catch (_: java.io.FileNotFoundException) {
            // First launch uses the existing Google account.
        } catch (_: Exception) {
            current.value = State(enabled = true, pending = true, problem = Problem.STORAGE)
        }
    }

    fun local() = ::prefs.isInitialized && !AuthPreferences.isRemoteEndpoint() &&
        (!prefs.isChrootModeSync() || !ChrootManager.isActiveNow())

    fun supported() = local() && prefs.getAgyBridgeBinaryPathSync().trim()
        .ifBlank { AuthPreferences.DEFAULT_BRIDGE_BINARY_PATH } == AuthPreferences.DEFAULT_BRIDGE_BINARY_PATH
    fun enabled() = current.value.enabled && local()
    fun blocked() = current.value.pending && local()

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        require(cipher.iv.size == 12)
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.encodeToByteArray()), Base64.NO_WRAP)
    }

    private fun decrypt(): String {
        val bytes = Base64.decode(ciphertext, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        return cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
    }

    private fun persist(value: String, enabled: Boolean) {
        val data = JSONObject().put("key", value).put("enabled", enabled).toString().encodeToByteArray()
        val output = file.startWrite()
        try {
            output.write(data)
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
        ciphertext = value
    }

    // Only called from the native phone launch. Never add a credential to a shell command.
    fun launchFlags(): String {
        val path = File(app.noBackupFilesDir, "agy-" + UUID.randomUUID().toString().take(12)).absolutePath
        socketPath = path
        val required = current.value.enabled || current.value.pending
        if (required) {
            scope.launch {
                lock.withLock {
                    if (path == socketPath && (current.value.enabled || current.value.pending)) applyToHub(path, true)
                }
            }
        }
        return " --agy-provider-socket=$path" + if (required) " --agy-key-required" else ""
    }

    fun save(value: String) {
        val key = value.trim()
        if (key.isNotEmpty() && key.length <= 512 && key.all { it.code in 33..126 }) change(replacement = key)
    }
    fun select(enabled: Boolean) = change(select = enabled)
    fun delete() = change(select = false, replacement = "")
    fun retry() = change(retry = true)

    private fun change(select: Boolean? = null, replacement: String? = null, retry: Boolean = false) {
        if (!lock.tryLock()) return
        scope.launch {
            val old = current.value
            try {
                if (!supported()) return@launch
                val enabled = select ?: old.enabled
                val restart = retry || enabled != old.enabled || (enabled && replacement != null)
                if (restart && AgyAccounts.replyRunning()) {
                    current.value = old.copy(problem = Problem.RUNNING)
                    return@launch
                }
                current.value = old.copy(busy = true, problem = null)
                val value = when (replacement) {
                    null -> ciphertext
                    "" -> ""
                    else -> encrypt(replacement)
                }
                check(!enabled || value.isNotBlank())
                if (!retry) persist(value, enabled)
                if (replacement == "") {
                    runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
                }
                current.value = old.copy(saved = value.isNotBlank(), enabled = enabled, busy = restart,
                    pending = restart || old.pending, problem = null)
                if (restart) applyToHub(socketPath, false)
            } catch (_: Exception) {
                current.value = old.copy(problem = Problem.STORAGE)
            } finally {
                lock.unlock()
            }
        }
    }

    private suspend fun applyToHub(path: String?, starting: Boolean) {
        val choice = current.value
        current.value = choice.copy(busy = true, pending = true, problem = null)
        var problem: Problem? = Problem.RESTART
        try {
            check(path != null && local())
            if (starting) {
                withTimeout(45_000) {
                    while (!File(path).exists() && path == socketPath) delay(150)
                }
            }
            LocalSocket().use { socket ->
                socket.connect(LocalSocketAddress(path, LocalSocketAddress.Namespace.FILESYSTEM))
                socket.soTimeout = 40_000
                val peer = socket.peerCredentials
                check(peer.uid == android.os.Process.myUid())
                val bundled = File(LocalEnvironmentManager.getBinDir(app), "agy_ide_bridge")
                val running = Os.stat("/proc/${peer.pid}/exe")
                val expected = Os.stat(bundled.absolutePath)
                check(running.st_dev == expected.st_dev && running.st_ino == expected.st_ino)
                check(path == socketPath && supported())
                val request = JSONObject().put("mode", if (choice.enabled) "gemini" else "account")
                if (choice.enabled) {
                    problem = Problem.STORAGE
                    request.put("key", decrypt())
                    problem = Problem.RESTART
                }
                socket.outputStream.write(request.toString().encodeToByteArray())
                check(socket.inputStream.bufferedReader().readLine() == "ok")
            }
            // A successful process launch alone does not prove which provider the CLI chose.
            withTimeout(20_000) {
                while (true) {
                    check(local() && path == socketPath)
                    if (AgyAuthService.instance.matchesProvider(choice.enabled)) break
                    delay(500)
                }
            }
            problem = null
        } catch (_: Exception) {
            // Static errors only. No raw provider, socket or keystore exception reaches logs or UI.
        } finally {
            current.value = choice.copy(busy = false, pending = problem != null, problem = problem,
                generation = choice.generation + 1)
        }
    }
}
