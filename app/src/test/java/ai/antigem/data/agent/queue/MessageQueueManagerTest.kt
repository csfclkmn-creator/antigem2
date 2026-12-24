package ai.antigem.data.agent.queue

import ai.antigem.domain.model.AgentKind
import ai.antigem.domain.model.ChatAttachment
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class MessageQueueManagerTest {
    private val a = QueueKey(AgentKind.AGY, "same-id", "local")
    private val b = a.copy(agent = AgentKind.CLAUDE)
    private val codex = a.copy(agent = AgentKind.CODEX)
    private var target = QueueTarget(a, busy = true, available = true)
    private val sent = mutableListOf<QueueDelivery>()
    private var saves = emptyList<ChatQueue>()
    private var settings = QueueSettings()
    private var unreadable = false
    private var fail = false
    private var readMs = 0L
    private var errors = 0
    private val turn = QueueTurn(a.chat, "running")
    private val interrupts = mutableListOf<QueueTurn>()
    private var interruptOk = true
    private val disk = object : QueueStorage {
        override fun settings() = settings
        override fun configure(settings: QueueSettings) { this@MessageQueueManagerTest.settings = settings }
        override suspend fun load() = if (unreadable) throw IOException() else saves
        override suspend fun save(queues: List<ChatQueue>, persist: Boolean): List<PendingMessage> {
            if (fail) throw IOException()
            saves = if (persist) queues else emptyList()
            return emptyList()
        }
        override suspend fun read(item: PendingMessage): PendingMessage {
            delay(readMs)
            return item
        }
    }
    private fun TestScope.manager() = MessageQueueManager(backgroundScope, disk, { target }, { key, delivery ->
        assertEquals(target.key, key)
        sent += delivery
    }, { errors++ }, { key, active, _ ->
        assertEquals(target.key, key)
        interrupts += active
        interruptOk
    }).also { runCurrent() }

    private fun MessageQueueManager.add(text: String) {
        assertEquals(QueueDecision.QUEUED, enqueueIfNeeded(text, emptyList()))
    }
    private fun MessageQueueManager.finish(failed: Boolean = false, stop: Boolean = false) {
        target = target.copy(busy = false)
        finished(target.key.agent, target.key.chat, failed, stop)
    }
    private fun TestScope.tick(ms: Long = 1000) { advanceTimeBy(ms); runCurrent() }

    @Test fun codexArrowSteersOnlyTheSelectedRow() = runTest {
        target = QueueTarget(codex, busy = true, available = true, canSendNow = true, turn = turn, canSteer = true)
        val m = manager()
        m.add("wait")
        m.add("also check the logs")
        val view = m.view.value!!
        val (first, followUp) = view.queue.items
        assertEquals(turn, view.steerTurn)
        assertFalse(view.autoReady)
        m.send(codex, followUp.id, steerTurn = view.steerTurn)
        runCurrent()
        assertEquals(turn, sent.single().steerTurn)
        assertEquals(followUp, sent.single().message)
        assertTrue(interrupts.isEmpty())
        sent.single().accepted()
        tick(5000)
        assertEquals(listOf(first), m.view.value!!.queue.items)
        assertEquals(1, sent.size)
        m.finish()
        tick()
        assertEquals(first, sent.last().message)
        assertNull(sent.last().steerTurn)
    }

    @Test fun enablingComposerSteerSendsOnlyNewMessagesToTheCurrentTurn() = runTest {
        target = QueueTarget(codex, busy = true, available = true, canSendNow = true, turn = turn, canSteer = true)
        val m = manager()
        m.add("already waiting")
        m.configure(settings.copy(steerCodex = true))
        assertTrue(m.canSteerFromComposer.value)
        m.add("check the logs")
        m.add("check the docs too")
        m.add("/compact")
        runCurrent()
        assertEquals("check the logs", sent.single().message.text)
        sent.single().accepted()
        runCurrent()
        assertEquals("check the docs too", sent.last().message.text)
        assertTrue(sent.all { it.steerTurn == turn })
        sent.last().accepted()
        runCurrent()
        assertEquals(listOf("already waiting", "/compact"), m.view.value!!.queue.items.map { it.text })
    }

    @Test fun steeringDuringATurnChangeLeavesTheMessageQueued() = runTest {
        target = QueueTarget(codex, busy = true, available = true, canSendNow = true, turn = turn, canSteer = true)
        readMs = 50
        val m = manager()
        m.add("follow-up")
        val row = m.view.value!!.queue.items.single()
        m.send(codex, row.id, steerTurn = turn)
        runCurrent()
        val nextTurn = turn.copy(id = "next")
        target = target.copy(turn = nextTurn)
        tick(50)
        assertTrue(sent.isEmpty())
        assertEquals(row, m.view.value!!.queue.items.single())
        m.send(codex, row.id, steerTurn = nextTurn)
        tick(50)
        sent.single().defer()
        runCurrent()
        assertNull(m.view.value!!.queue.paused)
        assertEquals(row, m.view.value!!.queue.items.single())
    }

    @Test fun confirmedArrowInterruptsOnlyForSelectedRowAndWaitsForReplacement() = runTest {
        target = target.copy(canSendNow = true, turn = turn)
        val m = manager()
        m.add("first")
        m.add("selected")
        m.add("last")
        val view = m.view.value!!
        val (first, selected, last) = view.queue.items
        assertTrue(view.canSendNow)
        assertFalse(view.canSend)
        assertFalse(view.autoReady)
        m.send(a, first.id, auto = true)
        m.send(a, selected.id) // no confirmation
        tick(5000)
        assertTrue(interrupts.isEmpty())
        assertTrue(sent.isEmpty())
        m.send(a, selected.id, confirmedTurn = turn)
        m.send(a, first.id, confirmedTurn = turn)
        runCurrent()
        assertEquals(listOf(turn), interrupts)
        assertFalse(m.view.value!!.canSendNow)
        assertTrue(sent.isEmpty())
        target = target.copy(busy = false, canSendNow = false, turn = null)
        m.finished(a.agent, a.chat, stopped = true)
        runCurrent()
        assertTrue(sent.single().immediate)
        assertEquals(selected, sent.single().message)
        sent.single().accepted()
        tick(5000)
        val remaining = m.view.value!!.queue
        assertEquals(listOf(first, last), remaining.items)
        assertTrue(remaining.awaitingTurn)
        assertNull(remaining.paused)
        assertEquals(1, sent.size)
        m.finish()
        tick()
        assertEquals(first, sent.last().message)
        assertFalse(sent.last().immediate)
    }

    @Test fun rejectedAndTimedOutImmediateDeliveryKeepMediaPaused() = runTest {
        val m = manager()
        val image = ChatAttachment(name = "original.png", path = "", base64 = "YWJj")
        target = target.copy(canSendNow = true, turn = turn)
        assertEquals(QueueDecision.QUEUED, m.enqueueIfNeeded("keep", listOf(image)))
        val item = m.view.value!!.queue.items.single()
        repeat(2) { attempt ->
            target = target.copy(busy = true, canSendNow = true, turn = turn)
            m.pause(a, false)
            m.send(a, item.id, confirmedTurn = turn)
            runCurrent()
            target = target.copy(busy = false, canSendNow = false, turn = null)
            m.finished(a.agent, a.chat, failed = true)
            runCurrent()
            assertEquals(attempt + 1, sent.size)
            assertTrue(sent.last().immediate)
            if (attempt == 0) sent.last().rejected()
            tick(121_000)
            sent.last().accepted() // a late acknowledgement must not remove a row under review
            m.finish()
            tick(5000)
            val q = m.view.value!!.queue
            assertEquals(QueuePause.UNCONFIRMED, q.paused)
            assertNull(q.sending)
            assertEquals(item, q.items.single())
            assertEquals(image, q.items.single().attachments.single())
            assertEquals(attempt + 1, sent.size)
        }
    }

    @Test fun staleConfirmationOrTurnChangeDuringReadNeverInterrupts() = runTest {
        target = target.copy(canSendNow = true, turn = turn)
        val m = manager()
        m.add("keep")
        val id = m.view.value!!.queue.items.single().id
        readMs = 200
        m.send(a, id, confirmedTurn = turn)
        runCurrent()
        target = target.copy(turn = turn.copy(id = "replacement"))
        m.refresh()
        tick()
        m.send(a, id, confirmedTurn = turn)
        tick()
        assertTrue(interrupts.isEmpty())
        assertTrue(sent.isEmpty())
        assertNull(m.view.value!!.queue.sending)
        assertEquals(id, m.view.value!!.queue.items.single().id)
    }

    @Test fun failedInterruptionAndMissingIdleEventNeverSendOrRetry() = runTest {
        target = target.copy(canSendNow = true, turn = turn)
        val m = manager()
        m.add("review")
        val item = m.view.value!!.queue.items.single()
        repeat(2) { attempt ->
            interruptOk = attempt == 1
            m.pause(a, false)
            m.send(a, item.id, confirmedTurn = turn)
            tick(21_000)
            assertEquals(QueuePause.UNCONFIRMED, m.view.value!!.queue.paused)
            assertEquals(item, m.view.value!!.queue.items.single())
        }
        target = target.copy(turn = null, canSendNow = false)
        m.finish()
        tick()
        assertTrue(sent.isEmpty())
        assertEquals(2, interrupts.size)
    }

    @Test fun switchingChatsDuringInterruptionKeepsOriginalRow() = runTest {
        target = target.copy(canSendNow = true, turn = turn)
        val m = manager()
        m.add("A")
        val item = m.view.value!!.queue.items.single()
        m.send(a, item.id, confirmedTurn = turn)
        runCurrent()
        target = QueueTarget(b, busy = false, available = true)
        m.refresh()
        tick()
        target = target.copy(key = a)
        m.refresh()
        tick()
        assertTrue(sent.isEmpty())
        assertEquals(QueuePause.UNCONFIRMED, m.view.value!!.queue.paused)
        assertEquals(item, m.view.value!!.queue.items.single())
    }

    @Test fun dialogHoldsAutoAndNaturalCompletionDoesNotInterrupt() = runTest {
        target = target.copy(canSendNow = true, turn = turn)
        val m = manager()
        m.add("first")
        m.add("selected")
        val item = m.view.value!!.queue.items.last()
        m.editing(item.id)
        target = target.copy(turn = null, canSendNow = false)
        m.finish()
        tick(5000)
        assertTrue(sent.isEmpty())
        m.editing(null)
        m.send(a, item.id, confirmedTurn = turn)
        runCurrent()
        assertTrue(interrupts.isEmpty())
        assertEquals(item, sent.single().message)
        assertFalse(sent.single().immediate)
        sent.single().accepted()
        tick(5000)
        assertEquals(1, sent.size)
        assertTrue(m.view.value!!.queue.awaitingTurn)
    }

    @Test fun automaticAndIdleArrowNeverUpgradeToInterruptDuringRead() = runTest {
        val m = manager()
        m.add("first")
        readMs = 200
        m.finish()
        tick()
        target = target.copy(busy = true, canSendNow = true, turn = turn)
        m.refresh()
        tick()
        assertTrue(interrupts.isEmpty())
        assertTrue(sent.isEmpty())
        target = target.copy(turn = null, canSendNow = false)
        m.finish()
        m.send(a, m.view.value!!.queue.items.single().id)
        runCurrent()
        target = target.copy(busy = true, canSendNow = true, turn = turn)
        m.refresh()
        tick()
        assertTrue(interrupts.isEmpty())
        assertTrue(sent.isEmpty())
        assertNull(m.view.value!!.queue.sending)
    }

    @Test fun defaultsAndOneAtATime() = runTest {
        val m = manager()
        assertTrue(settings.enabled && settings.automatic)
        m.add("first")
        m.add("second")
        target = target.copy(busy = false)
        m.refresh()
        tick(2000)
        assertTrue(sent.isEmpty()) // a streaming flicker alone is insufficient
        m.finish()
        tick(999)
        assertTrue(sent.isEmpty())
        tick(1)
        assertEquals("first", sent.single().message.text)
        m.send(a, sent.single().message.id)
        tick()
        assertEquals(1, sent.size)
        sent.single().accepted()
        tick(3000)
        assertEquals(1, sent.size)
        assertEquals("second", m.view.value!!.queue.items.single().text)
        m.finish()
        tick()
        assertEquals(2, sent.size)
        sent.last().accepted()
        runCurrent()
        assertNull(m.view.value)
    }

    @Test fun manualReorderEditDeleteAndSelect() = runTest {
        val m = manager()
        m.configure(settings.copy(automatic = false))
        m.add("one")
        m.add("two")
        m.add("three")
        val (first, second, third) = m.view.value!!.queue.items
        m.move(a, second.id, -1)
        assertEquals(second.id, m.view.value!!.queue.items.first().id)
        m.edit(a, third.id, "updated")
        m.remove(a, first.id)
        m.send(a, third.id)
        assertTrue(sent.isEmpty())
        m.finish()
        tick(5000)
        assertTrue(sent.isEmpty())
        m.send(a, third.id)
        runCurrent()
        assertEquals("updated", sent.single().message.text)
        m.remove(a) // cannot remove the in-flight item
        assertEquals(third.id, m.view.value!!.queue.items.single().id)
        sent.single().accepted()
        runCurrent()
        assertNull(m.view.value)
    }

    @Test fun chatSwitchAndConnectivityCancelDelay() = runTest {
        val m = manager()
        m.add("A")
        m.finish()
        tick(500)
        target = QueueTarget(b, busy = true, available = true)
        m.refresh()
        assertNull(m.view.value)
        m.add("B")
        tick()
        assertTrue(sent.isEmpty())
        target = QueueTarget(a, busy = false, available = false)
        m.refresh()
        tick()
        assertTrue(sent.isEmpty())
        target = target.copy(available = true)
        m.refresh()
        tick()
        assertEquals("A", sent.single().message.text)
        m.forget(b)
        target = target.copy(key = b)
        m.refresh()
        assertNull(m.view.value)
    }

    @Test fun pauseStopErrorAndDisabled() = runTest {
        val m = manager()
        m.add("x")
        m.finish(stop = true)
        tick()
        assertEquals(QueuePause.STOPPED, m.view.value!!.queue.paused)
        m.pause(a, false)
        m.finish(failed = true)
        tick()
        assertEquals(QueuePause.ERROR, m.view.value!!.queue.paused)
        m.pause(a, false)
        m.configure(settings.copy(enabled = false))
        tick()
        assertEquals(QueueDecision.SEND, m.enqueueIfNeeded("native", emptyList()))
        assertTrue(sent.isEmpty())
        m.configure(settings.copy(enabled = true))
        tick()
        assertEquals(1, sent.size)
    }

    @Test fun restoredOrUnconfirmedMessagesNeverRetryAutomatically() = runTest {
        val item = PendingMessage("check", emptyList())
        saves = listOf(ChatQueue(a, listOf(item), sending = item.id))
        val m = manager()
        m.finish()
        tick()
        assertTrue(sent.isEmpty())
        assertEquals(QueuePause.UNCONFIRMED, m.view.value!!.queue.paused)
        m.send(a, item.id)
        runCurrent()
        sent.single().rejected()
        tick(5000)
        assertEquals(1, sent.size)
        assertEquals(item, m.view.value!!.queue.items.single())
    }

    @Test fun limitsAreBoundedAndNonDestructive() = runTest {
        val m = manager()
        val large = ChatAttachment(name = "photo", path = "", base64 = "a".repeat(4_200_000))
        val attachments = mutableListOf(large)
        assertEquals(QueueDecision.QUEUED, m.enqueueIfNeeded("", attachments))
        attachments.clear()
        assertEquals(QueueDecision.FULL, m.enqueueIfNeeded("", listOf(large)))
        assertEquals(large, m.view.value!!.queue.items.single().attachments.single())
        m.remove(a)
        repeat(50) { m.add("message $it") }
        val first = m.view.value!!.queue.items.first()
        assertFalse(m.edit(a, first.id, "x".repeat(100_001)))
        assertEquals(QueueDecision.FULL, m.enqueueIfNeeded("51", emptyList()))
        assertEquals(50, m.view.value!!.queue.items.size)
        assertEquals(first, m.view.value!!.queue.items.first())
    }

    @Test fun selectionIsRecheckedAfterMediaRead() = runTest {
        val m = manager()
        readMs = 200
        m.add("queued")
        m.finish()
        tick()
        target = target.copy(key = b)
        m.refresh()
        tick()
        assertTrue(sent.isEmpty())
        target = target.copy(key = a)
        m.refresh()
        tick(1200)
        assertEquals("queued", sent.single().message.text)
    }

    @Test fun diskFailureKeepsItemsAndPausesSending() = runTest {
        val m = manager()
        fail = true
        m.add("keep")
        m.finish()
        tick()
        assertTrue(errors > 0)
        assertEquals(QueuePause.STORAGE, m.view.value!!.queue.paused)
        assertTrue(sent.isEmpty())
        assertEquals("keep", m.view.value!!.queue.items.single().text)
    }

    @Test fun temporaryIdRemappedAndEditsHoldTimer() = runTest {
        val m = manager()
        m.add("keep")
        m.rekey(a.agent, a.chat, "real")
        target = target.copy(key = a.copy(chat = "real"))
        m.refresh()
        m.finish()
        m.editing("editor")
        tick()
        assertTrue(sent.isEmpty())
        m.editing(null)
        tick()
        assertEquals("keep", sent.single().message.text)
    }

    @Test fun unreadableIndexIsNeverReplacedWithAnEmptyQueue() = runTest {
        val original = ChatQueue(a, listOf(PendingMessage("keep", emptyList())))
        saves = listOf(original)
        unreadable = true
        val m = manager()
        m.configure(settings.copy(automatic = false))
        assertEquals(QueueDecision.FULL, m.enqueueIfNeeded("new", emptyList()))
        tick()
        assertEquals(1, errors)
        assertEquals(listOf(original), saves)
    }

    @Test fun unconfirmedPauseSurvivesAnotherRestartAndLateFinish() = runTest {
        val item = PendingMessage("review", emptyList())
        saves = listOf(ChatQueue(a, listOf(item), paused = QueuePause.UNCONFIRMED))
        val m = manager()
        m.finish()
        tick(5000)
        assertEquals(QueuePause.UNCONFIRMED, m.view.value!!.queue.paused)
        assertTrue(sent.isEmpty())
    }
}
