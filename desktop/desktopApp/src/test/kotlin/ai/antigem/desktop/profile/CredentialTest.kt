package ai.antigem.desktop.profile

import ai.antigem.desktop.profile.Access.Problem
import com.sun.jna.NativeLibrary
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal class CredentialTest {
    @get:Rule val temp = TemporaryFolder()
    private val roots get() = DesktopRoots.current(DesktopOS.LINUX, temp.root.toPath(), emptyMap())
    private val owner = fixture()
    private val route = EndpointId.new()
    private val token = "synthetic-test-token".encodeToByteArray()
    private val vault = FakeStore()
    private val profiles by lazy { DesktopProfiles(Preferences(roots)) { vault } }

    private class FakeStore : CredentialStore {
        val records = mutableMapOf<String, ByteArray>()
        var locked = false
        var onLookup = {}
        override fun read(key: String): Access<ByteArray> {
            onLookup()
            if (locked) return Problem.LOCKED
            return records[key]?.let { Access.Ready(it.clone()) } ?: Problem.CREDENTIAL_MISSING
        }

        override fun write(key: String, bytes: ByteArray): Access<Unit> {
            if (locked) return Problem.LOCKED
            records[key] = bytes.clone()
            return Access.Ready(Unit)
        }

        override fun remove(key: String): Access<Unit> {
            if (locked) return Problem.LOCKED
            records.remove(key)?.fill(0)
            return Access.Ready(Unit)
        }
    }

    private suspend fun createProfile(): Snapshot<ProfilePreferences> {
        val file = profiles.preferences.profile(owner.host.profile)
        return (file.save(null, ProfilePreferences(owner.host, route)) as Access.Ready).value
    }

    @Test fun missingLockedOrUnavailableNeverConstructsClient() = runBlocking {
        val reject = { _: SessionOwner, _: EndpointId, _: ByteArray -> fail("Unexpected client") }
        assertEquals(Problem.MISSING, profiles.withConnectionInputs(owner, route, reject))
        createProfile()
        assertEquals(Problem.CREDENTIAL_MISSING, profiles.withConnectionInputs(owner, route, reject))
        vault.locked = true
        assertEquals(Problem.LOCKED, profiles.saveBridgeToken(owner, route, token))
        assertEquals(Problem.LOCKED, profiles.withConnectionInputs(owner, route, reject))
        val missing = DesktopProfiles(Preferences(roots)) { throw UnsatisfiedLinkError("native detail") }
        assertEquals(Problem.UNAVAILABLE, missing.withConnectionInputs(owner, route, reject))
        assertEquals(Problem.STALE, profiles.withConnectionInputs(owner, EndpointId.new(), reject))
    }

    @Test fun signOutIsScopedAndTokenIsNeverPersistedInPreferences() = runBlocking {
        createProfile()
        val second = owner.copy(account = Account.Provider("provider", AccountId("two")))
        assertTrue(profiles.saveBridgeToken(owner, route, token) is Access.Ready)
        assertTrue(profiles.saveBridgeToken(second, route, byteArrayOf(77)) is Access.Ready)
        val restart = DesktopProfiles(Preferences(roots)) { vault }
        val borrowed = restart.withConnectionInputs(owner, route) { selected, endpoint, bytes ->
            assertEquals(owner, selected)
            assertEquals(route, endpoint)
            assertArrayEquals(token, bytes)
            bytes
        } as Access.Ready
        assertArrayEquals(ByteArray(token.size), borrowed.value)
        assertFalse(borrowed.toString().contains(token.decodeToString()))
        assertEquals(Problem.CREDENTIAL_MISSING, restart.withConnectionInputs(
            owner.copy(workspace = Workspace.Projectless), route) { _, _, _ -> fail() })
        vault.locked = true
        assertEquals(Problem.LOCKED, restart.forgetBridgeToken(owner, route))
        vault.locked = false
        assertTrue(restart.forgetBridgeToken(owner, route) is Access.Ready)
        assertEquals(Problem.CREDENTIAL_MISSING, restart.withConnectionInputs(owner, route) { _, _, _ -> fail() })
        val result = restart.withConnectionInputs(second, route) { _, _, bytes -> bytes.single().toInt() }
        assertEquals(77, (result as Access.Ready).value)
        Files.walk(roots.config).use { paths ->
            paths.filter { Files.isRegularFile(it) }.forEach {
                assertFalse(Files.readAllBytes(it).decodeToString().contains(token.decodeToString()))
            }
        }
    }

    @Test fun editDuringLookupDiscardsLateCredential() = runBlocking {
        val saved = createProfile()
        profiles.saveBridgeToken(owner, route, token)
        vault.onLookup = {
            runBlocking {
                val file = Preferences(roots).profile(owner.host.profile)
                assertTrue(file.save(saved.revision, saved.preferences.copy(endpoint = EndpointId.new())) is Access.Ready)
            }
        }
        assertEquals(Problem.STALE, profiles.withConnectionInputs(owner, route) { _, _, _ -> fail() })
        assertEquals(Problem.STALE, profiles.saveBridgeToken(owner, route, token))
    }

    @Test fun macFrameworkBindingsLoadWithoutReadingUserKeychain() {
        if (DesktopOS.current() != DesktopOS.MAC) return
        MacKeychain()
        val library = NativeLibrary.getInstance("Security")
        for (name in listOf("FindGenericPassword", "AddGenericPassword", "ItemModifyAttributesAndData",
            "ItemFreeContent", "ItemDelete")) {
            assertNotNull(library.getFunction("SecKeychain$name"))
        }
    }
}
