package ai.antigem.build

// A strict JSON reader for version.json and language files: unlike a lenient parser it stops at what the phones' org.json or CI's Python
// would refuse or read differently (a key written twice, a comma before } or ], comments, single quotes), and says
// where. Objects are Map<String, Any?>, arrays List<Any?>, whole numbers Long, other numbers Double.
object StrictJson {
    fun parse(text: String): Any? = parse(text, Int.MAX_VALUE)

    // Desktop reads externally supplied packs. Bound their nesting without changing build inputs.
    fun parse(text: String, maxDepth: Int): Any? = Reader(text).run {
        space()
        val result = value(maxDepth)
        space()
        if (i < s.length) fail("unexpected text after the end")
        result
    }

    private class Reader(val s: String) {
        var i = 0

        fun fail(message: String): Nothing {
            val before = s.substring(0, minOf(i, s.length))
            val line = before.count { it == '\n' } + 1
            val column = before.length - before.lastIndexOf('\n')
            throw IllegalArgumentException("line $line, column $column: $message")
        }

        fun space() {
            while (i < s.length && s[i] in " \t\r\n") i++
        }

        fun value(depth: Int): Any? {
            if (i >= s.length) fail("unexpected end of the file")
            if (depth <= 0 && s[i] in "{[") fail("too many nested objects or arrays")
            return when (val c = s[i]) {
                '{' -> obj(depth - 1)
                '[' -> array(depth - 1)
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c.isDigit()) number() else fail("unexpected '$c'")
            }
        }

        fun word(word: String, value: Any?): Any? {
            if (!s.startsWith(word, i)) fail("unexpected '${s[i]}'")
            i += word.length
            return value
        }

        fun obj(depth: Int): Map<String, Any?> {
            i++ // {
            val map = LinkedHashMap<String, Any?>()
            space()
            if (i < s.length && s[i] == '}') { i++; return map }
            while (true) {
                space()
                if (i >= s.length) fail("missing '}'")
                if (s[i] == '}') fail("comma before '}'")
                if (s[i] != '"') fail("expected a key in double quotes")
                val at = i
                val key = string()
                if (key in map) { i = at; fail("\"$key\" is written twice") }
                space()
                if (i >= s.length || s[i] != ':') fail("expected ':' after \"$key\"")
                i++
                space()
                map[key] = value(depth)
                space()
                if (i >= s.length) fail("missing '}'")
                when (s[i]) {
                    ',' -> i++
                    '}' -> { i++; return map }
                    else -> fail("expected ',' or '}'")
                }
            }
        }

        fun array(depth: Int): List<Any?> {
            i++ // [
            val list = ArrayList<Any?>()
            space()
            if (i < s.length && s[i] == ']') { i++; return list }
            while (true) {
                space()
                if (i < s.length && s[i] == ']') fail("comma before ']'")
                list += value(depth)
                space()
                if (i >= s.length) fail("missing ']'")
                when (s[i]) {
                    ',' -> i++
                    ']' -> { i++; return list }
                    else -> fail("expected ',' or ']'")
                }
            }
        }

        fun string(): String {
            i++ // "
            val out = StringBuilder()
            while (true) {
                if (i >= s.length) fail("missing closing '\"'")
                val c = s[i]
                when {
                    c == '"' -> { i++; return out.toString() }
                    c == '\\' -> {
                        if (i + 1 >= s.length) fail("missing closing '\"'")
                        when (val e = s[i + 1]) {
                            '"', '\\', '/' -> out.append(e)
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                val hex = s.substring(i + 2, minOf(i + 6, s.length))
                                if (hex.length != 4 || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) fail("bad \\u escape")
                                out.append(hex.toInt(16).toChar())
                                i += 4
                            }
                            else -> fail("bad escape '\\$e'")
                        }
                        i += 2
                    }
                    c < ' ' -> fail("a line break or control character inside a string (write \\n)")
                    else -> { out.append(c); i++ }
                }
            }
        }

        fun number(): Any {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            val text = s.substring(start, i)
            if (!Regex("""-?(0|[1-9]\d*)(\.\d+)?([eE][+-]?\d+)?""").matches(text)) { i = start; fail("bad number '$text'") }
            return text.toLongOrNull() ?: text.toDouble()
        }
    }
}
