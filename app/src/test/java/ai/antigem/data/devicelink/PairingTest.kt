package ai.antigem.data.devicelink

import ai.antigem.i18n.ProtectedTexts
import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PairingTest {
    @Test fun qrRoundTripAndBounds() {
        val code = PairCode("A".repeat(980) + ".abc.def", 123)
        val matrix = code.matrix()
        val size = matrix.width * 4
        val pixels = IntArray(size * size) {
            if (matrix[it % size / 4, it / size / 4]) 0xff000000.toInt() else -1
        }
        assertEquals(code.text, PairCode.scan(size, size, pixels))
        assertThrows(PairFailure::class.java) { PairCode.scan(3000, 1, pixels) }
        assertThrows(PairFailure::class.java) { PairCode("x".repeat(1537), 1) }
        assertFalse(code.toString().contains(code.text))
    }

    @Test fun lockedOrReplacedSignerCannotComplete() = runBlocking {
        val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        val original = keys.generateKeyPair()
        var current = original
        val id = original.identity()
        var calls = 0
        val client = Pairing("Local", IdentityVault { current }) {
            calls++
            """{"Local":"$id","Sign":"eyJhbGciOiJFUzI1NiIsInR5cCI6ImFudGlnZW0tbGluay1wYWlyLXYxIn0.e30"}""".encodeToByteArray()
        }
        client.open()
        current = keys.generateKeyPair()
        val failure = runCatching { client.invite() }.exceptionOrNull()
        assertEquals("identity_changed", (failure as PairFailure).reason)
        assertEquals(2, calls)
        val locked = Pairing("Local", IdentityVault { throw PairFailure("identity_locked") }) { error("sent") }
        assertTrue(runCatching { locked.open() }.exceptionOrNull() is PairFailure)
    }

    @Test fun localApprovalTextIsProtected() {
        for (key in listOf("verify", "accept", "approve", "deny", "host", "requester", "mismatch")) {
            assertTrue("deviceLink.$key" in ProtectedTexts.KEYS)
        }
    }
}
