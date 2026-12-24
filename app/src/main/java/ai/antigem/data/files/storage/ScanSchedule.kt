package ai.antigem.data.files.storage

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.concurrent.TimeUnit

/** One optional daily pass, regardless of how many cards have been selected. Never preempt a user. */
class ScanSchedule(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        for (loc in StorageLocation.locations(ctx)) {
            if (!enabled(ctx, loc) || !loc.accessible(ctx)) continue
            try {
                StorageScan.run(ctx, loc, loc.root, background = true) {}
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
                return Result.success()
            } catch (_: Exception) {
                // A removable volume may have disappeared. Its old snapshot remains available.
            }
        }
        return Result.success()
    }

    companion object {
        private const val NAME = "storage-idle"
        private fun prefs(ctx: Context) = ctx.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        internal fun enabled(ctx: Context, loc: StorageLocation) = prefs(ctx).getBoolean(loc.root.path, false)
        internal fun set(ctx: Context, loc: StorageLocation, enabled: Boolean) {
            val prefs = prefs(ctx)
            if (enabled) prefs.edit().putBoolean(loc.root.path, true).apply()
            else prefs.edit().remove(loc.root.path).apply()
            val manager = WorkManager.getInstance(ctx)
            if (prefs.all.isEmpty()) manager.cancelUniqueWork(NAME)
            else {
                val idle = Constraints.Builder().setRequiresCharging(true).setRequiresDeviceIdle(true).build()
                manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP,
                    PeriodicWorkRequestBuilder<ScanSchedule>(1, TimeUnit.DAYS).setConstraints(idle).build())
            }
        }
    }
}
