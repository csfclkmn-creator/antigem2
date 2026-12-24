package ai.antigem.data.files.storage

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.TermuxStorageSetupManager
import ai.antigem.i18n.L
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.system.Os
import android.system.OsConstants
import java.io.File

internal fun File.inside(root: File) = this == root || path.startsWith(root.path + "/")

internal data class StorageLocation(val root: File, val title: String, val termux: Boolean = false, val bridge: StorageBridge? = null) {
    val home = File(root, "home")
    val prefix = File(root, "usr")
    val bin = File(root, if (termux) ".antigem-recycle" else ".AntiGem-Recycle")
    fun accessible(ctx: Context) = bridge != null || termux || TermuxStorageSetupManager.hasStoragePermission(ctx)

    fun includes(file: File): Boolean {
        if (!file.inside(root) || file.inside(bin) || file.path.contains("/../") ||
            file.path.contains("/./") || file.name == ".." || file.name == ".") return false
        if (termux) return file == root || file.inside(home) || file.inside(prefix)
        val rel = file.path.removePrefix(root.path).trimStart('/')
        val first = rel.substringBefore('/')
        if (first.equals(bin.name, ignoreCase = true)) return false
        return !first.equals("Android", true) ||
            rel.substringAfter('/', "").substringBefore('/').lowercase() !in setOf("data", "obb")
    }

    fun removable(item: SpaceItem): Boolean = if (bridge != null) {
        item.bridge === bridge && item.writable && bridge.endpoint.current()
    } else item.bridge == null && removable(item.file)

    fun removable(file: File): Boolean {
        if (bridge != null) return false
        if (!includes(file) || file == root) return false
        if (!termux) return !file.path.equals(File(root, "Android").path, true)
        if (!file.inside(home) || file == home || file == File(home, "projects")) return false
        val top = file.path.substring(home.path.length + 1).substringBefore('/')
        return top !in protectedHome
    }

    /** Reject traversals and links in every parent. A leaf link can itself be moved, never followed. */
    fun checkPath(file: File, allowLeafLink: Boolean = false) {
        require(file.inside(root) && file.path.split('/').none { it == "." || it == ".." }) { L.storage.blocked }
        var cursor = if (allowLeafLink && file != root) file.parentFile!! else file
        while (true) {
            require(OsConstants.S_ISDIR(Os.lstat(cursor.path).st_mode)) { L.storage.blocked }
            if (cursor == root) break
            cursor = requireNotNull(cursor.parentFile)
        }
    }

    companion object {
        private val protectedHome = setOf(".ssh", ".gnupg", ".termux", ".config", ".antigem", ".antigem_bridge", ".aws", ".kube",
            ".netrc", ".git-credentials", ".bashrc", ".profile", ".zshrc", ".codex", ".claude", ".gemini")

        fun locations(ctx: Context): List<StorageLocation> = buildList {
            add(StorageLocation(LocalEnvironmentManager.termuxFilesDir(ctx), "AntiGem · Termux", true))
            val primary = Environment.getExternalStorageDirectory()
            add(StorageLocation(primary, L.files.explorerSource.internalStorage))
            val volumes = ctx.getSystemService(StorageManager::class.java)?.storageVolumes.orEmpty()
            for (v in volumes) {
                if (v.isPrimary || v.state !in listOf(Environment.MEDIA_MOUNTED, Environment.MEDIA_MOUNTED_READ_ONLY)) continue
                val path = if (Build.VERSION.SDK_INT >= 30) v.directory else v.uuid?.let { File("/storage", it) }
                if (path != null && path != primary) add(StorageLocation(path, v.getDescription(ctx)))
            }
        }.distinctBy { it.root }

        /** An explicit visit through a Termux storage shortcut selects that shared location.
         * Never resolve the entry being deleted or follow arbitrary links found during a scan. */
        fun fromExplorer(ctx: Context, path: String, folder: Boolean, locations: List<StorageLocation>): File {
            val original = resolve(ctx, path)
            val local = locations.first { it.termux }
            val storage = File(local.home, "storage")
            if (!original.inside(storage) || original == storage || !local.includes(original)) return original
            val relative = original.path.substring(storage.path.length + 1)
            if (!folder && '/' !in relative) return original
            val link = File(storage, relative.substringBefore('/'))
            val destination = runCatching {
                local.checkPath(storage)
                File(Os.readlink(link.path))
            }.getOrNull() ?: return original
            if (locations.none { !it.termux && it.includes(destination) }) return original
            return File(destination, relative.substringAfter('/', ""))
        }

        fun resolve(ctx: Context, path: String): File {
            val local = LocalEnvironmentManager.normalizeTermuxPath(ctx, path)
            return if (local == "/sdcard" || local.startsWith("/sdcard/"))
                File(Environment.getExternalStorageDirectory(), local.removePrefix("/sdcard").trimStart('/'))
            else File(local)
        }
    }
}
