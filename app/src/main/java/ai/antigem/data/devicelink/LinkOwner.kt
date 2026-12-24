package ai.antigem.data.devicelink

import java.io.*
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Only a direct child of the owning app. No shell, inherited terminal or shared log. */
internal class LinkLaunch(val executable: File, val state: File, val port: Int, private val bind: String = "127.0.0.1") {
    fun start(binding: LinkBinding): Process {
        require(port in 1..65535 && executable.isAbsolute && state.isAbsolute)
        if (executable.name !in setOf("agy_ide_bridge", "agy_ide_bridge.exe") ||
            !executable.isFile || !executable.canExecute()
        ) throw LinkFailure(LinkFault.UNAVAILABLE)
        return ProcessBuilder(
            executable.path, "--link-only", "--link-ipc", "--link-state", state.path,
            "--link-profile", binding.profile.toString(), "--link-bind", if (':' in bind) "[$bind]:$port" else "$bind:$port",
        ).start()
    }
}

/** Process-wide, constructed on first explicit use only. A window can never replace a live lease. */
internal object LinkOwner {
    private val lease = Mutex()

    suspend fun <T> bind(
        binding: LinkBinding,
        current: () -> Boolean,
        launch: () -> Process,
        use: suspend LinkSession.() -> T,
    ): T = withContext(Dispatchers.IO) {
        if (!lease.tryLock()) throw LinkFailure(LinkFault.BUSY)
        try {
            if (!current()) throw LinkFailure(LinkFault.STALE)
            val child = try {
                launch()
            } catch (e: LinkFailure) {
                throw e
            } catch (_: IOException) {
                throw LinkFailure(LinkFault.UNAVAILABLE)
            }
            supervise(binding, child, current, use)
        } finally {
            lease.unlock()
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    private suspend fun <T> supervise(
        binding: LinkBinding, child: Process, current: () -> Boolean, use: suspend LinkSession.() -> T,
    ): T = coroutineScope {
        val closing = AtomicBoolean()
        val exited = CompletableDeferred<Unit>()
        launch {
            // Drain separately even after promotion. Never mix console bytes with authenticated events.
            try {
                child.errorStream.use {
                    val scratch = ByteArray(4096)
                    while (it.read(scratch) >= 0) { /* discard */ }
                }
            } catch (_: IOException) { /* process closed */ }
        }
        launch(start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) {
                child.waitFor()
                exited.complete(Unit)
                if (!closing.get()) throw LinkFailure(LinkFault.UNAVAILABLE)
            }
        }
        val secret = ByteArray(32)
        val lifetime = coroutineContext.job
        try {
            SecureRandom().nextBytes(secret)
            val wire = LinkWire(binding, DataInputStream(child.inputStream), DataOutputStream(child.outputStream), secret)
            val session = LinkSession(wire, child, lifetime) { lifetime.isActive && !closing.get() && current() }
            try {
                session.connect(secret)
                secret.fill(0)
                session.use()
            } finally {
                closing.set(true)
                session.revoke()
            }
        } finally {
            secret.fill(0)
            closing.set(true)
            withContext(NonCancellable) {
                // EOF drains DL01 and releases its lease after bridge shutdown.
                try { child.outputStream.close() } catch (_: IOException) { child.destroy() }
                if (withTimeoutOrNull(5_000) { exited.await() } == null) child.destroy()
                child.inputStream.close()
            }
        }
    }
}

internal class LinkSession(
    private val wire: LinkWire,
    private val child: Process,
    lifetime: Job,
    private val current: () -> Boolean,
) : CoroutineScope {
    // Prompts and future platform resources must be children of this lease.
    // Agent and queue jobs remain with their independent owners.
    override val coroutineContext = Dispatchers.IO + Job(lifetime)
    private val writer = Mutex()
    private val provider = AtomicReference<Job?>()
    private val events = MutableStateFlow<LinkState?>(null)
    val state = events.asStateFlow()

    @Synchronized internal fun revoke() {
        coroutineContext.cancel()
        events.value = null
        provider.getAndSet(null)?.cancel()
    }

    private suspend fun exchange(block: () -> Pair<LinkState, ByteArray>): ByteArray = withContext(Dispatchers.IO) {
        writer.withLock {
            ensureActive()
            if (!current()) throw LinkFailure(LinkFault.STALE)
            val finished = AtomicBoolean()
            val deadline = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    delay(5_000)
                    throw LinkFailure(LinkFault.TIMEOUT)
                } finally {
                    if (!finished.get()) child.destroy()
                }
            }
            try {
                val (event, result) = block()
                synchronized(this@LinkSession) {
                    if (!current()) throw LinkFailure(LinkFault.STALE)
                    events.value = event
                }
                result
            } catch (e: LinkFailure) {
                if (e.fault != LinkFault.DENIED && e.fault != LinkFault.BIND_FAILED &&
                    e.fault != LinkFault.UNSUPPORTED) child.destroy()
                throw e
            } catch (_: IOException) {
                child.destroy()
                throw LinkFailure(LinkFault.UNAVAILABLE)
            } finally {
                finished.set(true)
                deadline.cancel()
            }
        }
    }

    internal suspend fun connect(secret: ByteArray) {
        exchange { wire.hello(secret) to byteArrayOf() }
        command(LinkCommand.REGISTER)
    }

    private suspend fun command(op: LinkCommand, bytes: ByteArray? = null, count: Int = 0) = exchange {
        wire.request(op, bytes, count)
    }

    private val enrollment = Mutex()
    @Volatile private var pairing: Pairing? = null

    suspend fun <T> withPairing(name: String, vault: IdentityVault, use: suspend Pairing.() -> T): T {
        if (!enrollment.tryLock()) throw LinkFailure(LinkFault.BUSY)
        try {
            return withContext(Dispatchers.IO) {
                val client = Pairing(name, vault, service = {
                    // Finish one bounded authenticated record before honoring cancellation.
                    // Interrupting the private pipe here would kill every sibling session.
                    withContext(NonCancellable) { command(LinkCommand.SERVICE, it, it.size) }
                }) { command(LinkCommand.ENROLL, it, it.size) }
                try {
                    client.open()
                    pairing = client
                    client.use()
                } finally {
                    pairing = null
                    client.close()
                }
            }
        } finally {
            enrollment.unlock()
        }
    }

    internal suspend fun background(value: Boolean) {
        if (value) pairing?.permissions?.release()
        command(if (value) LinkCommand.BACKGROUND else LinkCommand.FOREGROUND)
        pairing?.refreshConnections()
    }

    suspend fun refresh() { command(LinkCommand.STATUS) }
    suspend fun enable() { command(LinkCommand.ENABLE) }
    suspend fun promote() { command(LinkCommand.PROMOTE) }
    suspend fun disable() {
        provider.get()?.cancel()
        command(LinkCommand.DISABLE)
    }

    /** One explicitly opened, consented source. The caller retains URI and permission ownership.
     * Closing the source unblocks provider reads on cancellation. No whole-file buffering or paths. */
    suspend fun digest(source: InputStream): ByteArray = withContext(Dispatchers.IO) {
        source.use {
            val job = coroutineContext.job
            if (!provider.compareAndSet(null, job)) throw LinkFailure(LinkFault.BUSY)
            val interrupt = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    try { source.close() } catch (_: IOException) { /* already closed */ }
                }
            }
            val buffer = ByteArray(LINK_CHUNK)
            var complete = false
            try {
                command(LinkCommand.BEGIN)
                while (true) {
                    ensureActive()
                    val count = runInterruptible { source.read(buffer) }
                    if (count < 0) break
                    if (count == 0) throw LinkFailure(LinkFault.INVALID)
                    command(LinkCommand.CHUNK, buffer, count)
                }
                command(LinkCommand.FINISH).also { complete = true }
            } finally {
                interrupt.cancel()
                buffer.fill(0)
                try {
                    if (!complete && current()) withContext(NonCancellable) { command(LinkCommand.CANCEL) }
                } finally {
                    provider.compareAndSet(job, null)
                }
            }
        }
    }
}
