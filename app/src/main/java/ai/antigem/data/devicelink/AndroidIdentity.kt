package ai.antigem.data.devicelink

import ai.antigem.BuildConfig
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.*
import java.security.spec.ECGenParameterSpec

/** This alias belongs to the app installation, never an SSH host or a restored profile. */
internal object AndroidIdentity : IdentityVault {
    private val alias = "device-link-v1.${BuildConfig.APPLICATION_ID}.${BuildConfig.BUILD_TYPE}"

    @Synchronized override fun key(action: IdentityAction): KeyPair = try {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        when (action) {
            IdentityAction.LOAD -> {
                val entry = store.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
                    ?: throw PairFailure("identity_missing")
                KeyPair(entry.certificate.publicKey, entry.privateKey)
            }
            IdentityAction.CREATE, IdentityAction.RESET -> {
                if (action == IdentityAction.CREATE && store.containsAlias(alias)) throw PairFailure("already_created")
                KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").run {
                    initialize(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256).build())
                    generateKeyPair()
                }
            }
        }
    } catch (e: PairFailure) {
        throw e
    } catch (_: Exception) {
        throw PairFailure("identity_unavailable")
    }
}
