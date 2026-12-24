package ai.antigem.desktop.profile

import ai.antigem.desktop.profile.Access.Problem
import ai.antigem.domain.model.AgentKind
import com.google.common.jimfs.Configuration
import com.google.common.jimfs.Jimfs
import java.nio.channels.FileChannel
import java.nio.file.AccessDeniedException
import java.nio.file.Files
import java.nio.file.StandardOpenOption.WRITE
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

internal fun fixture() = SessionOwner(
    ProfileOwner(ProfileId.new(), InstallationId("machine-a"), EnvironmentId("native")),
    Workspace.Project(WorkspaceId("demo")), Account.Provider("provider", AccountId("one")),
    AgentKind.CODEX, AgentId("default"),
)

internal class ProfileStorageTest {
    @get:Rule val temp = TemporaryFolder()
    private val home get() = temp.root.toPath()
    private val roots get() = DesktopRoots.current(DesktopOS.LINUX, home, emptyMap())
    private val owner = fixture()
    private val profile = ProfilePreferences(owner.host, EndpointId.new())
    private val path get() = roots.config.resolve("profiles/${owner.host.profile.value}/profile.prefs")

    @Test fun rootsKeepLanguageDataAndSeparateCacheAndConfig() {
        val mac = DesktopRoots.current(DesktopOS.MAC, home, emptyMap())
        assertEquals(home.resolve("Library/Application Support/AntiGem"), mac.data)
        assertEquals(home.resolve("Library/Caches/AntiGem"), mac.cache)
        val linux = DesktopRoots.current(DesktopOS.LINUX, home, mapOf(
            "XDG_CONFIG_HOME" to "relative", "XDG_DATA_HOME" to home.resolve("Data").toString(),
            "XDG_CACHE_HOME" to home.resolve("Cache").toString()
        ))
        assertEquals(home.resolve(".config/antigem"), linux.config)
        assertEquals(home.resolve("Data/antigem"), linux.data)
        assertEquals(home.resolve("Cache/antigem/tmp"), linux.temporary)
        assertThrows(IllegalArgumentException::class.java) { ExternalProject(owner, home.fileSystem.getPath("relative")) }
    }

    @Test fun windowsDriveAndUncUseNativeProvider() {
        Jimfs.newFileSystem(Configuration.windows()).use { fs ->
            val home = fs.getPath("C:/Users/user")
            val roots = DesktopRoots.current(DesktopOS.WINDOWS, home, emptyMap())
            assertEquals(fs.getPath("C:/Users/user/AppData/Local/AntiGem"), roots.data)
            val redirected = DesktopRoots.current(DesktopOS.WINDOWS, home, mapOf("LOCALAPPDATA" to "D:/UserData"))
            assertEquals(fs.getPath("D:/UserData/AntiGem"), redirected.data)
            for (root in listOf("D:/Projects/Case", "//server/share/Case")) {
                val selected = fs.getPath(root)
                assertEquals(selected, ExternalProject(owner, selected).selectedRoot)
                assertNotEquals(selected, roots.session(owner).data)
            }
            assertThrows(IllegalArgumentException::class.java) { ExternalProject(owner, fs.getPath("Case")) }
        }
    }

    @Test fun everyOwnerDimensionPartitionsStorageAndSecrets() {
        val variants = listOf(
            owner, owner.copy(host = owner.host.copy(profile = ProfileId.new())),
            owner.copy(host = owner.host.copy(installation = InstallationId("machine-b"))),
            owner.copy(host = owner.host.copy(environment = EnvironmentId("other"))),
            owner.copy(workspace = Workspace.Project(WorkspaceId("../demo"))),
            owner.copy(workspace = Workspace.Projectless),
            owner.copy(account = Account.Provider("provider", AccountId("two"))),
            owner.copy(account = Account.Provider("other", AccountId("one"))),
            owner.copy(account = Account.SignedOut),
            owner.copy(kind = AgentKind.LOCAL, account = Account.AccountlessLocal),
            owner.copy(kind = AgentKind.AGY), owner.copy(agent = AgentId("second")),
        )
        val paths = variants.map(roots::session)
        assertEquals(variants.size, paths.map { it.drafts }.distinct().size)
        assertEquals(variants.size, paths.map { it.queues }.distinct().size)
        assertEquals(variants.size, paths.map { it.config }.distinct().size)
        assertEquals(variants.size, paths.map { it.cache }.distinct().size)
        assertEquals(variants.size, variants.map { it.credentialKey(profile.endpoint) }.distinct().size)
        assertNotEquals(owner.credentialKey(profile.endpoint), owner.credentialKey(EndpointId.new()))
        assertNotEquals(owner.threadKey("7", false), owner.threadKey("7", true))
        assertTrue(paths.all { it.drafts.normalize().startsWith(roots.data) })
        assertThrows(IllegalArgumentException::class.java) { InstallationId("self") }
        assertThrows(IllegalArgumentException::class.java) { ProfileId("8022") }
        assertThrows(IllegalArgumentException::class.java) { AccountId("x\u0000y") }
    }

    @Test fun restartAndScopeMismatch() = runBlocking {
        val file = Preferences(roots).profile(owner.host.profile)
        assertEquals(Problem.MISSING, file.read())
        val saved = (file.save(null, profile) as Access.Ready).value
        assertEquals(saved, (Preferences(roots).profile(owner.host.profile).read() as Access.Ready).value)
        assertEquals(Problem.STALE, file.save(saved.revision,
            profile.copy(owner = owner.host.copy(installation = InstallationId("other")))))
        assertTrue(Preferences(roots).session(owner).save(null, SessionPreferences(false)) is Access.Ready)
        assertEquals(Problem.MISSING, Preferences(roots).session(owner.copy(account = Account.SignedOut)).read())
        val other = owner.copy(agent = AgentId("other"))
        Files.createDirectories(roots.session(other).config)
        Files.copy(roots.session(owner).config.resolve("session.prefs"), roots.session(other).config.resolve("session.prefs"))
        assertEquals(Problem.CORRUPT, Preferences(roots).session(other).read())
    }

    @Test fun savedAndInactiveProfilesRemainDiscoverableWithoutOpeningTheirContents() = runBlocking {
        val prefs = Preferences(roots)
        assertTrue((prefs.savedProfiles() as Access.Ready).value.isEmpty())
        assertEquals(Problem.MISSING, prefs.session(owner).save(null, SessionPreferences()))
        val inactive = owner.host.copy(profile = ProfileId.new())
        prefs.profile(owner.host.profile).save(null, profile)
        prefs.profile(inactive.profile).save(null, profile.copy(owner = inactive))
        val wrongHost = owner.copy(host = owner.host.copy(environment = EnvironmentId("other")))
        assertEquals(Problem.STALE, prefs.session(wrongHost).save(null, SessionPreferences()))
        Files.write(path, byteArrayOf(1))
        val found = (Preferences(roots).savedProfiles() as Access.Ready).value
        assertEquals(setOf(owner.host.profile, inactive.profile), found.toSet())
        assertEquals(Problem.CORRUPT, prefs.session(owner).save(null, SessionPreferences()))
        assertTrue(prefs.profile(inactive.profile).read() is Access.Ready)
    }

    @Test fun competingWritersAndBusySidecar() = runBlocking {
        val first = Preferences(roots).profile(owner.host.profile)
        val saved = (first.save(null, profile) as Access.Ready).value
        FileChannel.open(path.resolveSibling("preferences.lock"), WRITE).use { channel ->
            channel.lock().use { assertEquals(Problem.BUSY, first.save(saved.revision, profile)) }
        }
        val edits = List(8) {
            async { Preferences(roots).profile(owner.host.profile).save(saved.revision, profile.copy(endpoint = EndpointId.new())) }
        }.awaitAll()
        assertEquals(7, edits.count { it == Problem.STALE })
        assertEquals((edits.single { it is Access.Ready } as Access.Ready).value,
            (first.read() as Access.Ready).value)
    }

    @Test fun damageAndFutureSchemasAreNeverReplaced() = runBlocking {
        val file = Preferences(roots).profile(owner.host.profile)
        val revision = (file.save(null, profile) as Access.Ready).value.revision
        val bytes = Files.readAllBytes(path)
        for ((bad, expected) in listOf(
            bytes.copyOf(8) to Problem.CORRUPT,
            bytes.clone().apply { this[lastIndex] = 0 } to Problem.CORRUPT,
            bytes.clone().apply { this[3] = 2 } to Problem.INCOMPATIBLE,
        )) {
            Files.write(path, bad)
            assertEquals(expected, file.read())
            assertEquals(expected, file.save(revision, profile))
            assertArrayEquals(bad, Files.readAllBytes(path))
        }
    }

    @Test fun privateStoresAreLazyAndRespectReadOnlyPermissions() = runBlocking {
        val session = roots.session(owner)
        assertFalse(Files.exists(session.data))
        val stores = listOf(session.prepareDrafts(), session.prepareQueues(), session.prepareTemporary())
        assertTrue(stores.all { Files.isDirectory(it) })
        if ("posix" in home.fileSystem.supportedFileAttributeViews()) {
            assertTrue(stores.all { Files.getPosixFilePermissions(it) == PosixFilePermissions.fromString("rwx------") })
            val file = Preferences(roots).profile(owner.host.profile)
            val saved = (file.save(null, profile) as Access.Ready).value
            val mode = Files.getPosixFilePermissions(path.parent)
            val readOnly = PosixFilePermissions.fromString("r-x------")
            Files.setPosixFilePermissions(path.parent, readOnly)
            try {
                assertEquals(Problem.STORAGE_ERROR, file.save(saved.revision, profile))
                assertEquals(readOnly, Files.getPosixFilePermissions(path.parent))
                assertEquals(saved, (file.read() as Access.Ready).value)
            } finally {
                Files.setPosixFilePermissions(path.parent, mode)
            }
        }
    }

    @Test fun interruptedReplacementAndReadOnlyStorageKeepLastCommit() = runBlocking {
        val file = Preferences(roots).profile(owner.host.profile)
        val saved = (file.save(null, profile) as Access.Ready).value
        val interrupted = Preferences(roots) { staged, _ ->
            assertTrue(Files.size(staged) > 0)
            throw AccessDeniedException("private detail")
        }
        assertEquals(Problem.STORAGE_ERROR, interrupted.profile(owner.host.profile)
            .save(saved.revision, profile.copy(endpoint = EndpointId.new())))
        assertEquals(saved, (file.read() as Access.Ready).value)
        assertFalse(Files.list(path.parent).use { files -> files.anyMatch { it.toString().endsWith(".tmp") } })
    }
}
