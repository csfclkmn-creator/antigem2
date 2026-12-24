package ai.antigem.data.devicelink

import ai.antigem.AntiGemApplication
import ai.antigem.crash.CrashHandler
import ai.antigem.data.local.LocalServerManager
import android.content.ContentResolver
import android.net.Uri
import android.os.CancellationSignal
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.*
import android.app.KeyguardManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner

@Composable
internal fun hostWindowActive(): Boolean {
    val state = LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    return state.value == Lifecycle.State.RESUMED &&
        LocalContext.current.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
}

/** Explicit activation only. Keep this out of Application.onCreate and the local MCP server. */
internal suspend fun <T> ComponentActivity.withDeviceLink(
    selection: StateFlow<LinkBinding?>, port: Int, bind: String = "127.0.0.1", use: suspend LinkSession.() -> T,
): T = withContext(Dispatchers.Main.immediate) {
    val app = application as AntiGemApplication
    if (CrashHandler.isCrashProcess(app) || lifecycle.currentState == Lifecycle.State.DESTROYED) {
        throw LinkFailure(LinkFault.UNAVAILABLE)
    }
    val binding = selection.value ?: throw LinkFailure(LinkFault.STALE)
    val lifetime = coroutineContext.job
    val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
        selection.first { it !== binding }
        lifetime.cancel()
    }
    val observer = object : DefaultLifecycleObserver {
        override fun onDestroy(owner: LifecycleOwner) = lifetime.cancel()
    }
    lifecycle.addObserver(observer)
    try {
        LocalServerManager.withDeviceLink(app, binding, port, bind, { selection.value === binding }) {
            coroutineScope {
                val visibility = launch {
                    lifecycle.currentStateFlow.map { !it.isAtLeast(Lifecycle.State.STARTED) }
                        .distinctUntilChanged().collect { background(it) }
                }
                try { use() } finally { visibility.cancel() }
            }
        }
    } finally {
        watcher.cancel()
        lifecycle.removeObserver(observer)
    }
}

/** Call only for a user-selected URI with a live grant. No URI or path crosses IPC. */
internal suspend fun LinkSession.digestSelection(resolver: ContentResolver, uri: Uri): ByteArray =
    withContext(Dispatchers.IO) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw LinkFailure(LinkFault.DENIED)
        val signal = CancellationSignal()
        val interrupt = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { signal.cancel() }
        }
        try {
            val descriptor = resolver.openAssetFileDescriptor(uri, "r", signal) ?: throw LinkFailure(LinkFault.UNAVAILABLE)
            descriptor.use { digest(it.createInputStream()) }
        } catch (_: SecurityException) {
            throw LinkFailure(LinkFault.DENIED)
        } catch (e: LinkFailure) {
            throw e
        } catch (_: java.io.IOException) {
            throw LinkFailure(LinkFault.UNAVAILABLE)
        } finally {
            interrupt.cancel()
        }
    }
