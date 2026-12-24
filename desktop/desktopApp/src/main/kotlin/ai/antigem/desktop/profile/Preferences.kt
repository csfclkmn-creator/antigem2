package ai.antigem.desktop.profile

import ai.antigem.data.agent.codex.CodexPolicy
import ai.antigem.domain.model.AgentKind
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal sealed interface Access<out T> {
    class Ready<T>(val value: T) : Access<T>
    enum class Problem : Access<Nothing> {
        MISSING, BUSY, STALE, CORRUPT, INCOMPATIBLE, STORAGE_ERROR, LOCKED, UNAVAILABLE, CREDENTIAL_MISSING
    }
}

@Serializable
internal data class ProfilePreferences(
    val owner: ProfileOwner,
    val endpoint: EndpointId,
    val visibleAgents: Set<AgentKind> = setOf(AgentKind.AGY),
    val endpointFingerprint: String? = null,
) {
    init {
        require(visibleAgents.isNotEmpty())
        require(endpointFingerprint == null || endpointFingerprint.matches(Regex("[0-9a-f]{64}")))
    }
}

@Serializable
internal data class SessionPreferences(val showDividers: Boolean = true)

@Serializable
internal data class CodexSessionPrefs(
    val model: String = "",
    val effort: String = "",
    val permissionMode: String = CodexPolicy.MODE_AUTO,
    val pickerProvider: String = "",
) {
    init {
        require(permissionMode in CodexPolicy.MODES)
    }
}

@Serializable
internal data class DesktopHistoryPrefs(
    val pinnedIds: Set<String> = emptySet(),
    val groupByWorkspace: Boolean = false,
    val showArchived: Boolean = false,
)

@Serializable
internal data class Snapshot<T>(val scope: String, val revision: String, val preferences: T)

/** A DL02 owner and its peers share a profile UUID, never an endpoint file. */
internal data class ProfileRef(val id: ProfileId, val peer: String? = null) {
    init { require(peer == null || peer.matches(Regex("[0-9a-f]{64}"))) }
}

internal val readerEnvironment = EnvironmentId("desktop-peer-reader-v1")

internal fun ProfileOwner.reference() = ProfileRef(profile,
    installation.value.takeIf { environment == readerEnvironment })

internal class Preferences(
    private val roots: DesktopRoots,
    private val replace: (Path, Path) -> Unit = { staged, target ->
        Files.move(staged, target, ATOMIC_MOVE, REPLACE_EXISTING)
    },
) {
    // Only for an explicit chooser. Include damaged records so the user can select recovery.
    suspend fun savedProfiles(): Access<List<ProfileId>> = when (val result = savedConnections(false)) {
        is Access.Problem -> result
        is Access.Ready -> Access.Ready(result.value.map { it.id })
    }

    suspend fun savedConnections(includePeers: Boolean = true): Access<List<ProfileRef>> = storage {
        val directory = roots.config.resolve("profiles")
        val entries = try {
            Files.newDirectoryStream(directory)
        } catch (_: NoSuchFileException) {
            return@storage Access.Ready(emptyList())
        }
        val refs = mutableListOf<ProfileRef>()
        entries.use { paths ->
            for (path in paths) {
                if (!Files.isDirectory(path, NOFOLLOW_LINKS)) continue
                val id = try { ProfileId(path.fileName.toString()) } catch (_: IllegalArgumentException) { continue }
                if (Files.exists(path.resolve("profile.prefs"), NOFOLLOW_LINKS)) refs += ProfileRef(id)
                if (includePeers) Files.newDirectoryStream(path, "peer-*.prefs").use { peers ->
                    for (file in peers) {
                        val peer = file.fileName.toString().removePrefix("peer-").removeSuffix(".prefs")
                        if (peer.matches(Regex("[0-9a-f]{64}"))) refs += ProfileRef(id, peer)
                    }
                }
            }
        }
        Access.Ready(refs.sortedWith(compareBy({ it.id.value }, { it.peer })))
    }

    fun <T : Any> window(serializer: KSerializer<T>) = PreferenceFile(
        roots.config.resolve("window.prefs"), "desktop-window", serializer, replace,
        ignoreUnknownKeys = true,
    ) { _, _ -> true }

    fun history(ref: ProfileRef) = PreferenceFile(
        roots.config.resolve("profiles").resolve(ref.id.value).resolve(
            ref.peer?.let { "peer-$it-history.prefs" } ?: "history.prefs"
        ),
        "desktop-history/" + ref.id.value + (ref.peer?.let { "/$it" } ?: ""),
        DesktopHistoryPrefs.serializer(),
        replace,
        ignoreUnknownKeys = true,
    ) { _, next -> next.pinnedIds.size <= 500 && next.pinnedIds.all { it.isNotBlank() && it.length <= 256 } }

    fun appearance() = PreferenceFile(
        roots.config.resolve("appearance.prefs"), "desktop-appearance", DesktopAppearancePrefs.serializer(), replace,
    ) { _, next -> next.isValid() }

    fun profile(id: ProfileId) = profile(ProfileRef(id))

    fun profile(ref: ProfileRef) = PreferenceFile(
        roots.config.resolve("profiles").resolve(ref.id.value).resolve(
            ref.peer?.let { "peer-$it.prefs" } ?: "profile.prefs"),
        ref.id.value + (ref.peer?.let { "/$it" } ?: ""), ProfilePreferences.serializer(), replace,
    ) { previous, next ->
        next.owner.reference() == ref && (previous == null || previous.owner == next.owner &&
            (previous.endpoint != next.endpoint || previous.endpointFingerprint == null ||
                previous.endpointFingerprint == next.endpointFingerprint))
    }

    fun session(owner: SessionOwner) = PreferenceFile(
        roots.session(owner).config.resolve("session.prefs"),
        owner.key, SessionPreferences.serializer(), replace,
        beforeWrite = {
            when (val active = profile(owner.host.reference()).read()) {
                is Access.Problem -> active
                is Access.Ready -> if (active.value.preferences.owner != owner.host) Access.Problem.STALE else null
            }
        },
    ) { _, _ -> true }

    fun codex(owner: SessionOwner) = PreferenceFile(
        roots.session(owner).config.resolve("codex.prefs"),
        owner.key, CodexSessionPrefs.serializer(), replace,
        beforeWrite = {
            when (val active = profile(owner.host.reference()).read()) {
                is Access.Problem -> active
                is Access.Ready -> if (active.value.preferences.owner != owner.host) Access.Problem.STALE else null
            }
        },
    ) { _, next -> next.permissionMode in CodexPolicy.MODES }
}

/** No open writers between edits. Read and compare revisions under the same stable sidecar lock. */
internal class PreferenceFile<T : Any>(
    private val path: Path,
    private val scope: String,
    serializer: KSerializer<T>,
    private val replace: (Path, Path) -> Unit,
    private val beforeWrite: suspend () -> Access.Problem? = { null },
    private val limit: Int = 32 * 1024,
    private val ignoreUnknownKeys: Boolean = false,
    private val valid: (T?, T) -> Boolean,
) {
    private val codec = Snapshot.serializer(serializer)
    private val activeJson = if (ignoreUnknownKeys) lenientJson else json

    suspend fun read(): Access<Snapshot<T>> = storage { load() }

    /** Null revision means create only. Reload after a conflict or an ambiguous write failure. */
    suspend fun save(expectedRevision: String?, value: T): Access<Snapshot<T>> = storage {
        writer.withLock {
            beforeWrite()?.let { return@withLock it }
            privateDirectory(path.parent)
            FileChannel.open(path.resolveSibling("preferences.lock"), CREATE, WRITE, NOFOLLOW_LINKS).use { channel ->
                val lock = channel.tryLock() ?: return@withLock Access.Problem.BUSY
                lock.use {
                    val previous = when (val current = load()) {
                        is Access.Ready -> current.value
                        Access.Problem.MISSING -> null
                        is Access.Problem -> return@withLock current
                    }
                    if (previous?.revision != expectedRevision || !valid(previous?.preferences, value)) {
                        return@withLock Access.Problem.STALE
                    }
                    val snapshot = Snapshot(scope, UUID.randomUUID().toString(), value)
                    val body = activeJson.encodeToString(codec, snapshot).encodeToByteArray()
                    val buffer = ByteBuffer.allocate(HEADER + body.size)
                    buffer.putInt(SCHEMA).put(checksum(body)).put(body).flip()
                    if (buffer.remaining() > limit) return@withLock Access.Problem.STORAGE_ERROR
                    val staged = Files.createTempFile(path.parent, ".preferences-", ".tmp")
                    try {
                        FileChannel.open(staged, WRITE, NOFOLLOW_LINKS).use { output ->
                            while (buffer.hasRemaining()) output.write(buffer)
                            output.force(true)
                        }
                        replace(staged, path)
                    } finally {
                        Files.deleteIfExists(staged)
                    }
                    Access.Ready(snapshot)
                }
            }
        }
    }

    private fun load(): Access<Snapshot<T>> {
        if (Files.isSymbolicLink(path.parent)) return Access.Problem.STORAGE_ERROR
        val bytes = try {
            Files.newInputStream(path, NOFOLLOW_LINKS).use { it.readNBytes(limit + 1) }
        } catch (_: NoSuchFileException) {
            return Access.Problem.MISSING
        }
        if (bytes.size < HEADER) return Access.Problem.CORRUPT
        val input = ByteBuffer.wrap(bytes)
        if (input.int != SCHEMA) return Access.Problem.INCOMPATIBLE
        if (bytes.size > limit) return Access.Problem.CORRUPT
        val hash = ByteArray(32).also { input.get(it) }
        val body = bytes.copyOfRange(HEADER, bytes.size)
        if (!hash.contentEquals(checksum(body))) return Access.Problem.CORRUPT
        return try {
            val snapshot = activeJson.decodeFromString(codec, body.decodeToString(throwOnInvalidSequence = true))
            if (snapshot.scope != scope || !valid(null, snapshot.preferences)) Access.Problem.CORRUPT
            else Access.Ready(snapshot)
        } catch (_: IllegalArgumentException) {
            Access.Problem.CORRUPT
        } catch (_: java.nio.charset.CharacterCodingException) {
            Access.Problem.CORRUPT
        }
    }

    private companion object {
        val writer = Mutex()
        val json = Json { encodeDefaults = true }
        val lenientJson = Json { encodeDefaults = true; ignoreUnknownKeys = true }
        const val SCHEMA = 1
        const val HEADER = 4 + 32
        fun checksum(body: ByteArray) = MessageDigest.getInstance("SHA-256").digest(body)
    }
}

private suspend fun <T> storage(block: suspend () -> Access<T>): Access<T> = withContext(Dispatchers.IO) {
    try {
        block()
    } catch (_: OverlappingFileLockException) {
        Access.Problem.BUSY
    } catch (_: java.nio.file.DirectoryIteratorException) {
        Access.Problem.STORAGE_ERROR
    } catch (_: IOException) {
        Access.Problem.STORAGE_ERROR
    } catch (_: SecurityException) {
        Access.Problem.STORAGE_ERROR
    } catch (_: UnsupportedOperationException) {
        Access.Problem.STORAGE_ERROR
    }
}
