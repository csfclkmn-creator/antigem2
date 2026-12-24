package ai.antigem.domain.power

import org.junit.Assert.*
import org.junit.Test

class WorkPowerPolicyTest {
    private val policy = WorkPowerPolicy()
    private val defaults = PowerOptions()
    private val minute = 60_000L

    @Test fun foregroundTimeDoesNotConsumeFirstScreenOffBudget() {
        val work = setOf("chat")
        val start = policy.update(0, work, true, defaults)
        assertTrue(start.display)
        assertTrue(start.wifi)
        assertNull(start.automaticUntil)
        assertFalse(policy.update(10 * minute, work, true, defaults).display)
        val locked = policy.update(12 * minute, work, false, defaults)
        assertFalse(locked.display)
        assertEquals(22 * minute, locked.automaticUntil)
    }

    @Test fun staleWorkCannotRenewOnUpdatesOrScreenChanges() {
        val work = setOf("member")
        policy.update(0, work, false, defaults)
        policy.update(minute, work, true, defaults)
        assertEquals(10 * minute, policy.update(9 * minute, work, false, defaults).automaticUntil)
        val expired = policy.update(10 * minute, work, false, defaults)
        assertNull(expired.nextChange)
        assertFalse(expired.wifi)
        assertNull(policy.update(11 * minute, work, false, defaults).automaticUntil)
        policy.update(12 * minute, emptySet(), false, defaults)
        assertEquals(23 * minute, policy.update(13 * minute, work, false, defaults).automaticUntil)
    }

    @Test fun overlappingJobsDoNotExtendEachOther() {
        policy.update(0, setOf("chat"), false, defaults)
        val both = policy.update(8 * minute, setOf("chat", "speech"), false, defaults)
        assertEquals(18 * minute, both.automaticUntil)
        assertEquals(10 * minute, policy.update(9 * minute, setOf("chat"), false, defaults).automaticUntil)
        assertNull(policy.update(9 * minute, emptySet(), false, defaults).nextChange)
    }

    @Test fun releasingOneOwnerPreservesTheOther() {
        policy.startManual(0)
        val both = policy.update(minute, setOf("chat"), false, defaults)
        assertEquals(60 * minute, both.manualUntil)
        assertEquals(11 * minute, both.nextChange)
        policy.stopManual()
        val remaining = policy.update(2 * minute, setOf("chat"), false, defaults)
        assertEquals(11 * minute, remaining.automaticUntil)
        assertNull(remaining.manualUntil)
        policy.startManual(3 * minute)
        assertEquals(63 * minute, policy.update(4 * minute, emptySet(), false, defaults).manualUntil)
    }

    @Test fun expiredManualLockCanBeReacquiredAndTimeoutChangesUseOriginalStart() {
        policy.startManual(0)
        assertEquals(60 * minute, policy.update(0, emptySet(), false, defaults).manualUntil)
        assertNull(policy.update(60 * minute, emptySet(), false, defaults).manualUntil)
        policy.startManual(61 * minute)
        val changed = defaults.copy(manualMinutes = 120)
        assertEquals(181 * minute, policy.update(64 * minute, emptySet(), false, changed).manualUntil)
        assertNull(policy.update(65 * minute, emptySet(), false, defaults.copy(manualMinutes = 2)).manualUntil)
        assertNull(policy.update(66 * minute, emptySet(), false, changed).manualUntil)
    }

    @Test fun switchesAndCapsAreIndependent() {
        val work = setOf("chat")
        val off = defaults.copy(automatic = false, wifi = false)
        assertTrue(policy.update(0, work, true, off).display)
        assertNull(policy.update(minute, work, false, off).automaticUntil)
        val on = defaults.copy(automaticMinutes = Int.MAX_VALUE, manualMinutes = -1, keepDisplay = false, wifi = false)
        assertFalse(policy.update(minute, work, true, on).display)
        policy.startManual(minute)
        val locked = policy.update(minute, work, false, on)
        assertFalse(locked.wifi)
        assertEquals(1441 * minute, locked.automaticUntil)
        assertEquals(2 * minute, locked.manualUntil)
    }
}
