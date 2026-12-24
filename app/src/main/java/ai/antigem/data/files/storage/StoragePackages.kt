package ai.antigem.data.files.storage

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.TermuxSystemUpdate
import ai.antigem.data.local.TermuxTool
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.i18n.L
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

internal data class SpacePackage(
    val name: String, val version: String, val size: Long, val depends: String, val protected: Boolean
)

internal object StoragePackages {
    private val lock = Mutex()
    private val valid = Regex("[a-z0-9][a-z0-9+.-]+")
    private val core = TermuxTool.required.flatMap { it.packages.split(' ') }.toSet() + setOf(
        "bash", "dash", "apt", "dpkg", "coreutils", "busybox", "termux-tools", "termux-exec", "termux-api",
        "termux-keyring", "ca-certificates", "curl", "openssl", "nodejs", "nodejs-lts", "npm", "python", "tmux"
    )

    suspend fun installed(ctx: Context): List<SpacePackage> = withContext(Dispatchers.IO) {
        val result = mutableListOf<SpacePackage>()
        val fields = mutableMapOf<String, String>()
        fun add() {
            val name = fields["Package"].orEmpty()
            if (valid.matches(name) && fields["Status"]?.endsWith(" ok installed") == true) {
                result += SpacePackage(name, fields["Version"].orEmpty(),
                    (fields["Installed-Size"]?.toLongOrNull() ?: 0L) * 1024, fields["Depends"].orEmpty(),
                    name in core || fields["Essential"] == "yes" || fields["Protected"] == "yes" ||
                        fields["Priority"] in setOf("required", "important") || fields["Status"]?.startsWith("hold ") == true)
            }
            fields.clear()
        }
        File(LocalEnvironmentManager.getPrefixDir(ctx), "var/lib/dpkg/status").forEachLine { line ->
            ensureActive()
            if (line.isEmpty()) add()
            else if (!line.startsWith(' ')) fields[line.substringBefore(':')] = line.substringAfter(": ", "")
        }
        add()
        result.sortedByDescending { it.size }
    }

    private suspend fun command(ctx: Context, tool: String, arguments: String): String {
        require(TermuxSystemUpdate.available(ctx, AuthPreferences(ctx)) && !TermuxSystemUpdate.state.value.running) {
            L.settings.terminal.updateUnavailable
        }
        val result = LocalEnvironmentManager.executeCommand("exec \"\$PREFIX/bin/$tool\" $arguments", ctx,
            customEnv = mapOf("LC_ALL" to "C"))
        check(result.exitCode == 0) { result.output.takeLast(1600) }
        return result.output
    }

    suspend fun clearDownloads(ctx: Context) = lock.withLock { command(ctx, "apt-get", "clean") }

    // Only permit a single isolated removal. dpkg still checks reverse dependencies under its own lock.
    suspend fun review(ctx: Context, pkg: SpacePackage, confirm: Boolean): String = lock.withLock {
        require(!pkg.protected && valid.matches(pkg.name) && installed(ctx).contains(pkg)) { L.storage.changed }
        val plan = command(ctx, "apt-get", "-s remove -- ${pkg.name}")
        val actions = plan.lineSequence().filter { it.startsWith("Remv ") || it.startsWith("Inst ") || it.startsWith("Conf ") }.toList()
        require(actions.size == 1 && actions.single().substringBefore(" [") == "Remv ${pkg.name}") {
            L.storage.dependencies + "\n" + actions.joinToString("\n").take(1200)
        }
        if (confirm) command(ctx, "dpkg", "--remove ${pkg.name}") else actions.single()
    }
}
