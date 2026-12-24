package ai.antigem.data.local

import java.util.UUID
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class TerminalStartupTest {
    private fun command(text: String) = StartupCommand(UUID.randomUUID().toString(), "Test", text, true)

    @Test fun olderSettingsKeepThreeSeconds() {
        val saved = """{"id":"${UUID.randomUUID()}","title":"Router","command":"omniroute","enabled":true}"""
        val task = Json.decodeFromString<StartupCommand>(saved)
        assertEquals(3, task.delaySeconds)
        assertEquals(3_000L, task.remainingDelayMs(0L))
    }

    @Test fun delayUsesOneStartTimeAndPreservesOrderForTies() {
        val later = command("later").copy(delaySeconds = 10)
        val now = command("now").copy(delaySeconds = 0)
        val first = command("first").copy(delaySeconds = 2)
        val second = command("second").copy(delaySeconds = 2)
        val invalid = command("negative").copy(delaySeconds = -1)
        assertEquals(listOf(now, first, second, later),
            StartupBatch().claim(listOf(later, first, invalid, now, second)))
        assertEquals(0L, now.remainingDelayMs(0L))
        assertEquals(0L, second.remainingDelayMs(2_500L))
        assertEquals(7_500L, later.remainingDelayMs(2_500L))
    }

    @Test fun firstOpenClaimsEachEnabledEntryOnce() {
        val first = command("omniroute")
        val second = command("echo 'another tab'")
        val tasks = listOf(first, first, command("ignored").copy(enabled = false), second)
        val app = StartupBatch()
        assertEquals(listOf(first, second), app.claim(tasks))
        assertTrue(app.claim(tasks).isEmpty())
        assertEquals(listOf(first, second), StartupBatch().claim(tasks))
    }

    @Test fun settingsEditsWaitUntilTheNextColdStart() {
        val app = StartupBatch()
        assertTrue(app.claim(emptyList()).isEmpty())
        assertTrue(app.claim(listOf(command("later"))).isEmpty())
    }

    @Test fun terminalInputRejectsExtraKeystrokesAndInvalidIds() {
        val task = command("echo ok")
        assertTrue(task.valid())
        for (line in listOf("", " ", "echo a\necho b", "a\rb", "a\u001b", "a\u0000")) {
            assertFalse(task.copy(command = line).valid())
        }
        assertFalse(task.copy(id = "invalid").valid())
        assertFalse(task.toString().contains(task.command))
    }
}
