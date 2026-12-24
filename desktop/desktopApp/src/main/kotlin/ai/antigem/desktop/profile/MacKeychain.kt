package ai.antigem.desktop.profile

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference

internal class MacKeychain : CredentialStore {
    private val security = Native.load("Security", Security::class.java)
    private val core = Native.load("CoreFoundation", Core::class.java)
    private val service = "ai.antigem.desktop.bridge"

    private interface Core : Library {
        fun CFRelease(item: Pointer)
    }

    private interface Security : Library {
        fun SecKeychainFindGenericPassword(chain: Pointer?, sl: Int, service: String, al: Int, account: String,
            length: IntByReference?, data: PointerByReference?, item: PointerByReference?): Int
        fun SecKeychainAddGenericPassword(chain: Pointer?, sl: Int, service: String, al: Int, account: String,
            length: Int, data: ByteArray, item: PointerByReference?): Int
        fun SecKeychainItemModifyAttributesAndData(item: Pointer, attrs: Pointer?, length: Int, data: ByteArray): Int
        fun SecKeychainItemFreeContent(attrs: Pointer?, data: Pointer): Int
        fun SecKeychainItemDelete(item: Pointer): Int
    }

    private fun status(code: Int): Access<Unit> = when (code) {
        0 -> Access.Ready(Unit)
        -25300 -> Access.Problem.CREDENTIAL_MISSING
        -25308, -25293, -128 -> Access.Problem.LOCKED
        else -> Access.Problem.UNAVAILABLE
    }

    override fun read(key: String): Access<ByteArray> {
        val size = IntByReference()
        val result = PointerByReference()
        val state = status(security.SecKeychainFindGenericPassword(null, service.length, service,
            key.length, key, size, result, null))
        if (state is Access.Problem) return state
        val data = result.value ?: return Access.Problem.UNAVAILABLE
        return try {
            if (size.value !in 1..DesktopProfiles.MAX_TOKEN) Access.Problem.UNAVAILABLE
            else Access.Ready(data.getByteArray(0, size.value))
        } finally {
            security.SecKeychainItemFreeContent(null, data)
        }
    }

    override fun write(key: String, bytes: ByteArray): Access<Unit> {
        val result = item(key) { security.SecKeychainItemModifyAttributesAndData(it, null, bytes.size, bytes) }
        if (result != Access.Problem.CREDENTIAL_MISSING) return result
        return status(security.SecKeychainAddGenericPassword(null, service.length, service,
            key.length, key, bytes.size, bytes, null))
    }

    override fun remove(key: String) = item(key) { security.SecKeychainItemDelete(it) }

    private fun item(key: String, operation: (Pointer) -> Int): Access<Unit> {
        val item = PointerByReference()
        val state = status(security.SecKeychainFindGenericPassword(null, service.length, service,
            key.length, key, null, null, item))
        if (state is Access.Problem) return state
        return try {
            status(operation(item.value))
        } finally {
            core.CFRelease(item.value)
        }
    }
}
