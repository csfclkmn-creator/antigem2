package ai.antigem.data.devicelink

import ai.antigem.i18n.ProtectedTexts
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class HostPermissionsTest {
    private val until = System.currentTimeMillis() / 1000 + 60
    private val tool = """{"ID":"id","Peer":"peer","Actor":{"Kind":"tool","ID":"agent"},"Operation":"input.control","Resource":"surface","Until":$until,"Version":1,"Choice":"once"}"""
    private val grant = HostGrant("id", "peer", "tool", "agent", "input.control", "surface", until, "once")
    private val live = Json.parseToJsonElement("""{"Local":"host","Grants":[$tool]}""").jsonObject

    @Test fun approvalHasNoImplicitActorOrGuestUpgrade() = runBlocking {
        val sent = mutableListOf<String>()
        val broker = HostPermissions { action, fields ->
            sent += action
            if (action == "decide") assertEquals("once", buildJsonObject(fields)["Choice"]?.jsonPrimitive?.content)
            Json.parseToJsonElement("""{"Local":"host","Profile":"profile","Review":$tool,"Reason":"Control pointer"}""").jsonObject
        }
        val review = requireNotNull(broker.snapshot().review)
        assertEquals(listOf(AccessChoice.DENY, AccessChoice.ONCE), review.choices)
        val guest = HostReview(HostGrant("id", "peer", "device", "peer", "link.status", "connection", until, ""), "", until)
        assertFalse(AccessChoice.PERSISTENT in guest.choices)
        assertTrue(runCatching { broker.decide(review, AccessChoice.ONCE) }.exceptionOrNull() is PairFailure)
        broker.whileVisible {
            assertTrue(runCatching { broker.decide(review, AccessChoice.SESSION) }.exceptionOrNull() is PairFailure)
            broker.decide(review, AccessChoice.ONCE)
        }
        assertEquals(listOf("permissions", "foreground", "decide", "background"), sent)
    }

    @Test fun stopAndLockReleaseHardware() = runBlocking {
        var released = 0
        val broker = HostPermissions { action, _ ->
            if (action == "stopGrants") throw PairFailure("offline")
            live
        }
        broker.whileVisible {
            val job = launch(start = CoroutineStart.UNDISPATCHED) {
                broker.withPlatformAccess(grant, { true }, { released++ }) { awaitCancellation() }
            }
            assertTrue(runCatching { broker.stop() }.exceptionOrNull() is PairFailure)
            job.join()
            assertTrue(job.isCancelled)
        }
        val window = launch(start = CoroutineStart.UNDISPATCHED) {
            broker.whileVisible {
                broker.withPlatformAccess(grant, { true }, { released++ }) { awaitCancellation() }
            }
        }
        window.cancelAndJoin()
        assertEquals(2, released)
    }

    @Test fun checkHostAndOSBeforeEveryEffect() = runBlocking {
        var permitted = true
        var host = true
        var released = 0
        val broker = HostPermissions { _, _ -> if (host) live else buildJsonObject {} }
        broker.whileVisible {
            for (loseHost in listOf(false, true)) {
                permitted = true
                val failure = runCatching {
                    broker.withPlatformAccess(grant, { permitted }, { released++ }) { check ->
                        host = !loseHost
                        permitted = loseHost
                        check()
                        fail("stale commit")
                    }
                }.exceptionOrNull()
                assertTrue(failure is PairFailure)
            }
        }
        assertEquals(2, released)
    }

    @Test fun idleHardwareObservesRemoteCancellation() = runBlocking {
        var connected = true
        var released = false
        val broker = HostPermissions { action, _ ->
            if (!connected && action == "checkAccess") throw PairFailure("permission_denied")
            live
        }
        val failure = runCatching {
            broker.whileVisible {
                broker.withPlatformAccess(grant, { true }, { released = true }) {
                    connected = false
                    withTimeout(4_000) { awaitCancellation() }
                }
            }
        }.exceptionOrNull()
        assertTrue(failure is PairFailure)
        assertTrue(released)
    }

    @Test fun consentLabelsAreProtected() {
        for (key in listOf("statusReason", "stopAll", "denyAccess", "allowOnce", "allowSession",
            "allowTimed", "allowPersistent", "revokeAccess", "ruleWarning", "toolWarning")) {
            assertTrue("deviceLink.$key" in ProtectedTexts.KEYS)
        }
    }
}
