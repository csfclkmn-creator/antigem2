package ai.antigem.desktop.transport

import ai.antigem.data.devicelink.*
import ai.antigem.desktop.profile.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal class LinkedRouteTest {
    @get:Rule val temp = TemporaryFolder()
    private val prefs by lazy { Preferences(DesktopRoots.current(DesktopOS.LINUX, temp.root.toPath(), emptyMap())) }
    private val profiles by lazy { DesktopProfiles(prefs) { error("Link requested a local HTTP credential") } }
    private val channels = MutableStateFlow<Map<String, PeerConnection>>(emptyMap())

    private suspend fun route(peer: Char, wait: suspend () -> Unit): LinkedRoute {
        val original = fixture()
        val owner = original.copy(host = original.host.copy(installation = InstallationId(peer.toString().repeat(64))))
        val scope = PeerScope(owner.host.profile.value, "1".repeat(64), owner.host.installation.value, "2".repeat(64))
        val channel = PeerConnection(scope, "3".repeat(64), "quic", false, Long.MAX_VALUE, PeerRole.PAIRED, false)
        channels.value += channel.peer to channel
        val service = LinkedServices(channel, channels, "fixture") {
            val prefix = byteArrayOf(0) + it.copyOfRange(132, 148)
            val handle = ByteArray(32) { 1 }
            if (it[156].toInt() == 0) prefix + handle + "fixture".encodeToByteArray()
            else {
                wait()
                prefix + byteArrayOf(1) + handle + byteArrayOf(1, peer.code.toByte())
            }
        }
        val route = LinkedRoute(owner, EndpointId.new(), service, 1)
        val value = ProfilePreferences(owner.host, route.endpoint, endpointFingerprint = route.fingerprint)
        assertTrue(prefs.profile(owner.host.profile).save(null, value) is Access.Ready)
        return route
    }

    @Test fun switchCancelsOnlyTheOldGeneration() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val first = route('a') { started.complete(Unit); awaitCancellation() }
        val second = route('b') {}
        DesktopTransport(profiles).use { slot ->
            suspend fun attach(route: LinkedRoute): OwnerService {
                slot.select(route)
                return withTimeout(3000) { slot.state.filterIsInstance<Connection.Attached>().first().service }
            }
            val old = attach(first)
            val work = async { old.projects() }
            withTimeout(3000) { started.await() }
            val current = attach(second)
            withTimeout(3000) { work.join() }
            assertTrue(work.isCancelled)
            val project = current.projects().single()
            assertEquals("b", project.name)
            assertNotNull(project.linkedId)
            assertNull(project.path)
            assertThrows(CancellationException::class.java) { runBlocking { old.projects() } }
            for (call in listOf<suspend () -> Unit>({ current.signedIn() }, { current.cancelInvocation("x") },
                { current.openCodeEvents().first() })) {
                assertEquals(Fault.REJECTED, (runCatching { call() }.exceptionOrNull() as TransportFailure).fault)
            }
            channels.value -= second.services.channel.peer
            assertEquals(Fault.OFFLINE, withTimeout(3000) { slot.state.filterIsInstance<Connection.Failed>().first() }.fault)
        }
    }

    @Test fun rootAndOwnerCannotBeSubstituted() = runBlocking {
        val route = route('a') { error("unbound request") }
        assertThrows(IllegalArgumentException::class.java) {
            LinkedRoute(fixture(), route.endpoint, route.services, 1)
        }
        DesktopTransport(profiles).use { slot ->
            slot.select(LinkedRoute(route.owner, route.endpoint, route.services, 2))
            val blocked = withTimeout(3000) { slot.state.filterIsInstance<Connection.Blocked>().first() }
            assertEquals(Access.Problem.STALE, blocked.problem)
        }
    }
}
