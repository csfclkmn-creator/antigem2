package ai.antigem.desktop.transport

import ai.antigem.data.devicelink.*
import ai.antigem.desktop.profile.*
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal sealed interface TransportRoute

/** Explicitly bind this fingerprint during profile setup. Changing the peer,
 * pin revision, local identity or selected root requires a new binding. */
internal class LinkedRoute(
    val owner: SessionOwner,
    val endpoint: EndpointId,
    val services: LinkedServices,
    val root: Int,
) : TransportRoute {
    private val scope = services.channel.owner
    init {
        require(owner.host.installation.value == scope.peer && owner.host.profile.value == scope.profile)
        require(root in 1..16)
    }
    val fingerprint = java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
        listOf("link-v1", scope.local, scope.peer, scope.revision, root.toString()).joinToString("\u0000").encodeToByteArray()
    ))

    suspend fun validate(profiles: DesktopProfiles): Access.Problem? {
        val saved = when (val result = profiles.preferences.profile(owner.host.reference()).read()) {
            is Access.Problem -> return result
            is Access.Ready -> result.value.preferences
        }
        return if (saved.owner == owner.host && saved.endpoint == endpoint && saved.endpointFingerprint == fingerprint)
            null else Access.Problem.STALE
    }
}

internal class LinkedGeneration(
    private val route: LinkedRoute,
    private val profiles: DesktopProfiles,
    override val generation: Long,
) : OwnerService, AutoCloseable {
    override val owner = route.owner
    override val endpoint = route.endpoint
    override val hubState = MutableStateFlow(HubState.STOPPED).asStateFlow()
    private val lifetime = Job()
    private val services = route.services

    private suspend fun current() {
        lifetime.ensureActive()
        if (route.validate(profiles) != null) throw TransportFailure(Fault.ACCOUNT_CHANGED)
        services.checkLive()
        lifetime.ensureActive()
    }

    private suspend fun <T> owned(block: suspend () -> T): T = coroutineScope {
        val work = coroutineContext.job
        val stop = lifetime.invokeOnCompletion { work.cancel() }
        try {
            current()
            val result = block()
            current()
            result
        } finally { stop.dispose() }
    }

    override suspend fun projects() = owned {
        services.projects(route.root).map { Project(it.name, null, WorkspaceId(it.id)) }
    }

    suspend fun metadata() = owned { services.metadata() }
    suspend fun running(agent: LinkedAgent) = owned { services.running(agent) }

    fun watchProjects(refresh: Flow<Unit>): Flow<ProjectSnapshot> = channelFlow {
        owned {
            services.watchProjects(route.root, refresh.onEach { current() }).collect {
                current()
                send(it)
            }
        }
    }.buffer(0)

    // No implied hub, account, approval, agent execution or SSE permissions.
    override suspend fun signedIn(): Boolean = throw TransportFailure(Fault.REJECTED)
    override suspend fun cancelInvocation(cascadeId: String): Unit = throw TransportFailure(Fault.REJECTED)
    override fun openCodeEvents(): Flow<String> = flow { throw TransportFailure(Fault.REJECTED) }
    override fun close() { lifetime.cancel() }
}
