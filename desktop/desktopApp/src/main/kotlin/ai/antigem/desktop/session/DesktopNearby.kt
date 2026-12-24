package ai.antigem.desktop.session

import ai.antigem.data.devicelink.*
import java.awt.Desktop
import java.awt.desktop.SystemSleepEvent
import java.awt.desktop.SystemSleepListener
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** One JmDNS instance for the explicitly selected interface, never JmmDNS/all adapters. */
internal fun LinkListener.desktopNearby(
    interfaceName: String, advertise: Boolean = false,
): Flow<List<NearbyLink>> = nearby(interfaceName) { window, fail ->
    val nic = NetworkInterface.getByName(interfaceName) ?: throw PairFailure("address_changed")
    val address = nic.inetAddresses.toList().singleOrNull {
        it.address.contentEquals(InetAddress.getByName(window.local.host).address)
    } ?: throw PairFailure("address_changed")
    if (!nic.isUp || !nic.supportsMulticast()) throw PairFailure("discovery_unavailable")
    val type = LINK_SERVICE + "local."
    val dns = JmDNS.create(address, window.name)
    val tokens = ConcurrentHashMap<String, Long>()
    val listener = object : ServiceListener {
        override fun serviceAdded(event: ServiceEvent) {
            val token = window.found(event.name) ?: return
            tokens[event.name] = token
            if (event.info.hasData()) serviceResolved(event)
        }
        override fun serviceRemoved(event: ServiceEvent) {
            tokens.remove(event.name)
            window.lost(event.name)
        }
        override fun serviceResolved(event: ServiceEvent) {
            val token = tokens[event.name] ?: return
            val info = event.info
            if (info.getPropertyString("v") != "1") return
            if (!nic.isUp) return fail("address_changed")
            window.resolved(event.name, token, info.port, info.inetAddresses.toList())
        }
    }
    try {
        dns.addServiceListener(type, listener)
        if (advertise) dns.registerService(ServiceInfo.create(type, window.name, port, 0, 0, mapOf("v" to "1")))
        AutoCloseable {
            try { dns.removeServiceListener(type, listener) } finally { dns.close() }
        }
    } catch (e: Exception) {
        dns.close()
        throw e
    }
}

/** Manual routes also work without mDNS or system sleep notifications. */
internal fun desktopRouteEvents(route: LinkRoute): Flow<LinkRoute?> = callbackFlow {
    trySend(route)
    val desktop = if (Desktop.isDesktopSupported()) Desktop.getDesktop()
        .takeIf { it.isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP) } else null
    val listener = object : SystemSleepListener {
        override fun systemAboutToSleep(e: SystemSleepEvent) { trySend(null) }
        override fun systemAwoke(e: SystemSleepEvent) { trySend(route) }
    }
    desktop?.addAppEventListener(listener)
    awaitClose { desktop?.removeAppEventListener(listener) }
}
