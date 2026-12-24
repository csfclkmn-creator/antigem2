package ai.antigem.desktop.profile

import ai.antigem.data.media.DesktopInlineMediaCache
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

internal enum class DesktopOS {
    MAC, WINDOWS, LINUX;

    companion object {
        fun current() = when {
            System.getProperty("os.name").startsWith("Mac") -> MAC
            System.getProperty("os.name").startsWith("Windows") -> WINDOWS
            else -> LINUX
        }
    }
}

internal class DesktopRoots(
    val config: Path,
    val data: Path,
    val cache: Path,
    val temporary: Path,
) {
    fun session(owner: SessionOwner) = SessionPaths(
        config.resolve("sessions").resolve(owner.key),
        data.resolve("sessions").resolve(owner.key),
        cache.resolve("sessions").resolve(owner.key),
        temporary.resolve("sessions").resolve(owner.key),
    )

    companion object {
        fun current(
            os: DesktopOS = DesktopOS.current(),
            home: Path = Path.of(System.getProperty("user.home")),
            env: Map<String, String> = System.getenv(),
        ): DesktopRoots {
            require(home.isAbsolute)
            fun root(name: String, fallback: String) =
                env[name]?.let { home.fileSystem.getPath(it) }?.takeIf { it.isAbsolute } ?: home.resolve(fallback)
            val data = when (os) {
                DesktopOS.MAC -> home.resolve("Library/Application Support/AntiGem")
                DesktopOS.WINDOWS -> root("LOCALAPPDATA", "AppData/Local").resolve("AntiGem")
                DesktopOS.LINUX -> root("XDG_DATA_HOME", ".local/share").resolve("antigem")
            }
            val cache = when (os) {
                DesktopOS.MAC -> home.resolve("Library/Caches/AntiGem")
                DesktopOS.WINDOWS -> data.resolve("Cache")
                DesktopOS.LINUX -> root("XDG_CACHE_HOME", ".cache").resolve("antigem")
            }
            val config = if (os == DesktopOS.LINUX) root("XDG_CONFIG_HOME", ".config").resolve("antigem")
                else data.resolve("config")
            return DesktopRoots(config, data, cache, cache.resolve("tmp"))
        }
    }
}

internal class SessionPaths(val config: Path, val data: Path, val cache: Path, val temporary: Path) {
    fun media(ensureActive: () -> Unit) = DesktopInlineMediaCache(cache, ensureActive = ensureActive)
    val drafts = data.resolve("drafts")
    val queues = data.resolve("queues")

    // Call on the owning worker, only when a durable or temporary store is needed.
    fun prepareDrafts() = drafts.also(::privateDirectory)
    fun prepareQueues() = queues.also(::privateDirectory)
    fun prepareTemporary() = temporary.also(::privateDirectory)
}

// Native picker result only. Use the filesystem provider for drive roots, UNC shares and case.
internal class ExternalProject(val owner: SessionOwner, val selectedRoot: Path) {
    init {
        require(owner.workspace is Workspace.Project && selectedRoot.isAbsolute)
    }
}

internal fun privateDirectory(path: Path) {
    if ("posix" in path.fileSystem.supportedFileAttributeViews()) {
        val mode = PosixFilePermissions.fromString("rwx------")
        Files.createDirectories(path, PosixFilePermissions.asFileAttribute(mode))
        if (!Files.isDirectory(path, NOFOLLOW_LINKS) || Files.getPosixFilePermissions(path, NOFOLLOW_LINKS) != mode) {
            throw IOException()
        }
    } else {
        Files.createDirectories(path)
        if (!Files.isDirectory(path, NOFOLLOW_LINKS)) throw IOException()
    }
}
