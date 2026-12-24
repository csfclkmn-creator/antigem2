package ai.antigem.desktop.profile

import ai.antigem.domain.model.AgentKind
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.Serializable

// Only the explicit creation flow allocates local IDs. Never infer them from legacy records.
private fun checkUuid(value: String) = require(UUID.fromString(value).toString() == value)
private fun checkOpaque(value: String) = require(value.length in 1..512 && value.isNotBlank() && value.none(Char::isISOControl))

@Serializable @JvmInline internal value class ProfileId(val value: String) {
    init { checkUuid(value) }
    companion object { fun new() = ProfileId(UUID.randomUUID().toString()) }
}
@Serializable @JvmInline internal value class EndpointId(val value: String) {
    init { checkUuid(value) }
    companion object { fun new() = EndpointId(UUID.randomUUID().toString()) }
}
@Serializable @JvmInline internal value class InstallationId(val value: String) {
    init { checkOpaque(value); require(value != "self" && value != "local") }
}
@Serializable @JvmInline internal value class EnvironmentId(val value: String) {
    init { checkOpaque(value) }
}
@JvmInline internal value class WorkspaceId(val value: String) { init { checkOpaque(value) } }
@JvmInline internal value class AgentId(val value: String) { init { checkOpaque(value) } }
@JvmInline internal value class AccountId(val value: String) { init { checkOpaque(value) } }

@Serializable
internal data class ProfileOwner(
    val profile: ProfileId,
    val installation: InstallationId,
    val environment: EnvironmentId,
)

internal sealed interface Account {
    data class Provider(val provider: String, val id: AccountId) : Account {
        init { checkOpaque(provider) }
    }
    data object SignedOut : Account
    data object AccountlessLocal : Account
}

internal sealed interface Workspace {
    data object Projectless : Workspace
    data class Project(val id: WorkspaceId) : Workspace
}

// Unknown identity has no storage scope. Resolve it before constructing this object.
internal data class SessionOwner(
    val host: ProfileOwner,
    val workspace: Workspace,
    val account: Account,
    val kind: AgentKind,
    val agent: AgentId,
) {
    init { require(account != Account.AccountlessLocal || kind == AgentKind.LOCAL) }

    // Fixed field order, disjoint tags and NUL-free components. No host paths or raw IDs in filenames.
    val key: String = digest(
        "session-v1", host.profile.value, host.installation.value, host.environment.value,
        when (workspace) {
            Workspace.Projectless -> "none"
            is Workspace.Project -> "project:" + workspace.id.value
        },
        when (account) {
            Account.SignedOut -> "signed-out"
            Account.AccountlessLocal -> "local"
            is Account.Provider -> "provider:" + account.provider + "\u0000" + account.id.value
        },
        kind.name, agent.value,
    )

    fun credentialKey(endpoint: EndpointId) = digest("bridge-v1", key, endpoint.value)

    fun threadKey(id: String, provisional: Boolean): String {
        checkOpaque(id)
        return digest(if (provisional) "draft" else "thread", key, id)
    }
}

private fun digest(vararg fields: String): String =
    java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
        fields.joinToString("\u0000").encodeToByteArray(throwOnInvalidSequence = true)
    ))
