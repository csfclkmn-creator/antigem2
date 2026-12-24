package ai.antigem.desktop.profile

import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import java.util.Base64

/** Secret Service via libsecret. No shell, command arguments, environment variables or file fallback. */
internal class LinuxSecrets : CredentialStore {
    private val api = Native.load("secret-1", Secret::class.java)
    private val glib = Native.load("glib-2.0", Glib::class.java)

    private interface Glib : Library {
        fun g_error_free(error: Pointer)
    }

    private interface Secret : Library {
        fun secret_schema_new(name: String, flags: Int, vararg attributes: Any?): Pointer?
        fun secret_schema_unref(schema: Pointer)
        fun secret_password_lookup_sync(schema: Pointer, cancel: Pointer?, error: PointerByReference,
            vararg attributes: Any?): Pointer?
        fun secret_password_store_sync(schema: Pointer, collection: Pointer?, label: String, password: Pointer,
            cancel: Pointer?, error: PointerByReference, vararg attributes: Any?): Int
        fun secret_password_clear_sync(schema: Pointer, cancel: Pointer?, error: PointerByReference,
            vararg attributes: Any?): Int
        fun secret_password_free(password: Pointer)
    }

    private fun <T> request(operation: (Pointer, PointerByReference) -> Access<T>): Access<T> {
        val schema = api.secret_schema_new("ai.antigem.desktop.bridge", 0, "scope", 0, null)
            ?: return Access.Problem.UNAVAILABLE
        val error = PointerByReference()
        return try {
            val result = operation(schema, error)
            if (error.value != null) Access.Problem.UNAVAILABLE else result
        } finally {
            error.value?.let(glib::g_error_free)
            api.secret_schema_unref(schema)
        }
    }

    override fun read(key: String): Access<ByteArray> = request { schema, error ->
        val data = api.secret_password_lookup_sync(schema, null, error, "scope", key, null)
            ?: return@request Access.Problem.CREDENTIAL_MISSING
        try {
            val size = data.indexOf(0, 0)
            if (size !in 1L..4096L) return@request Access.Problem.UNAVAILABLE
            val encoded = data.getByteArray(0, size.toInt())
            try {
                Access.Ready(Base64.getDecoder().decode(encoded))
            } finally {
                encoded.fill(0)
            }
        } finally {
            api.secret_password_free(data)
        }
    }

    override fun write(key: String, bytes: ByteArray): Access<Unit> = request { schema, error ->
        val encoded = Base64.getEncoder().encode(bytes)
        Memory(encoded.size + 1L).use { password ->
            try {
                password.write(0, encoded, 0, encoded.size)
                password.setByte(encoded.size.toLong(), 0)
                val ok = api.secret_password_store_sync(schema, null, "AntiGem bridge", password,
                    null, error, "scope", key, null)
                if (ok != 0) Access.Ready(Unit) else Access.Problem.UNAVAILABLE
            } finally {
                password.clear()
                encoded.fill(0)
            }
        }
    }

    override fun remove(key: String): Access<Unit> = request { schema, error ->
        // libsecret clears unlocked items only. Never report success for an unconfirmed deletion.
        val removed = api.secret_password_clear_sync(schema, null, error, "scope", key, null)
        if (removed != 0) Access.Ready(Unit) else Access.Problem.UNAVAILABLE
    }
}
