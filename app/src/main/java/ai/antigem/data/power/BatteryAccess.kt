package ai.antigem.data.power

import ai.antigem.i18n.L
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast

object BatteryAccess {
    fun unrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Only a button in a visible activity may request exemption. Revocation belongs to Android. */
    @SuppressLint("BatteryLife")
    fun open(context: Context) {
        val uri = Uri.fromParts("package", context.packageName, null)
        launch(context, buildList {
            if (!unrestricted(context)) add(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, uri))
            add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            add(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri))
        })
    }

    fun openDeveloperOptions(context: Context) = launch(context, listOf(
        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            .putExtra(":settings:fragment_args_key", "disable_phantom_process_monitor"),
        Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
    ))

    private fun launch(context: Context, intents: List<Intent>) {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            for (intent in intents) if (runCatching { activity.startActivity(intent) }.isSuccess) return
        }
        Toast.makeText(context, L.settings.power.cannotOpen, Toast.LENGTH_LONG).show()
    }
}
