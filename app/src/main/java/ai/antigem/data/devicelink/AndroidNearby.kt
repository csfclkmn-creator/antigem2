package ai.antigem.data.devicelink

import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*

private fun LinkProperties.contains(route: LinkRoute): Boolean =
    linkAddresses.any { it.address.address.contentEquals(InetAddress.getByName(route.host).address) &&
        (route.zone.isEmpty() || route.zone == interfaceName) }

// Neither an internet capability nor a default-network route is required.
// The selected network must still own the listener address after DHCP changes.
internal fun ComponentActivity.androidRouteEvents(
    listener: LinkListener, selected: Network, route: LinkRoute,
): Flow<LinkRoute?> = callbackFlow {
    val cm = getSystemService(ConnectivityManager::class.java) ?: throw PairFailure("offline")
    val local = listener.route()
    val foreground = AtomicBoolean()
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            if (network == selected) trySend(null)
        }
        override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
            if (network != selected) return
            if (!properties.contains(local)) close(PairFailure("address_changed")) else if (foreground.get()) trySend(route)
        }
    }
    val observer = object : DefaultLifecycleObserver {
        override fun onPause(owner: LifecycleOwner) {
            foreground.set(false)
            trySend(null)
        }
        override fun onResume(owner: LifecycleOwner) {
            foreground.set(true)
            try {
                val current = cm.getLinkProperties(selected)
                when {
                    current == null -> trySend(null)
                    current.contains(local) -> trySend(route)
                    else -> close(PairFailure("address_changed"))
                }
            } catch (_: SecurityException) { close(PairFailure("network_permission")) }
        }
        override fun onDestroy(owner: LifecycleOwner) { close() }
    }
    try {
        cm.registerNetworkCallback(NetworkRequest.Builder().clearCapabilities().build(), callback)
    } catch (_: SecurityException) { throw PairFailure("network_permission") }
    lifecycle.addObserver(observer)
    awaitClose {
        lifecycle.removeObserver(observer)
        cm.unregisterNetworkCallback(callback)
    }
}.distinctUntilChanged().flowOn(Dispatchers.Main.immediate)

internal fun ComponentActivity.androidNearby(
    listener: LinkListener, selected: Network, advertise: Boolean = false,
): Flow<List<NearbyLink>> = channelFlow {
    // Older releases would advertise on every network. Keep manual routes available there.
    if (Build.VERSION.SDK_INT < 33) throw PairFailure("discovery_unavailable")
    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) throw PairFailure("offline")
    val cm = getSystemService(ConnectivityManager::class.java) ?: throw PairFailure("offline")
    val properties = try { cm.getLinkProperties(selected) } catch (_: SecurityException) {
        throw PairFailure("network_permission")
    } ?: throw PairFailure("offline")
    if (!properties.contains(listener.route())) throw PairFailure("address_changed")
    val scope = properties.interfaceName ?: throw PairFailure("address_changed")
    val nsd = getSystemService(NsdManager::class.java) ?: throw PairFailure("discovery_unavailable")
    val discoveryJob = coroutineContext.job
    val observer = object : DefaultLifecycleObserver {
        override fun onPause(owner: LifecycleOwner) { discoveryJob.cancel() }
    }
    lifecycle.addObserver(observer)
    try {
        val watch = launch {
            androidRouteEvents(listener, selected, listener.route()).collect {
                if (it == null) throw PairFailure("offline")
            }
        }
        try {
            listener.nearby(scope) { window, fail ->
                startNsd(nsd, selected, window, advertise, fail)
            }.collect { send(it) }
        } finally { watch.cancel() }
    } finally { lifecycle.removeObserver(observer) }
}.flowOn(Dispatchers.Main.immediate)

@RequiresApi(33)
@Suppress("DEPRECATION")
private fun ComponentActivity.startNsd(
    nsd: NsdManager, network: Network, window: NearbyWindow, advertise: Boolean, fail: (String) -> Unit,
): AutoCloseable {
    fun stop(action: () -> Unit) {
        try { action() } catch (_: IllegalArgumentException) {
            // Already unregistered, or registration failed before completion.
        } catch (_: SecurityException) { fail("network_permission") }
    }
    val closed = AtomicBoolean()
    val pending = Channel<Pair<NsdServiceInfo, Long>>(32)
    val resolver = CoroutineScope(Dispatchers.IO).launch {
        // Android 13 permits one in-flight resolve per manager. Late answers
        // can complete their own deferred but cannot republish lost records.
        for ((info, token) in pending) {
            val answer = CompletableDeferred<NsdServiceInfo?>()
            try {
                nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(s: NsdServiceInfo, code: Int) { answer.complete(null) }
                    override fun onServiceResolved(s: NsdServiceInfo) { answer.complete(s) }
                })
            } catch (_: SecurityException) { fail("network_permission"); break }
              catch (_: RuntimeException) { continue }
            val result = withTimeoutOrNull(5_000) { answer.await() } ?: continue
            if (result.network != network || result.attributes["v"]?.decodeToString() != "1") continue
            val addresses = if (Build.VERSION.SDK_INT >= 34) result.hostAddresses else listOfNotNull(result.host)
            window.resolved(info.serviceName, token, result.port, addresses)
        }
    }
    val discovery = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            if (info.network != network) return
            val token = window.found(info.serviceName) ?: return
            pending.trySend(info to token)
        }
        override fun onServiceLost(info: NsdServiceInfo) { window.lost(info.serviceName) }
        override fun onDiscoveryStarted(type: String) {}
        override fun onDiscoveryStopped(type: String) {}
        override fun onStartDiscoveryFailed(type: String, code: Int) { fail("discovery_unavailable") }
        override fun onStopDiscoveryFailed(type: String, code: Int) { fail("discovery_unavailable") }
    }
    val registration = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) {
            if (closed.get()) stop { nsd.unregisterService(this) }
        }
        override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) { fail("discovery_unavailable") }
        override fun onServiceUnregistered(info: NsdServiceInfo) {}
        override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) { fail("discovery_unavailable") }
    }
    val lease = AutoCloseable {
        closed.set(true)
        pending.cancel()
        resolver.cancel()
        stop { nsd.stopServiceDiscovery(discovery) }
        if (advertise) stop { nsd.unregisterService(registration) }
    }
    try {
        nsd.discoverServices(LINK_SERVICE, NsdManager.PROTOCOL_DNS_SD, network, mainExecutor, discovery)
        if (advertise) {
            val service = NsdServiceInfo().apply {
                serviceName = window.name
                serviceType = LINK_SERVICE
                port = window.local.port
                this.network = network
                setAttribute("v", "1")
            }
            nsd.registerService(service, NsdManager.PROTOCOL_DNS_SD, registration)
        }
        return lease
    } catch (e: Exception) {
        lease.close()
        throw e
    }
}
