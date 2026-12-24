package ai.antigem.data.files.storage

import ai.antigem.i18n.L
import ai.antigem.data.files.ExplorerEntry
import android.content.Context
import android.media.MediaScannerConnection
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class BinItem(
    val id: String, val original: File, val location: StorageLocation, val time: Long,
    val size: Long?, val directory: Boolean
) {
    val slot get() = File(location.bin, id)
    val payload get() = File(slot, original.name)
}

internal data class BinResult(val completed: List<BinItem>, val errors: List<String>) {
    val message get() = errors.firstOrNull()?.let { L.storage.failed(completed.size, errors.size, it) }
}

/**
 * The authoritative journal lives in private storage, never on the removable medium.
 * Write it before the rename. A crash on either side leaves the only copy at one known path.
 * Never fall back to copy-and-delete or to permanent deletion after a failed move.
 */
internal object RecycleBin {
    private val lock = Mutex()
    private const val WORK = "files-bin-expiry"
    private fun index(ctx: Context) = File(ctx.noBackupFilesDir, "recycled")
    private fun record(ctx: Context, id: String) = File(index(ctx), id)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("files-recovery", Context.MODE_PRIVATE)
    fun days(ctx: Context) = prefs(ctx).getInt("days", 30)

    fun retention(ctx: Context, days: Int) {
        require(days in listOf(0, 7, 15, 30))
        prefs(ctx).edit().putInt("days", days).apply()
        schedule(ctx)
    }

    private fun schedule(ctx: Context) {
        val manager = WorkManager.getInstance(ctx)
        if (days(ctx) == 0) manager.cancelUniqueWork(WORK)
        else manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<BinExpiryWorker>(1, TimeUnit.DAYS).build())
    }

    private fun stat(file: File) = try { Os.lstat(file.path) } catch (e: ErrnoException) {
        if (e.errno != OsConstants.ENOENT) throw e
        null
    }

    private fun mkdir(dir: File) {
        if (stat(dir) == null) Os.mkdir(dir.path, 448) // 0700
        require(OsConstants.S_ISDIR(Os.lstat(dir.path).st_mode)) { L.storage.blocked }
    }

    private fun read(meta: File, locations: List<StorageLocation>): BinItem? {
        val json = JSONObject(meta.readText())
        val loc = locations.find { it.root.path == json.getString("root") } ?: return null
        val original = File(json.getString("path"))
        require(loc.removable(original) && UUID.fromString(meta.name).toString() == meta.name)
        val item = BinItem(meta.name, original, loc, json.getLong("time"),
            json.optLong("size", -1).takeIf { it >= 0 }, json.getBoolean("dir"))
        loc.checkPath(item.slot)
        val payload = stat(item.payload) ?: return null
        if (OsConstants.S_ISDIR(payload.st_mode) != item.directory) return null
        return item
    }

    suspend fun list(ctx: Context): List<BinItem> = withContext(Dispatchers.IO) {
        lock.withLock {
            val locations = StorageLocation.locations(ctx).filter { it.accessible(ctx) }
            index(ctx).listFiles().orEmpty().mapNotNull { file ->
                ensureActive()
                runCatching { read(file, locations) }.getOrNull()
            }.sortedByDescending { it.time }
        }
    }

    private fun notifyMedia(ctx: Context, items: List<BinItem>, destination: File? = null) {
        val paths = items.asSequence().filterNot { it.location.termux }.map {
            destination?.let { folder -> File(folder, it.original.name).path } ?: it.original.path
        }.toList()
        if (paths.isEmpty()) return
        try {
            MediaScannerConnection.scanFile(ctx, paths.toTypedArray(), null, null)
        } catch (_: RuntimeException) {
            // The move already completed. A missing media index must not turn it into a failed move.
        }
    }

    private fun move(ctx: Context, item: BinItem) {
        val location = item.location
        mkdir(location.bin)
        if (!location.termux) File(location.bin, ".nomedia").createNewFile()
        Os.mkdir(item.slot.path, 448)
        val meta = record(ctx, item.id)
        try {
            mkdir(index(ctx))
            val data = JSONObject().put("root", location.root.path).put("path", item.original.path)
                .put("time", item.time).put("size", item.size ?: -1L).put("dir", item.directory)
            FileOutputStream(meta).use {
                it.write(data.toString().toByteArray())
                it.fd.sync()
            }
            Os.rename(item.original.path, item.payload.path)
        } catch (e: Exception) {
            meta.delete()
            item.slot.delete()
            throw e
        }
    }

    // lstat, including dangling links. Never use File.deleteRecursively(), which can walk a linked folder.
    private fun erase(file: File, device: Long, job: Job, depth: Int = 0) {
        job.ensureActive()
        val st = Os.lstat(file.path)
        require(st.st_dev == device && depth < 200) { L.storage.blocked }
        if (OsConstants.S_ISDIR(st.st_mode)) {
            val children = requireNotNull(file.list()) { L.storage.blocked }
            for (name in children) erase(File(file, name), device, job, depth + 1)
        }
        job.ensureActive()
        check(file.delete()) { L.storage.blocked }
    }

    private suspend fun <T> batch(ctx: Context, inputs: List<T>, purge: Boolean = false, destination: File? = null,
        action: (T, List<StorageLocation>, Job) -> BinItem) =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val locations = StorageLocation.locations(ctx).filter { it.accessible(ctx) }
                val done = mutableListOf<BinItem>()
                val errors = mutableListOf<String>()
                for (input in inputs) {
                    ensureActive()
                    try { done += action(input, locations, currentCoroutineContext().job) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { errors += e.message ?: L.storage.blocked }
                }
                if (!purge) notifyMedia(ctx, done, destination)
                BinResult(done, errors)
            }
        }

    suspend fun prepare(ctx: Context, entries: List<ExplorerEntry>): List<SpaceItem> = withContext(Dispatchers.IO) {
        val locations = StorageLocation.locations(ctx).filter { it.accessible(ctx) }
        entries.map { entry ->
            ensureActive()
            val file = StorageLocation.fromExplorer(ctx, entry.path, false, locations)
            val loc = requireNotNull(locations.firstOrNull { it.removable(file) }) { L.storage.blocked }
            loc.checkPath(file, allowLeafLink = true)
            val st = Os.lstat(file.path)
            val directory = OsConstants.S_ISDIR(st.st_mode)
            SpaceItem(file, if (directory) -1 else st.st_blocks * 512L, directory,
                st.st_size, st.st_mtime, inode = st.st_ino)
        }
    }

    private suspend fun bridgeResult(action: suspend () -> BinResult): BinResult = try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        BinResult(emptyList(), listOf(e.message ?: L.storage.unavailable))
    }

    suspend fun remove(ctx: Context, targets: List<SpaceItem>, permanent: Boolean): BinResult {
        targets.firstOrNull()?.bridge?.let { return bridgeResult { it.remove(targets, permanent) } }
        require(targets.none { it.bridge != null })
        if (!permanent) withContext(Dispatchers.IO) { runCatching { schedule(ctx) } }
        val outer = withContext(Dispatchers.Default) {
            val paths = targets.map { it.file }.toHashSet()
            targets.distinctBy { it.file }.filter { item ->
                generateSequence(item.file.parentFile) { it.parentFile }.none { it in paths }
            }
        }
        return batch(ctx, outer) { target, locations, job ->
            val file = target.file
            val loc = requireNotNull(locations.firstOrNull { it.removable(file) }) { L.storage.blocked }
            loc.checkPath(file, allowLeafLink = true)
            val st = Os.lstat(file.path)
            require(st.st_dev == Os.lstat(loc.root.path).st_dev) { L.storage.blocked }
            val dir = OsConstants.S_ISDIR(st.st_mode)
            require(target.inode == st.st_ino && target.modified == st.st_mtime &&
                target.directory == dir && (dir || target.logical == st.st_size)) { L.storage.changed }
            val item = BinItem(UUID.randomUUID().toString(), file, loc, System.currentTimeMillis(),
                if (!dir) st.st_blocks * 512L else target.bytes.takeIf { it >= 0 }, dir)
            if (permanent) erase(file, st.st_dev, job) else move(ctx, item)
            item
        }
    }

    suspend fun finish(ctx: Context, items: List<BinItem>, purge: Boolean, destination: File? = null, expiredOnly: Boolean = false): BinResult {
        items.firstOrNull()?.location?.bridge?.let { return bridgeResult { it.finish(items, purge, destination) } }
        require(items.none { it.location.bridge != null })
        return batch(ctx, items, purge, destination) { requested, locations, job ->
            val item = requireNotNull(read(record(ctx, requested.id), locations)) { L.storage.changed }
            require(requested == item) { L.storage.changed }
            val loc = item.location
            if (purge) {
                if (expiredOnly) {
                    val days = days(ctx)
                    require(days > 0 && System.currentTimeMillis() - item.time >= TimeUnit.DAYS.toMillis(days.toLong()))
                }
                erase(item.payload, Os.lstat(loc.root.path).st_dev, job)
            } else {
                val target = destination?.let { File(it, item.original.name) } ?: item.original
                require(loc.removable(target)) { L.storage.blocked }
                loc.checkPath(target, allowLeafLink = true)
                require(stat(target) == null) { L.storage.conflict(target.name) }
                Os.rename(item.payload.path, target.path)
            }
            item.slot.delete()
            record(ctx, item.id).delete()
            item
        }
    }
}

class BinExpiryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val days = RecycleBin.days(ctx)
        if (days == 0) return Result.success()
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days.toLong())
        val expired = RecycleBin.list(ctx).filter { it.time <= cutoff }
        if (expired.isNotEmpty()) RecycleBin.finish(ctx, expired, purge = true, expiredOnly = true)
        return Result.success()
    }
}
