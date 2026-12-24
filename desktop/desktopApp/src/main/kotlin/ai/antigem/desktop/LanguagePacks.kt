package ai.antigem.desktop

import ai.antigem.build.StrictJson
import ai.antigem.desktop.profile.DesktopRoots
import ai.antigem.i18n.I18n
import ai.antigem.i18n.L
import ai.antigem.i18n.ProtectedTexts
import com.ibm.icu.text.PluralRules
import com.ibm.icu.util.ULocale
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

internal class LanguageTable(
    val rtl: Boolean = false,
    val texts: Array<Any?>? = null,
    val pluralOf: (Int) -> Int = { if (it == 1) I18n.ONE else I18n.OTHER },
)

/** The classpath is read-only. Updates live under the current desktop user's data directory. */
internal class LanguagePacks(private val root: Path) {
    private val english by lazy {
        val source = requireNotNull(bundled("en"))["strings"] as Map<*, *>
        check(source.size == L.COUNT) { "The desktop language catalog does not match L" }
        // StrictJson preserves insertion order, exactly as in GenerateStringsTask.
        source.entries.withIndex().associate { (index, entry) -> entry.key as String to (index to entry.value) }
    }

    fun load(id: String): LanguageTable {
        if (id == "en") return LanguageTable()
        val repo = id.startsWith("repo.")
        val name = id.removePrefix("repo.")
        val path = packPath(name, repo)
        val pack = try {
            Files.newInputStream(path).use { parse(it) }
        } catch (missing: NoSuchFileException) {
            if (repo) throw missing
            bundled(name) ?: throw missing
        }
        return prepare(pack, name)
    }

    /** Save the original file, including authors, source hashes and keys for newer app versions. */
    fun saveUserPack(id: String, bytes: ByteArray): LanguageTable {
        require(id != "en")
        val path = packPath(id, repo = false)
        val prepared = prepare(parse(bytes.inputStream()), id)
        Files.createDirectories(path.parent)
        val temp = Files.createTempFile(path.parent, ".language-", ".tmp")
        try {
            Files.write(temp, bytes)
            Files.move(temp, path, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
        return prepared
    }

    private fun packPath(name: String, repo: Boolean): Path {
        require(name.length in 1..60 && packId.matches(name))
        return root.resolve(if (repo) "repo" else "languages").resolve("$name.json")
    }

    private fun bundled(name: String) =
        javaClass.getResourceAsStream("/i18n/$name.json")?.use { parse(it) }

    private fun parse(input: InputStream): Map<*, *> {
        val bytes = input.readNBytes(MAX_BYTES + 1)
        require(bytes.size <= MAX_BYTES)
        val json = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        val pack = StrictJson.parse(json, maxDepth = 32)
        require(pack is Map<*, *> && pack["format"] == "antigem-language")
        require(pack["format_version"] == 1L || pack["format_version"] == 2L)
        require(pack["strings"] is Map<*, *>)
        return pack
    }

    private fun prepare(pack: Map<*, *>, name: String): LanguageTable {
        val code = (pack["code"] as? String)?.takeIf { it.isNotBlank() } ?: name
        val rtl = pack["rtl"] ?: false
        require(rtl is Boolean)
        val rules = PluralRules.forLocale(ULocale.forLanguageTag(code))
        val table = arrayOfNulls<Any>(L.COUNT)
        for ((key, value) in pack["strings"] as Map<*, *>) {
            if (key !is String || key in ProtectedTexts.KEYS) continue
            val (index, source) = english[key] ?: continue
            table[index] = slot(source, value)
        }
        return LanguageTable(rtl, table) { count ->
            val form = rules.select(count.toDouble())
            I18n.PLURAL_FORMS.indexOf(form).takeIf { it >= 0 } ?: I18n.OTHER
        }
    }

    // Mirror LanguageManager.checkText. Only known placeholders and matching text kinds can be used.
    private fun slot(source: Any?, value: Any?): Any? {
        val originals = if (source is Map<*, *>) source.values else listOf(source)
        val allowed = originals.flatMap { placeholder.findAll(it.toString()).map { match -> match.value } }.toSet()
        fun valid(text: String) = placeholder.findAll(text).all { it.value in allowed }
        if (source is String) return (value as? String)?.takeIf { it.isNotEmpty() && valid(it) }
        if (value !is Map<*, *> || (value["other"] as? String).isNullOrEmpty()) return null
        val forms = Array(I18n.PLURAL_FORMS.size) { i ->
            (value[I18n.PLURAL_FORMS[i]] as? String)?.takeIf { it.isNotEmpty() }
        }
        return forms.takeIf { it.all { text -> text == null || valid(text) } }
    }

    companion object {
        private const val MAX_BYTES = 8 * 1024 * 1024
        private val packId = Regex("[a-z0-9]+(-[a-z0-9]+)*")
        private val placeholder = Regex("\\{[A-Za-z_][A-Za-z0-9_]*\\}")

        fun forCurrentUser() = LanguagePacks(DesktopRoots.current().data.resolve("i18n"))
    }
}
