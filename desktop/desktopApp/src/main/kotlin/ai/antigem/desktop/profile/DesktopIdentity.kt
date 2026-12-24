package ai.antigem.desktop.profile

import ai.antigem.data.devicelink.*
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.security.*
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec

/** An installation-specific vault entry, outside the profile and session trees. */
internal class DesktopIdentity(
    private val roots: DesktopRoots,
    installation: InstallationId,
    debug: Boolean,
    private val vault: CredentialStore,
) : IdentityVault {
    private val slot = "link-v1-" + MessageDigest.getInstance("SHA-256")
        .digest("$debug\u0000${installation.value}".encodeToByteArray()).hexText()

    override fun key(action: IdentityAction): KeyPair = try {
        val root = roots.data.resolve("device-link")
        privateDirectory(root)
        FileChannel.open(root.resolve("identity.lock"), CREATE, WRITE, NOFOLLOW_LINKS).use { channel ->
            val lock = channel.tryLock() ?: throw PairFailure("identity_busy")
            lock.use {
                when (val value = vault.read(slot)) {
                    is Access.Ready -> try {
                        when (action) {
                            IdentityAction.CREATE -> throw PairFailure("already_created")
                            IdentityAction.RESET -> generate()
                            IdentityAction.LOAD -> decode(value.value)
                        }
                    } finally { value.value.fill(0) }
                    Access.Problem.CREDENTIAL_MISSING -> {
                        if (action == IdentityAction.LOAD) throw PairFailure("identity_missing")
                        generate()
                    }
                    Access.Problem.LOCKED -> throw PairFailure("identity_locked")
                    else -> throw PairFailure("identity_unavailable")
                }
            }
        }
    } catch (e: PairFailure) {
        throw e
    } catch (_: Exception) {
        throw PairFailure("identity_unavailable")
    } catch (_: LinkageError) {
        throw PairFailure("identity_unavailable")
    }

    private fun generate(): KeyPair {
        val pair = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        val secret = pair.private.encoded
        val blob = ByteBuffer.allocate(1 + 91 + secret.size).put(1).put(pair.public.encoded).put(secret).array()
        secret.fill(0)
        try {
            if (vault.write(slot, blob) !is Access.Ready) throw PairFailure("identity_unavailable")
        } finally { blob.fill(0) }
        return pair
    }

    private fun decode(blob: ByteArray): KeyPair {
        require(blob.size in 93..1024 && blob[0].toInt() == 1)
        val keys = KeyFactory.getInstance("EC")
        val secret = blob.copyOfRange(92, blob.size)
        val pair = try {
            KeyPair(keys.generatePublic(X509EncodedKeySpec(blob.copyOfRange(1, 92))),
                keys.generatePrivate(PKCS8EncodedKeySpec(secret)))
        } finally { secret.fill(0) }
        val check = Signature.getInstance("SHA256withECDSA")
        check.initSign(pair.private)
        check.update(slot.encodeToByteArray())
        val signature = check.sign()
        check.initVerify(pair.public)
        check.update(slot.encodeToByteArray())
        require(check.verify(signature))
        return pair
    }
}
