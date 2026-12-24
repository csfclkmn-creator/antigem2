package ai.antigem.build

import org.gradle.api.GradleException
import org.gradle.api.Project
import java.io.File

/** The app and its bundled am.apk must agree on the package that owns the Android UID. */
class ReleaseConfig(project: Project) {
    companion object {
        const val STABLE_APP_ID = "ai.antigem"
    }

    val versionFile = project.rootProject.file("version.json")
    private val active = activeRelease(versionFile)
    val channel = active.channel
    val versionCode = active.code
    val versionName = active.name
    val isBeta = channel == "beta"
    val isAlpha = channel == "alpha"

    val targetAbi = project.providers.gradleProperty("abi").orNull?.trim()?.ifEmpty { null } ?: "arm64"
    val isX86 = targetAbi == "x86_64"
    private val idOverride = project.providers.gradleProperty("appId").orNull
    private val nameOverride = project.providers.gradleProperty("appName").orNull

    init {
        require(targetAbi == "arm64" || isX86) { "-Pabi must be arm64 or x86_64, not $targetAbi" }
        require(nameOverride == null || nameOverride.isNotBlank()) { "-PappName cannot be blank" }
    }

    fun appId(buildType: String): String {
        val id = idOverride ?: when {
            // The x86_64 debug rootfs is still prepared with stable package paths.
            buildType == "debug" -> if (isX86) STABLE_APP_ID else "ai.antidev"
            isAlpha -> "ai.antialp"
            else -> STABLE_APP_ID
        }
        require(id.length == "com.termux".length && id.matches(Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+"""))) {
            "-PappId must be a 10-byte ASCII Android package ID for Termux relocation, got '$id'"
        }
        return id
    }

    fun appName(buildType: String): String = nameOverride ?: when {
        buildType == "debug" -> "AntiGem Dev"
        isAlpha -> "Alpha"
        isBeta -> "AntiGem Beta"
        else -> "AntiGem"
    }
}

/** Desktop checks the compatible bridge without applying Android packaging policy. */
fun bridgeVersion(file: File): String = activeRelease(file).name

private data class Release(val code: Int, val name: String, val channel: String)

/** All builds use the highest code. Installed apps independently restrict which channels they follow. */
private fun activeRelease(file: File): Release {
    if (!file.exists()) versionJsonError("not found at ${file.path}")
    val json = try {
        StrictJson.parse(file.readText()) as? Map<*, *> ?: versionJsonError("must be one JSON object, { … }")
    } catch (e: IllegalArgumentException) {
        versionJsonError(e.message ?: "not valid JSON")
    }
    val stable = readRelease(json, "stable")
    val releases = mutableListOf(stable)
    for (channel in listOf("beta", "alpha")) {
        if (channel !in json) continue
        val block = json[channel] as? Map<*, *> ?: versionJsonError("\"$channel\" must be a JSON object")
        val release = readRelease(block, channel)
        releases.firstOrNull { it.code == release.code }?.let {
            versionJsonError("${it.channel} and $channel both use version_code ${release.code}. Each release needs its own code.")
        }
        releases += release
    }
    val active = releases.maxBy { it.code }
    if (active != stable) {
        fun base(r: Release) = r.name.substringBefore('-').split('.').map { it.toBigInteger() }
        val comparison = base(active).zip(base(stable)).firstOrNull { (a, b) -> a != b }
        if (comparison == null || comparison.first < comparison.second) {
            versionJsonError("${active.name} has the highest version_code, so its base version must be later than ${stable.name}")
        }
    }
    return active
}

private fun versionJsonError(message: String): Nothing = throw GradleException("version.json: $message")

private fun shown(value: Any?): String = if (value is String) "\"$value\"" else value.toString()

private fun readRelease(json: Map<*, *>, channel: String): Release {
    val stable = channel == "stable"
    val where = if (stable) "" else " in \"$channel\""
    val common = listOf("version_code", "version_name", "changelog")
    val allowed = if (stable) common + listOf("min_supported_version_code", "is_critical", "beta", "alpha") else common
    val unknown = json.keys.map { it.toString() }.filter { it !in allowed }
    if (unknown.isNotEmpty()) versionJsonError(
        "unknown ${unknown.joinToString { "\"$it\"" }}$where (a typo? the keys are ${allowed.joinToString()})")

    val code = json["version_code"]
    if (code !is Long || code !in 1L..2_100_000_000L) versionJsonError(
        if (code == null) "\"version_code\" is missing$where"
        else "\"version_code\"$where must be an integer from 1 to 2100000000 without quotes, not ${shown(code)}")

    val name = json["version_name"]
    val suffix = if (stable) "" else """-$channel\.[1-9]\d*"""
    val pattern = Regex("""\d+\.\d+\.\d+$suffix""")
    if (name !is String || !pattern.matches(name)) versionJsonError(
        if (name == null) "\"version_name\" is missing$where"
        else "\"version_name\"$where must look like ${if (stable) "3.0.0" else "3.0.0-$channel.1"}, not ${shown(name)}")

    val changelog = json["changelog"]
    if (changelog !is List<*> || changelog.isEmpty()) versionJsonError(
        if (changelog == null) "\"changelog\" is missing$where"
        else "\"changelog\"$where must be a list of lines, like [\"Fixed X\", \"Added Y\"]")
    changelog.forEachIndexed { i, line ->
        if (line !is String || line.isBlank()) versionJsonError("line ${i + 1} of \"changelog\"$where must be text, not ${shown(line)}")
    }

    if (stable) {
        val min = json["min_supported_version_code"]
        if (min != null && (min !is Long || min < 0 || min > code)) versionJsonError(
            "\"min_supported_version_code\" must be a whole number from 0 to version_code ($code), not ${shown(min)}")
        val critical = json["is_critical"]
        if (critical != null && critical !is Boolean) versionJsonError("\"is_critical\" must be true or false, not ${shown(critical)}")
    }
    return Release(code.toInt(), name, channel)
}
