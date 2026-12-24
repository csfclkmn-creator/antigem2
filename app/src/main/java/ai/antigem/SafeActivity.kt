package ai.antigem

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity

/**
 * Base [ComponentActivity] that drops unreadable saved view hierarchy state on recreate
 * (e.g. a system/ROM view leaving a Parcelable whose CREATOR cannot be read back).
 * Compose `rememberSaveable` state is restored separately via SavedStateRegistry.
 */
open class SafeComponentActivity : ComponentActivity() {
    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        try {
            super.onRestoreInstanceState(savedInstanceState)
        } catch (e: RuntimeException) {
            Log.w(javaClass.simpleName, "Skipped restoring view state", e)
        }
    }
}

/**
 * Base [Activity] with the same [onRestoreInstanceState] guard as [SafeComponentActivity].
 */
open class SafeActivity : Activity() {
    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        try {
            super.onRestoreInstanceState(savedInstanceState)
        } catch (e: RuntimeException) {
            Log.w(javaClass.simpleName, "Skipped restoring view state", e)
        }
    }
}

/** Alternate launchers must not start a terminal, script or mini app before the first Alpha opt-in.
 * Open Main without forwarding a foreign intent. The user can repeat the original action after setup. */
internal fun Activity.redirectToAlphaPreview(): Boolean {
    if ((application as? AntiGemApplication)?.waitingForAlpha != true) return false
    startActivity(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_MAIN))
    finish()
    return true
}
