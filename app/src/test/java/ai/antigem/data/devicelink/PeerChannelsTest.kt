package ai.antigem.data.devicelink

import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class PeerChannelsTest {
    private val owner = PeerScope("profile", "a".repeat(64), "b".repeat(64), "c".repeat(64))
    private val first = PeerConnection(owner, "1".repeat(64), "quic", false, Long.MAX_VALUE, PeerRole.GUEST, true)
    private val channels = MutableStateFlow(mapOf(owner.peer to first))
    private val resource = "d".repeat(64)
    private val subscription = PeerSubscription(channels, owner, resource)

    @Test fun resumeFromAppliedCursorWithoutReplay() {
        assertNull(subscription.resume(first).cursor)
        assertTrue(subscription.accept(first, 5, true) {})
        assertFalse(subscription.accept(first, 5, false) { fail() })
        val gap = assertThrows(PairFailure::class.java) { subscription.accept(first, 7, false) { fail() } }
        assertEquals("snapshot_required", gap.reason)
        assertThrows(IllegalStateException::class.java) { subscription.accept(first, 9, true) { error("failed") } }
        val request = "e".repeat(64)
        subscription.reserve(first, request)
        val second = first.copy(generation = "2".repeat(64), resumed = true)
        channels.value = mapOf(owner.peer to second)
        assertThrows(PairFailure::class.java) { subscription.confirm(first, request, Delivery.COMMITTED) }
        assertThrows(PairFailure::class.java) { subscription.accept(second, 6, false) { fail() } }
        assertEquals(ResumePoint(resource, 5, request), subscription.resume(second))
        assertEquals(Delivery.UNCERTAIN, subscription.receipt.value?.delivery)
        assertThrows(PairFailure::class.java) { subscription.reserve(second, "f".repeat(64)) }
        assertThrows(PairFailure::class.java) { subscription.confirm(second, "f".repeat(64), Delivery.COMMITTED) }
        subscription.confirm(second, request, Delivery.COMMITTED)
        assertNull(subscription.resume(second).unresolved)
        assertTrue(subscription.accept(second, 6, false) {})
        assertTrue(subscription.accept(second, 10, true) {})
        assertEquals(10L, subscription.resume(second).cursor)
    }

    @Test fun denialAndReplacementCannotResend() {
        val id = "d".repeat(64)
        subscription.resume(first)
        subscription.reserve(first, id)
        subscription.confirm(first, id, Delivery.REJECTED)
        assertThrows(PairFailure::class.java) { subscription.reserve(first, id) }
        assertNull(subscription.resume(first).unresolved)
        val changed = first.copy(owner = owner.copy(revision = "f".repeat(64)))
        channels.value = mapOf(owner.peer to changed)
        assertThrows(PairFailure::class.java) { subscription.resume(changed) }
        channels.value = mapOf(owner.peer to first)
        subscription.close()
        assertThrows(PairFailure::class.java) { subscription.resume(first) }
    }
}
