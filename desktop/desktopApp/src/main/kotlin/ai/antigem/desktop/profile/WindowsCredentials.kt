package ai.antigem.desktop.profile

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary

internal class WindowsCredentials : CredentialStore {
    private val api = Native.load("Advapi32", Advapi::class.java)
    private fun target(key: String) = WString("AntiGem/bridge/$key")

    private interface Advapi : StdCallLibrary {
        fun CredReadW(target: WString, type: Int, flags: Int, output: PointerByReference): Boolean
        fun CredWriteW(record: Credential, flags: Int): Boolean
        fun CredDeleteW(target: WString, type: Int, flags: Int): Boolean
        fun CredFree(record: Pointer)
    }

    @Structure.FieldOrder("flags", "type", "target", "comment", "timeLow", "timeHigh", "sizeBytes",
        "blob", "persist", "count", "attributes", "alias", "user")
    class Credential(pointer: Pointer? = null) : Structure(pointer) {
        @JvmField var flags = 0
        @JvmField var type = 1 // CRED_TYPE_GENERIC
        @JvmField var target: WString? = null
        @JvmField var comment: Pointer? = null
        @JvmField var timeLow = 0
        @JvmField var timeHigh = 0
        @JvmField var sizeBytes = 0
        @JvmField var blob: Pointer? = null
        @JvmField var persist = 2 // CRED_PERSIST_LOCAL_MACHINE, current user only
        @JvmField var count = 0
        @JvmField var attributes: Pointer? = null
        @JvmField var alias: Pointer? = null
        @JvmField var user: Pointer? = null
    }

    private fun failure() = when (Native.getLastError()) {
        1168 -> Access.Problem.CREDENTIAL_MISSING
        5, 1312 -> Access.Problem.LOCKED
        else -> Access.Problem.UNAVAILABLE
    }

    override fun read(key: String): Access<ByteArray> {
        val output = PointerByReference()
        if (!api.CredReadW(target(key), 1, 0, output)) return failure()
        return try {
            val record = Credential(output.value).apply { read() }
            if (record.sizeBytes !in 1..DesktopProfiles.MAX_TOKEN) Access.Problem.UNAVAILABLE
            else Access.Ready(requireNotNull(record.blob).getByteArray(0, record.sizeBytes))
        } finally {
            api.CredFree(output.value)
        }
    }

    override fun write(key: String, bytes: ByteArray): Access<Unit> = Memory(bytes.size.toLong()).use { memory ->
        try {
            memory.write(0, bytes, 0, bytes.size)
            val record = Credential().also {
                it.target = target(key)
                it.sizeBytes = bytes.size
                it.blob = memory
            }
            if (api.CredWriteW(record, 0)) Access.Ready(Unit) else failure()
        } finally {
            memory.clear()
        }
    }

    override fun remove(key: String) =
        if (api.CredDeleteW(target(key), 1, 0)) Access.Ready(Unit) else failure()
}
