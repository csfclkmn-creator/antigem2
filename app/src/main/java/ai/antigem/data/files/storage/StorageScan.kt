package ai.antigem.data.files.storage

import ai.antigem.data.files.FileKind
import ai.antigem.data.files.FileKinds
import ai.antigem.i18n.L
import ai.antigem.data.local.LocalEnvironmentManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.PriorityQueue
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

internal enum class SpaceGroup {
    PROJECTS, DEPENDENCIES, BUILDS, CACHE, PACKAGES, AGENTS, MODELS, HISTORY, TEMP,
    VIDEO, IMAGE, AUDIO, DOCUMENT, ARCHIVE, APPS, OTHER
}

internal data class SpaceItem(
    val file: File, val bytes: Long, val directory: Boolean, val logical: Long = bytes,
    val modified: Long = 0, val change: Long? = null, val inode: Long = 0,
    val bridge: StorageBridge? = null, val version: String = "", val writable: Boolean = false
)

internal data class ScanProgress(val count: Long, val bytes: Long, val path: String, val groups: Map<SpaceGroup, Long>)
internal data class SpaceSample(val time: Long, val bytes: Long)
internal data class ScanReport(
    val folder: File, val bytes: Long, val logical: Long, val count: Long, val skipped: Int,
    val groups: Map<SpaceGroup, Long>, val grouped: Map<SpaceGroup, List<SpaceItem>>,
    val children: List<SpaceItem>, val largest: List<SpaceItem>, val folders: List<SpaceItem>,
    val cleanup: List<SpaceItem>, val growth: List<SpaceItem>, val since: Long, val delta: Long?,
    val trend: List<SpaceSample>, val available: Long? = null
)

/** Keep the live index independent of file count. The directory browser can drill into any of these rows. */
internal class Largest(private val limit: Int) {
    private val heap = PriorityQueue<SpaceItem>(compareBy { it.bytes })
    fun add(item: SpaceItem) {
        if (heap.size == limit) {
            if (item.bytes <= heap.peek()!!.bytes) return
            heap.remove()
        }
        heap.add(item)
    }
    fun sorted() = heap.sortedByDescending { it.bytes }
}

/** Cancel both active and queued scans, and wait for the old walk to close its directory streams. */
internal class ScanGate {
    private val owner = AtomicReference<Job?>()
    private val gate = Mutex()

    suspend fun <T> run(background: Boolean = false, work: suspend () -> T): T = coroutineScope {
        val job = currentCoroutineContext().job
        ensureActive()
        if (background) {
            if (!owner.compareAndSet(null, job)) throw CancellationException("Interactive scan in progress")
        } else owner.getAndSet(job)?.cancel()
        try {
            gate.withLock {
                ensureActive()
                work()
            }
        } finally {
            owner.compareAndSet(job, null)
        }
    }
}

internal object StorageScan {
    private val gate = ScanGate()

    suspend fun run(ctx: Context, location: StorageLocation, folder: File, background: Boolean = false,
        progress: (ScanProgress) -> Unit) = gate.run(background) {
        withContext(Dispatchers.IO) {
            location.bridge?.let { return@withContext it.scan(folder, progress) }
            require(location.accessible(ctx) && location.includes(folder)) { L.storage.blocked }
            location.checkPath(folder)
            // The Android adapter still owns disconnected scans, permission checks and scheduled work.
            // Fall back only for this phone, and only before any host walk has started.
            val endpoint = StorageEndpoint(ctx)
            val owner = if (endpoint.local && !background) try {
                endpoint.connect().takeIf { it.root == LocalEnvironmentManager.termuxFilesDir(ctx).path }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { null } else null
            val result = if (owner != null) owner.scan(folder, progress)
                else Walker(currentCoroutineContext().job, location, folder, progress).scan()
            result.withLocalHistory(ctx, currentCoroutineContext().job)
        }
    }

    private val named = mapOf(
        "node_modules" to SpaceGroup.DEPENDENCIES, ".venv" to SpaceGroup.DEPENDENCIES,
        "venv" to SpaceGroup.DEPENDENCIES, "vendor" to SpaceGroup.DEPENDENCIES,
        ".cache" to SpaceGroup.CACHE, ".npm" to SpaceGroup.CACHE, ".pnpm-store" to SpaceGroup.CACHE,
        ".yarn" to SpaceGroup.CACHE, "__pycache__" to SpaceGroup.CACHE, ".gradle" to SpaceGroup.CACHE,
        "build" to SpaceGroup.BUILDS, "target" to SpaceGroup.BUILDS, "dist" to SpaceGroup.BUILDS,
        ".next" to SpaceGroup.BUILDS, ".cxx" to SpaceGroup.BUILDS,
        ".claude" to SpaceGroup.AGENTS, ".codex" to SpaceGroup.AGENTS, ".gemini" to SpaceGroup.AGENTS,
        ".opencode" to SpaceGroup.AGENTS, ".ollama" to SpaceGroup.MODELS, "models" to SpaceGroup.MODELS,
        "checkpoints" to SpaceGroup.HISTORY, "sessions" to SpaceGroup.HISTORY
    )
    private val suggestions = setOf("node_modules", "__pycache__", ".next", ".cxx", ".cache", ".npm", ".pnpm-store")
    private val modelTypes = setOf("gguf", "onnx", "safetensors", "tflite")

    private fun media(name: String) = when (FileKinds.of(name)) {
        FileKind.VIDEO -> SpaceGroup.VIDEO
        FileKind.IMAGE -> SpaceGroup.IMAGE
        FileKind.AUDIO -> SpaceGroup.AUDIO
        FileKind.ARCHIVE -> SpaceGroup.ARCHIVE
        FileKind.DOCUMENT, FileKind.PDF, FileKind.TEXT, FileKind.MARKDOWN -> SpaceGroup.DOCUMENT
        FileKind.APK -> SpaceGroup.APPS
        else -> SpaceGroup.OTHER
    }

    private class Walker(
        val job: Job, val loc: StorageLocation, val root: File, val publish: (ScanProgress) -> Unit
    ) {
        val groups = mutableMapOf<SpaceGroup, Long>()
        val grouped = mutableMapOf<SpaceGroup, Largest>()
        val largest = Largest(250)
        val folders = Largest(250)
        val children = Largest(500)
        val cleanup = Largest(150)
        val links = HashSet<Long>()
        var bytes = 0L
        var logical = 0L
        var count = 0L
        var skipped = 0
        var nextUpdate = 0L
        var device = 0L
        val home = loc.home
        val prefix = loc.prefix
        val projects = File(home, "projects")
        val tmp = File(prefix, "tmp")
        val apt = File(prefix, "var/cache")
        val bin = loc.bin

        fun classify(dir: File, parent: SpaceGroup): SpaceGroup = when {
            !loc.termux -> SpaceGroup.OTHER
            dir == prefix -> SpaceGroup.PACKAGES
            dir == tmp -> SpaceGroup.TEMP
            dir == apt -> SpaceGroup.CACHE
            dir == projects -> SpaceGroup.PROJECTS
            parent == SpaceGroup.PACKAGES || parent == SpaceGroup.DEPENDENCIES -> parent
            else -> named[dir.name] ?: parent
        }

        fun scan(): ScanReport {
            device = Os.lstat(root.path).st_dev
            var category = SpaceGroup.OTHER
            if (loc.termux && root != loc.root) {
                generateSequence(root) { it.parentFile }.takeWhile { it != loc.root }.toList().asReversed()
                    .forEach { category = classify(it, category) }
            }
            if (loc.termux && root == loc.root) {
                for (dir in listOf(home, prefix)) if (dir.exists()) visit(dir, category, 1, false)
            } else walk(root, category, 0, false)
            job.ensureActive()
            val ranked = folders.sorted()
            val direct = children.sorted()
            return ScanReport(root, bytes, logical, count, skipped, groups.toMap(),
                grouped.mapValues { it.value.sorted() }, direct, largest.sorted(), ranked, cleanup.sorted(),
                emptyList(), 0L, null, emptyList())
        }

        private fun walk(dir: File, group: SpaceGroup, depth: Int, suggested: Boolean) {
            if (depth >= 160) { skipped++; return }
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    Files.newDirectoryStream(dir.toPath()).use { stream ->
                        for (path in stream) visit(path.toFile(), group, depth + 1, suggested)
                    }
                } else {
                    val names = dir.list() ?: throw IOException(dir.path)
                    for (name in names) visit(File(dir, name), group, depth + 1, suggested)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (depth == 0) throw e
                skipped++
            }
        }

        private fun visit(file: File, parent: SpaceGroup, depth: Int, suggested: Boolean) {
            job.ensureActive()
            if (file == bin || (!loc.termux && (file.name == "data" || file.name == "obb") && !loc.includes(file))) return
            val st = try { Os.lstat(file.path) } catch (_: Exception) { skipped++; return }
            if (st.st_dev != device || OsConstants.S_ISLNK(st.st_mode)) return
            count++
            if (count % 64 == 1L) {
                val now = SystemClock.elapsedRealtime()
                if (now >= nextUpdate) {
                    nextUpdate = now + 220
                    publish(ScanProgress(count, bytes, file.path, groups.toMap()))
                }
            }
            val directory = OsConstants.S_ISDIR(st.st_mode)
            val item: SpaceItem
            if (directory) {
                val before = bytes
                val apparent = logical
                val candidate = loc.termux && !suggested && file.name in suggestions && loc.removable(file)
                walk(file, classify(file, parent), depth, suggested || candidate)
                item = SpaceItem(file, bytes - before, true, logical - apparent, st.st_mtime, inode = st.st_ino)
                folders.add(item)
                if (candidate && item.bytes > 0) cleanup.add(item)
            } else {
                if (!OsConstants.S_ISREG(st.st_mode)) return
                if (st.st_nlink > 1 && !links.add(st.st_ino)) return
                val size = st.st_blocks * 512L
                val group = when {
                    !loc.termux -> media(file.name)
                    parent != SpaceGroup.PACKAGES && file.extension.lowercase() in modelTypes -> SpaceGroup.MODELS
                    parent == SpaceGroup.OTHER -> media(file.name)
                    else -> parent
                }
                bytes += size
                logical += st.st_size
                groups[group] = (groups[group] ?: 0) + size
                item = SpaceItem(file, size, false, st.st_size, st.st_mtime, inode = st.st_ino)
                largest.add(item)
                grouped.getOrPut(group) { Largest(120) }.add(item)
            }
            if (depth == 1) children.add(item)
        }
    }
}


private fun ScanReport.withLocalHistory(ctx: Context, job: Job): ScanReport {
    val tracked = (children + folders).associateBy { it.file.path }
    val history = File(ctx.noBackupFilesDir, "space-history").apply { mkdirs() }
    val snapshot = AtomicFile(File(history, UUID.nameUUIDFromBytes(folder.path.toByteArray()).toString()))
    val old = runCatching { JSONObject(String(snapshot.readFully(), Charsets.UTF_8)) }.getOrNull()
    val previous = old?.optJSONObject("sizes")
    val changes = tracked.values.mapNotNull { item ->
        if (previous?.has(item.file.path) != true) return@mapNotNull null
        val diff = item.bytes - previous.optLong(item.file.path)
        if (diff > 0) item.copy(change = diff) else null
    }.sortedByDescending { it.change }
    val now = System.currentTimeMillis()
    val samples = old?.optJSONArray("trend")
    val trend = buildList {
        if (samples != null) for (i in 0 until samples.length()) {
            val point = samples.optJSONObject(i) ?: continue
            add(SpaceSample(point.optLong("time"), point.optLong("bytes")))
        }
        if (skipped == 0) add(SpaceSample(now, bytes))
    }.takeLast(8)
    // Never replace a known baseline with an interrupted / unreadable scan.
    if (skipped == 0) try {
        val sizes = JSONObject()
        tracked.forEach { (p, item) -> sizes.put(p, item.bytes) }
        val series = JSONArray()
        for (sample in trend) series.put(JSONObject().put("time", sample.time).put("bytes", sample.bytes))
        val json = JSONObject().put("sizes", sizes).put("bytes", bytes).put("when", now).put("trend", series)
        val out = snapshot.startWrite()
        try {
            out.write(json.toString().toByteArray())
            job.ensureActive()
            snapshot.finishWrite(out)
        } catch (e: Exception) {
            snapshot.failWrite(out)
            throw e
        }
        history.listFiles()?.filter { !it.name.contains('.') }?.sortedByDescending { it.lastModified() }
            ?.drop(16)?.forEach { it.delete() }
    } catch (_: IOException) {
        // Full storage can prevent saving history. Keep the current scan usable for cleanup.
    }
    job.ensureActive()
    return copy(growth = if (skipped == 0) changes else emptyList(), since = old?.optLong("when") ?: 0L,
        delta = old?.takeIf { skipped == 0 }?.let { bytes - it.optLong("bytes") }, trend = trend)
}
