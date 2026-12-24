package ai.antigem.desktop.render

import ai.antigem.data.render.ChemNotation
import ai.antigem.i18n.L
import ai.antigem.theme.ChatMono
import ai.antigem.theme.LocalChatType
import ai.antigem.ui.components.ChatActionIcons
import ai.antigem.ui.components.blockMargin
import ai.antigem.ui.components.formatLatexToNativeMath
import ai.antigem.ui.components.latexTooHeavy
import ai.antigem.ui.components.messageInk
import ai.antigem.ui.components.messagePanel
import ai.antigem.ui.foundation.LocalUiSelectionHost
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object DesktopMathLimits {
    const val MAX_DEPTH = 24
    const val MAX_TOKENS = 2_000
    const val MAX_SOURCE_CHARS = 8_000
}

internal enum class MathRole { NORMAL, NUMBER, GREEK, FUNCTION, OPERATOR, RELATION, TEXT, PUNCT }

internal enum class MathFontStyle { NORMAL, BOLD, ROMAN, ITALIC, MONOSPACE, BLACKBOARD, CALLIGRAPHIC, TEXT }

internal enum class MathAccentKind { HAT, BAR, VEC, TILDE, DOT, DDOT, OVERLINE, UNDERLINE, OVERBRACE, UNDERBRACE }

internal sealed interface MathNode {
    data class Row(val items: List<MathNode>) : MathNode
    data class Symbol(val text: String, val role: MathRole = MathRole.NORMAL) : MathNode
    data class Fraction(val numerator: MathNode, val denominator: MathNode, val barless: Boolean = false) : MathNode
    data class Root(val radicand: MathNode, val index: MathNode? = null) : MathNode
    data class Script(val base: MathNode, val sup: MathNode? = null, val sub: MathNode? = null) : MathNode
    data class BigOp(val symbol: String, val lower: MathNode? = null, val upper: MathNode? = null) : MathNode
    data class Delimited(val left: String, val right: String, val body: MathNode) : MathNode
    data class Matrix(val rows: List<List<MathNode>>, val leftDelim: String, val rightDelim: String) : MathNode
    data class Accent(val kind: MathAccentKind, val body: MathNode) : MathNode
    data class Boxed(val body: MathNode) : MathNode
    data class Styled(val style: MathFontStyle, val body: MathNode, val colorOverride: Color? = null) : MathNode
    data class Space(val widthEm: Float) : MathNode
}

/**
 * Pure-Kotlin bounded LaTeX math parser producing a 2D [MathNode] tree.
 * Supports fractions, radicals, superscripts/subscripts, big operators with stacked limits,
 * matrices/cases/aligned environments, Greek/math symbols, accents, colors, and mhchem via [ChemNotation.expand].
 */
internal object DesktopMathParser {
    private val GREEK_MAP = mapOf(
        "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ",
        "epsilon" to "ϵ", "varepsilon" to "ε", "zeta" to "ζ", "eta" to "η",
        "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
        "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ",
        "pi" to "π", "varpi" to "ϖ", "rho" to "ρ", "varrho" to "ϱ",
        "sigma" to "σ", "varsigma" to "ς", "tau" to "τ", "upsilon" to "υ",
        "phi" to "ϕ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
        "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ",
        "Xi" to "Ξ", "Pi" to "Π", "Sigma" to "Σ", "Upsilon" to "Υ",
        "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
    )

    private val BIG_OPS = mapOf(
        "sum" to "∑", "prod" to "∏", "coprod" to "∐",
        "int" to "∫", "iint" to "∬", "iiint" to "∭", "oint" to "∮",
        "lim" to "lim", "limsup" to "lim sup", "liminf" to "lim inf",
        "bigcup" to "⋃", "bigcap" to "⋂", "bigoplus" to "⨁", "bigotimes" to "⨂",
        "bigvee" to "⋁", "bigwedge" to "⋀", "bigsqcup" to "⨆",
        "sup" to "sup", "inf" to "inf", "argmax" to "arg max", "argmin" to "arg min",
    )

    private val FUNCTIONS = setOf(
        "sin", "cos", "tan", "cot", "sec", "csc",
        "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "coth",
        "log", "ln", "exp", "det", "dim", "ker", "hom", "deg", "gcd", "lcm",
        "max", "min", "Pr", "mod", "bmod", "pmod", "sgn", "tr", "rank",
    )

    private val SYMBOLS = mapOf(
        "infty" to "∞", "partial" to "∂", "nabla" to "∇", "hbar" to "ℏ", "ell" to "ℓ",
        "aleph" to "ℵ", "wp" to "℘", "Re" to "ℜ", "Im" to "ℑ", "emptyset" to "∅", "varnothing" to "∅",
        "times" to "×", "div" to "÷", "pm" to "±", "mp" to "∓", "cdot" to "·", "cdots" to "⋯",
        "ldots" to "…", "dots" to "…", "vdots" to "⋮", "ddots" to "⋱", "ast" to "∗", "star" to "⋆",
        "circ" to "∘", "bullet" to "•", "oplus" to "⊕", "otimes" to "⊗", "odot" to "⊙",
        "setminus" to "∖", "wedge" to "∧", "vee" to "∨", "cap" to "∩", "cup" to "∪",
        "neq" to "≠", "ne" to "≠", "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥",
        "approx" to "≈", "equiv" to "≡", "sim" to "∼", "simeq" to "≃", "cong" to "≅",
        "propto" to "∝", "ll" to "≪", "gg" to "≫", "prec" to "≺", "succ" to "≻",
        "in" to "∈", "notin" to "∉", "ni" to "∋", "subset" to "⊂", "supset" to "⊃",
        "subseteq" to "⊆", "supseteq" to "⊇", "forall" to "∀", "exists" to "∃", "nexists" to "∄",
        "neg" to "¬", "lnot" to "¬", "land" to "∧", "lor" to "∨", "top" to "⊤", "bot" to "⊥",
        "vdash" to "⊢", "models" to "⊨", "perp" to "⊥", "parallel" to "∥", "angle" to "∠",
        "degree" to "°", "prime" to "′", "therefore" to "∴", "because" to "∵", "mid" to "∣",
        "rightarrow" to "→", "to" to "→", "leftarrow" to "←", "gets" to "←",
        "leftrightarrow" to "↔", "Rightarrow" to "⇒", "implies" to "⟹", "Leftarrow" to "⇐",
        "Leftrightarrow" to "⇔", "iff" to "⟺", "mapsto" to "↦", "longmapsto" to "⟼",
        "longrightarrow" to "⟶", "longleftarrow" to "⟵", "longleftrightarrow" to "⟷",
        "uparrow" to "↑", "downarrow" to "↓", "updownarrow" to "↕", "rightleftharpoons" to "⇌",
        "langle" to "⟨", "rangle" to "⟩", "lfloor" to "⌊", "rfloor" to "⌋",
        "lceil" to "⌈", "rceil" to "⌉", "lvert" to "|", "rvert" to "|", "lVert" to "‖", "rVert" to "‖",
        "|" to "‖", "{" to "{", "}" to "}", "%" to "%", "$" to "$", "#" to "#", "_" to "_", "&" to "&",
        "triangle" to "△", "square" to "□", "diamond" to "◇", "dagger" to "†", "ddagger" to "‡",
    )

    private val NAMED_COLORS = mapOf(
        "red" to Color(0xFFEF5350),
        "blue" to Color(0xFF42A5F5),
        "green" to Color(0xFF66BB6A),
        "orange" to Color(0xFFFFA726),
        "yellow" to Color(0xFFFFCA28),
        "purple" to Color(0xFFAB47BC),
        "violet" to Color(0xFF7E57C2),
        "cyan" to Color(0xFF26C6DA),
        "teal" to Color(0xFF26A69A),
        "pink" to Color(0xFFEC407A),
        "magenta" to Color(0xFFD81B60),
        "gray" to Color(0xFF9E9E9E),
        "grey" to Color(0xFF9E9E9E),
    )

    fun preprocess(rawLatex: String): String {
        val stripped = rawLatex.trim()
            .removePrefix("$$").removeSuffix("$$")
            .removePrefix("\\[").removeSuffix("\\]")
            .removePrefix("\\(").removeSuffix("\\)")
            .removePrefix("$").removeSuffix("$")
            .trim()
        return ChemNotation.expand(stripped)
    }

    fun isChemistry(rawLatex: String): Boolean =
        rawLatex.contains("\\ce{") || rawLatex.contains("\\pu{")

    fun parse(rawLatex: String): MathNode {
        val expanded = preprocess(rawLatex)
        if (expanded.length > DesktopMathLimits.MAX_SOURCE_CHARS || latexTooHeavy(expanded)) {
            throw IllegalArgumentException("LaTeX expression exceeds desktop math complexity bounds")
        }
        val state = ParserState(expanded)
        val nodes = state.parseSequence(depth = 0, stopTokens = emptySet())
        return wrapRow(nodes)
    }

    private fun wrapRow(items: List<MathNode>): MathNode = when (items.size) {
        0 -> MathNode.Symbol("")
        1 -> items[0]
        else -> MathNode.Row(items)
    }

    private class ParserState(private val src: String) {
        var pos: Int = 0
        var tokenCount: Int = 0

        private fun bumpToken() {
            tokenCount++
            if (tokenCount > DesktopMathLimits.MAX_TOKENS) {
                throw IllegalStateException("LaTeX token budget exceeded")
            }
        }

        private fun checkDepth(depth: Int) {
            if (depth > DesktopMathLimits.MAX_DEPTH) {
                throw IllegalStateException("LaTeX nesting depth exceeded")
            }
        }

        private fun skipSpaces() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun peekCommand(): String? {
            if (pos >= src.length || src[pos] != '\\') return null
            if (pos + 1 >= src.length) return null
            val next = src[pos + 1]
            if (!next.isLetter()) return next.toString()
            var i = pos + 1
            while (i < src.length && src[i].isLetter()) i++
            return src.substring(pos + 1, i)
        }

        private fun readCommand(): String {
            pos++ // skip '\'
            if (pos >= src.length) return ""
            val first = src[pos]
            if (!first.isLetter()) {
                pos++
                return first.toString()
            }
            val start = pos
            while (pos < src.length && src[pos].isLetter()) pos++
            return src.substring(start, pos)
        }

        fun parseSequence(depth: Int, stopTokens: Set<String>): List<MathNode> {
            checkDepth(depth)
            val result = ArrayList<MathNode>()
            while (pos < src.length) {
                skipSpaces()
                if (pos >= src.length) break
                val ch = src[pos]
                if (ch == '}' && "}" in stopTokens) break
                if (ch == '&' && "&" in stopTokens) break
                if (ch == '\\') {
                    val peek = peekCommand()
                    if (peek != null) {
                        if (peek == "\\" && "\\\\" in stopTokens) break
                        if (peek == "cr" && "\\\\" in stopTokens) break
                        if (peek == "right" && "\\right" in stopTokens) break
                        if (peek == "end" && "\\end" in stopTokens) break
                    }
                }
                bumpToken()
                val atom = parseAtomWithScripts(depth)
                if (atom != null) result.add(atom)
            }
            return result
        }

        private fun parseAtomWithScripts(depth: Int): MathNode? {
            val base = parseAtom(depth) ?: return null
            var sup: MathNode? = null
            var sub: MathNode? = null
            while (true) {
                skipSpaces()
                if (pos >= src.length) break
                when {
                    src[pos] == '^' -> {
                        pos++
                        sup = parseGroupOrAtom(depth + 1)
                    }
                    src[pos] == '_' -> {
                        pos++
                        sub = parseGroupOrAtom(depth + 1)
                    }
                    src[pos] == '\'' -> {
                        var primes = 0
                        while (pos < src.length && src[pos] == '\'') {
                            primes++
                            pos++
                        }
                        val primeNode = MathNode.Symbol("′".repeat(primes), MathRole.OPERATOR)
                        sup = if (sup == null) primeNode else MathNode.Row(listOf(sup, primeNode))
                    }
                    else -> break
                }
            }
            if (sup == null && sub == null) return base
            return if (base is MathNode.BigOp && base.lower == null && base.upper == null) {
                MathNode.BigOp(base.symbol, lower = sub, upper = sup)
            } else {
                MathNode.Script(base, sup = sup, sub = sub)
            }
        }

        private fun parseGroupOrAtom(depth: Int): MathNode {
            checkDepth(depth)
            skipSpaces()
            if (pos >= src.length) return MathNode.Symbol("")
            if (src[pos] == '{') {
                pos++ // '{'
                val items = parseSequence(depth + 1, setOf("}"))
                if (pos < src.length && src[pos] == '}') pos++
                return wrapRow(items)
            }
            return parseAtom(depth + 1) ?: MathNode.Symbol("")
        }

        private fun parseOptionalBracket(depth: Int): MathNode? {
            skipSpaces()
            if (pos >= src.length || src[pos] != '[') return null
            pos++ // '['
            val start = pos
            var nest = 1
            while (pos < src.length && nest > 0) {
                when (src[pos]) {
                    '[' -> nest++
                    ']' -> nest--
                }
                pos++
            }
            val inner = src.substring(start, (pos - 1).coerceAtLeast(start))
            return ParserState(inner).let { wrapRow(it.parseSequence(depth + 1, emptySet())) }
        }

        private fun parseRawBraceArg(): String {
            skipSpaces()
            if (pos >= src.length) return ""
            if (src[pos] != '{') {
                val c = src[pos++]
                return c.toString()
            }
            pos++ // '{'
            val start = pos
            var nest = 1
            while (pos < src.length && nest > 0) {
                val c = src[pos]
                if (c == '\\' && pos + 1 < src.length) {
                    pos += 2
                    continue
                }
                if (c == '{') nest++
                else if (c == '}') nest--
                pos++
            }
            return src.substring(start, (pos - 1).coerceAtLeast(start))
        }

        private fun parseDelimiter(): String {
            skipSpaces()
            if (pos >= src.length) return ""
            if (src[pos] == '.') {
                pos++
                return ""
            }
            if (src[pos] == '\\') {
                val cmd = readCommand()
                return when (cmd) {
                    "{", "lbrace" -> "{"
                    "}", "rbrace" -> "}"
                    "langle" -> "⟨"
                    "rangle" -> "⟩"
                    "lfloor" -> "⌊"
                    "rfloor" -> "⌋"
                    "lceil" -> "⌈"
                    "rceil" -> "⌉"
                    "|", "Vert", "lVert", "rVert" -> "‖"
                    "vert", "lvert", "rvert" -> "|"
                    else -> SYMBOLS[cmd] ?: cmd
                }
            }
            return src[pos++].toString()
        }

        private fun parseAtom(depth: Int): MathNode? {
            checkDepth(depth)
            skipSpaces()
            if (pos >= src.length) return null
            val ch = src[pos]
            if (ch == '{') {
                pos++
                val items = parseSequence(depth + 1, setOf("}"))
                if (pos < src.length && src[pos] == '}') pos++
                return wrapRow(items)
            }
            if (ch == '}' || ch == '&') {
                pos++
                return null
            }
            if (ch == '\\') {
                return parseCommand(depth)
            }
            if (ch.isDigit()) {
                val start = pos
                while (pos < src.length && (src[pos].isDigit() || (src[pos] == '.' && pos + 1 < src.length && src[pos + 1].isDigit()))) {
                    pos++
                }
                return MathNode.Symbol(src.substring(start, pos), MathRole.NUMBER)
            }
            if (ch.isLetter()) {
                pos++
                return MathNode.Symbol(ch.toString(), MathRole.NORMAL)
            }
            pos++
            return when (ch) {
                '+', '-', '*', '/' -> MathNode.Symbol(if (ch == '-') "−" else ch.toString(), MathRole.OPERATOR)
                '=', '<', '>' -> MathNode.Symbol(ch.toString(), MathRole.RELATION)
                ',', ';', ':', '.' -> MathNode.Symbol(ch.toString(), MathRole.PUNCT)
                '~' -> MathNode.Space(0.35f)
                else -> MathNode.Symbol(ch.toString(), MathRole.NORMAL)
            }
        }

        private fun parseCommand(depth: Int): MathNode? {
            val cmd = readCommand()
            return when (cmd) {
                "", "displaystyle", "textstyle", "scriptstyle", "scriptscriptstyle",
                "limits", "nolimits", "big", "Big", "bigg", "Bigg",
                "bigl", "bigr", "Bigl", "Bigr", "biggl", "biggr", "Biggl", "Biggr",
                "notag", "nonumber" -> null

                ",", "thinspace" -> MathNode.Space(0.18f)
                ":", "medspace", ">" -> MathNode.Space(0.25f)
                ";", "thickspace" -> MathNode.Space(0.35f)
                " " -> MathNode.Space(0.30f)
                "quad" -> MathNode.Space(0.9f)
                "qquad" -> MathNode.Space(1.8f)
                "!" -> MathNode.Space(0f)

                "frac", "dfrac", "tfrac", "cfrac" -> {
                    val num = parseGroupOrAtom(depth + 1)
                    val den = parseGroupOrAtom(depth + 1)
                    MathNode.Fraction(num, den, barless = false)
                }
                "binom", "dbinom", "tbinom" -> {
                    val num = parseGroupOrAtom(depth + 1)
                    val den = parseGroupOrAtom(depth + 1)
                    MathNode.Delimited("(", ")", MathNode.Fraction(num, den, barless = true))
                }
                "sqrt" -> {
                    val idx = parseOptionalBracket(depth + 1)
                    val rad = parseGroupOrAtom(depth + 1)
                    MathNode.Root(rad, idx)
                }
                "left" -> {
                    val leftD = parseDelimiter()
                    val body = wrapRow(parseSequence(depth + 1, setOf("\\right", "}")))
                    val rightD = if (peekCommand() == "right") {
                        readCommand()
                        parseDelimiter()
                    } else ""
                    MathNode.Delimited(leftD, rightD, body)
                }
                "right" -> {
                    parseDelimiter()
                    null
                }
                "begin" -> parseEnvironment(depth + 1)
                "end" -> {
                    parseRawBraceArg()
                    null
                }
                "boxed" -> MathNode.Boxed(parseGroupOrAtom(depth + 1))
                "text", "textrm", "mbox", "hbox" -> {
                    val txt = parseRawBraceArg()
                    MathNode.Styled(MathFontStyle.TEXT, MathNode.Symbol(txt, MathRole.TEXT))
                }
                "operatorname" -> {
                    val txt = parseRawBraceArg()
                    MathNode.Symbol(txt, MathRole.FUNCTION)
                }
                "mathrm", "rm" -> MathNode.Styled(MathFontStyle.ROMAN, parseGroupOrAtom(depth + 1))
                "mathbf", "boldsymbol", "bm", "bf" -> MathNode.Styled(MathFontStyle.BOLD, parseGroupOrAtom(depth + 1))
                "mathit", "it" -> MathNode.Styled(MathFontStyle.ITALIC, parseGroupOrAtom(depth + 1))
                "mathtt", "tt" -> MathNode.Styled(MathFontStyle.MONOSPACE, parseGroupOrAtom(depth + 1))
                "mathbb" -> MathNode.Styled(MathFontStyle.BLACKBOARD, parseGroupOrAtom(depth + 1))
                "mathcal", "mathscr" -> MathNode.Styled(MathFontStyle.CALLIGRAPHIC, parseGroupOrAtom(depth + 1))
                "textcolor" -> {
                    val col = parseColorName(parseRawBraceArg())
                    val body = parseGroupOrAtom(depth + 1)
                    MathNode.Styled(MathFontStyle.NORMAL, body, colorOverride = col)
                }
                "color" -> {
                    parseRawBraceArg()
                    null
                }
                "hat", "widehat" -> MathNode.Accent(MathAccentKind.HAT, parseGroupOrAtom(depth + 1))
                "bar" -> MathNode.Accent(MathAccentKind.BAR, parseGroupOrAtom(depth + 1))
                "vec", "overrightarrow" -> MathNode.Accent(MathAccentKind.VEC, parseGroupOrAtom(depth + 1))
                "tilde", "widetilde" -> MathNode.Accent(MathAccentKind.TILDE, parseGroupOrAtom(depth + 1))
                "dot" -> MathNode.Accent(MathAccentKind.DOT, parseGroupOrAtom(depth + 1))
                "ddot" -> MathNode.Accent(MathAccentKind.DDOT, parseGroupOrAtom(depth + 1))
                "overline" -> MathNode.Accent(MathAccentKind.OVERLINE, parseGroupOrAtom(depth + 1))
                "underline" -> MathNode.Accent(MathAccentKind.UNDERLINE, parseGroupOrAtom(depth + 1))
                "overbrace" -> MathNode.Accent(MathAccentKind.OVERBRACE, parseGroupOrAtom(depth + 1))
                "underbrace" -> MathNode.Accent(MathAccentKind.UNDERBRACE, parseGroupOrAtom(depth + 1))
                "xrightarrow", "xleftarrow" -> {
                    val below = parseOptionalBracket(depth + 1)
                    val above = parseGroupOrAtom(depth + 1)
                    val arrow = if (cmd == "xrightarrow") "⟶" else "⟵"
                    MathNode.BigOp(arrow, lower = below, upper = above)
                }
                "overset" -> {
                    val top = parseGroupOrAtom(depth + 1)
                    val base = parseGroupOrAtom(depth + 1)
                    MathNode.BigOp(flattenSimpleText(base), upper = top)
                }
                "underset" -> {
                    val bot = parseGroupOrAtom(depth + 1)
                    val base = parseGroupOrAtom(depth + 1)
                    MathNode.BigOp(flattenSimpleText(base), lower = bot)
                }
                "\\" -> MathNode.Symbol("  ", MathRole.TEXT)
                else -> {
                    GREEK_MAP[cmd]?.let { return MathNode.Symbol(it, MathRole.GREEK) }
                    BIG_OPS[cmd]?.let { return MathNode.BigOp(it) }
                    if (cmd in FUNCTIONS) return MathNode.Symbol(cmd, MathRole.FUNCTION)
                    SYMBOLS[cmd]?.let { sym ->
                        val role = if (sym in setOf("=", "≠", "≤", "≥", "≈", "≡", "∼", "∈", "∉", "⊂", "⊃", "⊆", "⊇", "→", "←", "↔", "⇒", "⇐", "⇔", "⟹", "⟺")) {
                            MathRole.RELATION
                        } else {
                            MathRole.OPERATOR
                        }
                        return MathNode.Symbol(sym, role)
                    }
                    MathNode.Symbol(cmd, MathRole.TEXT)
                }
            }
        }

        private fun parseEnvironment(depth: Int): MathNode {
            val env = parseRawBraceArg().trim()
            if (env == "array") {
                // Skip optional column specification like {cc}
                skipSpaces()
                if (pos < src.length && src[pos] == '{') parseRawBraceArg()
            }
            val (leftD, rightD) = when (env) {
                "pmatrix", "smallmatrix" -> "(" to ")"
                "bmatrix" -> "[" to "]"
                "Bmatrix" -> "{" to "}"
                "vmatrix" -> "|" to "|"
                "Vmatrix" -> "‖" to "‖"
                "cases", "dcases" -> "{" to ""
                else -> "" to ""
            }
            val rows = ArrayList<List<MathNode>>()
            var currentRow = ArrayList<MathNode>()
            while (pos < src.length) {
                val cellItems = parseSequence(depth + 1, setOf("&", "\\\\", "\\end"))
                currentRow.add(wrapRow(cellItems))
                skipSpaces()
                if (pos >= src.length) break
                if (src[pos] == '&') {
                    pos++
                    continue
                }
                val peek = peekCommand()
                if (peek == "\\" || peek == "cr") {
                    readCommand()
                    // Optional row spacing like \\[4pt]
                    parseOptionalBracket(depth + 1)
                    rows.add(currentRow)
                    currentRow = ArrayList()
                    continue
                }
                if (peek == "end") {
                    readCommand()
                    parseRawBraceArg()
                    break
                }
                break
            }
            if (currentRow.isNotEmpty() && !(currentRow.size == 1 && currentRow[0] == MathNode.Symbol(""))) {
                rows.add(currentRow)
            }
            return MathNode.Matrix(rows, leftD, rightD)
        }

        private fun parseColorName(raw: String): Color? {
            val clean = raw.trim().lowercase()
            NAMED_COLORS[clean]?.let { return it }
            return ai.antigem.ui.components.parseHexOrRgbColor(clean)
        }
    }

    private fun flattenSimpleText(node: MathNode): String = when (node) {
        is MathNode.Symbol -> node.text
        is MathNode.Row -> node.items.joinToString("") { flattenSimpleText(it) }
        is MathNode.Styled -> flattenSimpleText(node.body)
        else -> "?"
    }
}

private data class MathPalette(
    val text: Color,
    val number: Color,
    val operator: Color,
    val greek: Color,
    val function: Color,
    val rule: Color,
)

@Composable
private fun rememberMathPalette(isDark: Boolean): MathPalette {
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    val base = ink?.body ?: colors.onSurface
    return remember(isDark, base) {
        if (isDark) {
            MathPalette(
                text = base,
                number = Color(0xFFFFB74D),
                operator = Color(0xFF4DD0E1),
                greek = Color(0xFFFFE082),
                function = Color(0xFF81C784),
                rule = base.copy(alpha = 0.72f),
            )
        } else {
            MathPalette(
                text = base,
                number = Color(0xFFE65100),
                operator = Color(0xFF00796B),
                greek = Color(0xFF7B1FA2),
                function = Color(0xFF1565C0),
                rule = base.copy(alpha = 0.75f),
            )
        }
    }
}

/**
 * Renders a display [MarkdownBlock.Math] block natively on Desktop using Compose 2D layout.
 * Zero WebView / browser engine / JLaTeXMath dependency; includes Source toggle, Copy LaTeX,
 * chemistry expansion, and automatic graceful fallback to raw LaTeX source on complex/failing formulas.
 */
@Composable
internal fun DesktopMathBlockView(
    latex: String,
    complete: Boolean = true,
    showSourceExternal: Boolean? = null,
    onToggleSource: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val policy = LocalDesktopRendererPolicy.current
    val selectionHost = LocalUiSelectionHost.current
    val ink = messageInk()
    val colors = MaterialTheme.colorScheme
    val isDark = colors.surface.luminance() < 0.5f
    val palette = rememberMathPalette(isDark)
    val baseFontSize = LocalChatType.current?.body?.fontSize ?: 15.sp

    val isChem = remember(latex) { DesktopMathParser.isChemistry(latex) }
    val label = if (isChem) "Chemistry / LaTeX" else "LaTeX"

    var localShowSource by remember(latex) { mutableStateOf(false) }
    val showSource = showSourceExternal ?: localShowSource
    var copied by remember(latex) { mutableStateOf(false) }

    // While streaming an unclosed math fence, show clean source to avoid partial-command layout thrash.
    if (!complete) {
        DesktopRawSourceFallbackCard(
            label = label,
            source = latex,
            badge = L.desktopRender.streamingBadge,
            modifier = modifier.blockMargin(6.dp),
            testTagName = "desktop-math-streaming",
        )
        return
    }

    if (!policy.enableMathLayout) {
        DesktopRawSourceFallbackCard(
            label = label,
            source = latex,
            note = L.desktopRender.mathFallbackNote,
            badge = L.desktopRender.rendererFallback,
            modifier = modifier.blockMargin(6.dp),
            testTagName = "desktop-math-fallback",
        )
        return
    }

    val parsedResult = remember(latex, policy.injectFailure) {
        runDesktopRenderSafe(policy, "math") {
            DesktopMathParser.parse(latex)
        }
    }

    val ast = parsedResult.getOrNull()
    if (ast == null) {
        DesktopRawSourceFallbackCard(
            label = label,
            source = latex,
            note = L.desktopRender.mathFallbackNote,
            badge = L.desktopRender.rendererFallback,
            modifier = modifier.blockMargin(6.dp),
            testTagName = "desktop-math-fallback",
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .blockMargin(6.dp)
            .testTag("desktop-math-rendered")
            .messagePanel(colors.surfaceContainer, ink?.border ?: colors.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(ink?.codeHeader ?: colors.surfaceVariant.copy(alpha = 0.45f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = ink?.secondary ?: colors.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = {
                    val next = !showSource
                    localShowSource = next
                    onToggleSource?.invoke(next)
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    if (showSource) L.desktopRender.showRendered else L.desktopRender.showSource,
                    fontSize = 11.5.sp,
                )
            }
            TextButton(
                onClick = { copied = selectionHost.copyText("LaTeX", latex) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(
                    if (copied) ChatActionIcons.Check else ChatActionIcons.Copy,
                    contentDescription = if (copied) L.common.copied else L.common.copy,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(if (copied) L.common.copied else L.common.copy, fontSize = 11.5.sp)
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = ink?.border ?: colors.outlineVariant)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (showSource) {
                Text(
                    text = latex,
                    fontFamily = ChatMono,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    color = ink?.body ?: colors.onSurface,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    modifier = Modifier.testTag("desktop-math-source-view"),
                )
            } else {
                MathNodeView(
                    node = ast,
                    fontSize = (baseFontSize.value * 1.15f).sp,
                    palette = palette,
                    style = MathFontStyle.NORMAL,
                    colorOverride = null,
                )
            }
        }
    }
}

@Composable
private fun MathNodeView(
    node: MathNode,
    fontSize: TextUnit,
    palette: MathPalette,
    style: MathFontStyle,
    colorOverride: Color?,
) {
    when (node) {
        is MathNode.Row -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(1.dp),
            ) {
                node.items.forEach { child ->
                    MathNodeView(child, fontSize, palette, style, colorOverride)
                }
            }
        }
        is MathNode.Symbol -> {
            if (node.text.isEmpty()) return
            val shown = transformStyleGlyphs(node.text, style)
            val color = colorOverride ?: when (node.role) {
                MathRole.NUMBER -> palette.number
                MathRole.GREEK -> palette.greek
                MathRole.FUNCTION -> palette.function
                MathRole.OPERATOR -> palette.operator
                MathRole.RELATION -> palette.operator
                MathRole.NORMAL, MathRole.TEXT, MathRole.PUNCT -> palette.text
            }
            val fontStyle = when {
                style == MathFontStyle.ROMAN || style == MathFontStyle.TEXT || style == MathFontStyle.MONOSPACE || style == MathFontStyle.BLACKBOARD -> FontStyle.Normal
                style == MathFontStyle.ITALIC -> FontStyle.Italic
                node.role == MathRole.NORMAL && shown.length == 1 && shown[0].isLetter() -> FontStyle.Italic
                else -> FontStyle.Normal
            }
            val fontWeight = when (style) {
                MathFontStyle.BOLD -> FontWeight.Bold
                else -> FontWeight.Normal
            }
            val fontFamily = when (style) {
                MathFontStyle.MONOSPACE -> ChatMono
                MathFontStyle.TEXT -> FontFamily.SansSerif
                else -> FontFamily.Serif
            }
            val padH = when (node.role) {
                MathRole.RELATION -> 4.dp
                MathRole.OPERATOR -> 2.dp
                MathRole.FUNCTION -> 2.dp
                else -> 0.dp
            }
            Text(
                text = shown,
                color = color,
                fontSize = fontSize,
                fontStyle = fontStyle,
                fontWeight = fontWeight,
                fontFamily = fontFamily,
                softWrap = false,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                modifier = if (padH > 0.dp) Modifier.padding(horizontal = padH) else Modifier,
            )
        }
        is MathNode.Space -> {
            val widthDp = (node.widthEm * fontSize.value * 0.55f).dp
            if (widthDp > 0.dp) Spacer(Modifier.width(widthDp))
        }
        is MathNode.Fraction -> {
            val childSize = (fontSize.value * 0.84f).coerceAtLeast(10f).sp
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 4.dp).width(IntrinsicSize.Max),
            ) {
                Box(Modifier.padding(horizontal = 4.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                    MathNodeView(node.numerator, childSize, palette, style, colorOverride)
                }
                if (!node.barless) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.2.dp)
                            .background(colorOverride ?: palette.rule)
                    )
                } else {
                    Spacer(Modifier.height(2.dp))
                }
                Box(Modifier.padding(horizontal = 4.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                    MathNodeView(node.denominator, childSize, palette, style, colorOverride)
                }
            }
        }
        is MathNode.Root -> {
            val ruleColor = colorOverride ?: palette.rule
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                if (node.index != null) {
                    Box(Modifier.padding(bottom = 8.dp, end = 1.dp)) {
                        MathNodeView(node.index, (fontSize.value * 0.62f).coerceAtLeast(9f).sp, palette, style, colorOverride)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.height(IntrinsicSize.Min),
                ) {
                    Canvas(
                        modifier = Modifier
                            .width(10.dp)
                            .fillMaxHeight()
                            .heightIn(min = 18.dp)
                    ) {
                        val w = size.width
                        val h = size.height
                        val p = Path().apply {
                            moveTo(0f, h * 0.56f)
                            lineTo(w * 0.25f, h * 0.52f)
                            lineTo(w * 0.52f, h * 0.92f)
                            lineTo(w, 1.dp.toPx())
                        }
                        drawPath(
                            path = p,
                            color = ruleColor,
                            style = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                        )
                    }
                    Column(Modifier.width(IntrinsicSize.Max)) {
                        Box(Modifier.fillMaxWidth().height(1.2.dp).background(ruleColor))
                        Box(Modifier.padding(start = 3.dp, end = 4.dp, top = 2.dp)) {
                            MathNodeView(node.radicand, fontSize, palette, style, colorOverride)
                        }
                    }
                }
            }
        }
        is MathNode.Script -> {
            val scriptSize = (fontSize.value * 0.72f).coerceAtLeast(9.5f).sp
            Row(verticalAlignment = Alignment.CenterVertically) {
                MathNodeView(node.base, fontSize, palette, style, colorOverride)
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.padding(start = 1.dp),
                ) {
                    if (node.sup != null) {
                        Box(Modifier.padding(bottom = if (node.sub != null) 2.dp else 6.dp)) {
                            MathNodeView(node.sup, scriptSize, palette, style, colorOverride)
                        }
                    }
                    if (node.sub != null) {
                        Box(Modifier.padding(top = if (node.sup != null) 0.dp else 6.dp)) {
                            MathNodeView(node.sub, scriptSize, palette, style, colorOverride)
                        }
                    }
                }
            }
        }
        is MathNode.BigOp -> {
            val limitSize = (fontSize.value * 0.68f).coerceAtLeast(9.5f).sp
            val opSize = if (node.symbol.length == 1) (fontSize.value * 1.45f).sp else fontSize
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 3.dp),
            ) {
                if (node.upper != null) {
                    MathNodeView(node.upper, limitSize, palette, style, colorOverride)
                }
                Text(
                    text = node.symbol,
                    color = colorOverride ?: palette.operator,
                    fontSize = opSize,
                    fontFamily = FontFamily.Serif,
                    softWrap = false,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                )
                if (node.lower != null) {
                    MathNodeView(node.lower, limitSize, palette, style, colorOverride)
                }
            }
        }
        is MathNode.Delimited -> {
            val delimColor = colorOverride ?: palette.text
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 1.dp),
            ) {
                if (node.left.isNotEmpty()) {
                    Text(
                        text = node.left,
                        color = delimColor,
                        fontSize = (fontSize.value * 1.15f).sp,
                        fontFamily = FontFamily.Serif,
                        modifier = Modifier.padding(end = 1.dp),
                    )
                }
                MathNodeView(node.body, fontSize, palette, style, colorOverride)
                if (node.right.isNotEmpty()) {
                    Text(
                        text = node.right,
                        color = delimColor,
                        fontSize = (fontSize.value * 1.15f).sp,
                        fontFamily = FontFamily.Serif,
                        modifier = Modifier.padding(start = 1.dp),
                    )
                }
            }
        }
        is MathNode.Matrix -> {
            val delimColor = colorOverride ?: palette.rule
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(IntrinsicSize.Min).padding(horizontal = 3.dp),
            ) {
                if (node.leftDelim.isNotEmpty()) {
                    MatrixBracket(node.leftDelim, isLeft = true, color = delimColor)
                }
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    node.rows.forEach { row ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            row.forEach { cell ->
                                MathNodeView(cell, (fontSize.value * 0.92f).sp, palette, style, colorOverride)
                            }
                        }
                    }
                }
                if (node.rightDelim.isNotEmpty()) {
                    MatrixBracket(node.rightDelim, isLeft = false, color = delimColor)
                }
            }
        }
        is MathNode.Accent -> {
            val accentColor = colorOverride ?: palette.text
            val topGlyph = when (node.kind) {
                MathAccentKind.HAT -> "^"
                MathAccentKind.BAR -> "¯"
                MathAccentKind.VEC -> "→"
                MathAccentKind.TILDE -> "˜"
                MathAccentKind.DOT -> "˙"
                MathAccentKind.DDOT -> "¨"
                MathAccentKind.OVERBRACE -> "⏞"
                else -> null
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(IntrinsicSize.Max),
            ) {
                if (topGlyph != null) {
                    Text(
                        text = topGlyph,
                        color = accentColor,
                        fontSize = (fontSize.value * 0.72f).sp,
                        lineHeight = (fontSize.value * 0.6f).sp,
                    )
                }
                if (node.kind == MathAccentKind.OVERLINE) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(accentColor))
                }
                MathNodeView(node.body, fontSize, palette, style, colorOverride)
                if (node.kind == MathAccentKind.UNDERLINE) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(accentColor))
                }
                if (node.kind == MathAccentKind.UNDERBRACE) {
                    Text(
                        text = "⏟",
                        color = accentColor,
                        fontSize = (fontSize.value * 0.72f).sp,
                        lineHeight = (fontSize.value * 0.6f).sp,
                    )
                }
            }
        }
        is MathNode.Boxed -> {
            Box(
                modifier = Modifier
                    .border(BorderStroke(1.dp, colorOverride ?: palette.rule), RoundedCornerShape(3.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                MathNodeView(node.body, fontSize, palette, style, colorOverride)
            }
        }
        is MathNode.Styled -> {
            MathNodeView(
                node = node.body,
                fontSize = fontSize,
                palette = palette,
                style = if (node.style == MathFontStyle.NORMAL) style else node.style,
                colorOverride = node.colorOverride ?: colorOverride,
            )
        }
    }
}

@Composable
private fun MatrixBracket(delim: String, isLeft: Boolean, color: Color) {
    Canvas(modifier = Modifier.width(8.dp).fillMaxHeight().heightIn(min = 24.dp)) {
        val stroke = 1.4.dp.toPx()
        val w = size.width
        val h = size.height
        when (delim) {
            "[" -> {
                drawLine(color, Offset(w * 0.35f, 1f), Offset(w * 0.35f, h - 1f), stroke)
                drawLine(color, Offset(w * 0.35f, 1f), Offset(w, 1f), stroke)
                drawLine(color, Offset(w * 0.35f, h - 1f), Offset(w, h - 1f), stroke)
            }
            "]" -> {
                drawLine(color, Offset(w * 0.65f, 1f), Offset(w * 0.65f, h - 1f), stroke)
                drawLine(color, Offset(0f, 1f), Offset(w * 0.65f, 1f), stroke)
                drawLine(color, Offset(0f, h - 1f), Offset(w * 0.65f, h - 1f), stroke)
            }
            "|" -> {
                drawLine(color, Offset(w * 0.5f, 1f), Offset(w * 0.5f, h - 1f), stroke)
            }
            "‖" -> {
                drawLine(color, Offset(w * 0.3f, 1f), Offset(w * 0.3f, h - 1f), stroke)
                drawLine(color, Offset(w * 0.7f, 1f), Offset(w * 0.7f, h - 1f), stroke)
            }
            "{" -> {
                val p = Path().apply {
                    moveTo(w, 1f)
                    quadraticTo(w * 0.35f, 2f, w * 0.45f, h * 0.42f)
                    lineTo(w * 0.12f, h * 0.5f)
                    lineTo(w * 0.45f, h * 0.58f)
                    quadraticTo(w * 0.35f, h - 2f, w, h - 1f)
                }
                drawPath(p, color, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            "}" -> {
                val p = Path().apply {
                    moveTo(0f, 1f)
                    quadraticTo(w * 0.65f, 2f, w * 0.55f, h * 0.42f)
                    lineTo(w * 0.88f, h * 0.5f)
                    lineTo(w * 0.55f, h * 0.58f)
                    quadraticTo(w * 0.65f, h - 2f, 0f, h - 1f)
                }
                drawPath(p, color, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            else -> {
                val p = Path().apply {
                    if (isLeft) {
                        moveTo(w, 1f)
                        quadraticTo(0f, h * 0.5f, w, h - 1f)
                    } else {
                        moveTo(0f, 1f)
                        quadraticTo(w, h * 0.5f, 0f, h - 1f)
                    }
                }
                drawPath(p, color, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
    }
}

private fun transformStyleGlyphs(text: String, style: MathFontStyle): String {
    if (style != MathFontStyle.BLACKBOARD) return text
    return buildString(text.length) {
        for (c in text) {
            append(
                when (c) {
                    'C' -> "ℂ"
                    'H' -> "ℍ"
                    'N' -> "ℕ"
                    'P' -> "ℙ"
                    'Q' -> "ℚ"
                    'R' -> "ℝ"
                    'Z' -> "ℤ"
                    else -> c.toString()
                }
            )
        }
    }
}

/**
 * Appends styled, selectable inline math into an [AnnotatedString.Builder] without WebView or JLaTeXMath.
 * Expands mhchem (\ce / \pu) and uses native Compose superscript/subscript baseline shifts when AST parsing succeeds.
 */
internal fun appendDesktopInlineMath(
    builder: AnnotatedString.Builder,
    rawLatex: String,
    isDark: Boolean,
    baseColor: Color,
    inlineBg: Color,
) {
    val expanded = DesktopMathParser.preprocess(rawLatex)
    val parsed = runCatching { DesktopMathParser.parse(expanded) }.getOrNull()
    if (parsed == null) {
        val fallback = formatLatexToNativeMath(expanded)
        builder.pushStyle(
            SpanStyle(
                fontFamily = FontFamily.Serif,
                fontStyle = FontStyle.Italic,
                color = baseColor,
                background = inlineBg,
            )
        )
        builder.append(fallback)
        builder.pop()
        return
    }
    builder.pushStyle(SpanStyle(fontFamily = FontFamily.Serif, background = inlineBg))
    appendInlineNode(builder, parsed, isDark, baseColor, MathFontStyle.NORMAL, null)
    builder.pop()
}

private fun appendInlineNode(
    builder: AnnotatedString.Builder,
    node: MathNode,
    isDark: Boolean,
    baseColor: Color,
    style: MathFontStyle,
    colorOverride: Color?,
) {
    when (node) {
        is MathNode.Row -> node.items.forEach { appendInlineNode(builder, it, isDark, baseColor, style, colorOverride) }
        is MathNode.Symbol -> {
            val text = transformStyleGlyphs(node.text, style)
            val color = colorOverride ?: when (node.role) {
                MathRole.NUMBER -> if (isDark) Color(0xFFFFB74D) else Color(0xFFE65100)
                MathRole.GREEK -> if (isDark) Color(0xFFFFE082) else Color(0xFF7B1FA2)
                MathRole.FUNCTION -> if (isDark) Color(0xFF81C784) else Color(0xFF1565C0)
                MathRole.OPERATOR, MathRole.RELATION -> if (isDark) Color(0xFF4DD0E1) else Color(0xFF00796B)
                else -> baseColor
            }
            val italic = style != MathFontStyle.ROMAN && style != MathFontStyle.TEXT &&
                style != MathFontStyle.BLACKBOARD && node.role == MathRole.NORMAL &&
                text.length == 1 && text[0].isLetter()
            builder.pushStyle(
                SpanStyle(
                    color = color,
                    fontStyle = if (italic || style == MathFontStyle.ITALIC) FontStyle.Italic else FontStyle.Normal,
                    fontWeight = if (style == MathFontStyle.BOLD) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = if (style == MathFontStyle.MONOSPACE) ChatMono else FontFamily.Serif,
                )
            )
            if (node.role == MathRole.RELATION) builder.append(' ')
            builder.append(text)
            if (node.role == MathRole.RELATION) builder.append(' ')
            builder.pop()
        }
        is MathNode.Space -> if (node.widthEm > 0.1f) builder.append(' ')
        is MathNode.Fraction -> {
            appendInlineNode(builder, node.numerator, isDark, baseColor, style, colorOverride)
            builder.append(if (node.barless) " choose " else "/")
            appendInlineNode(builder, node.denominator, isDark, baseColor, style, colorOverride)
        }
        is MathNode.Root -> {
            if (node.index != null) {
                builder.pushStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 10.sp))
                appendInlineNode(builder, node.index, isDark, baseColor, style, colorOverride)
                builder.pop()
            }
            builder.append("√(")
            appendInlineNode(builder, node.radicand, isDark, baseColor, style, colorOverride)
            builder.append(")")
        }
        is MathNode.Script -> {
            appendInlineNode(builder, node.base, isDark, baseColor, style, colorOverride)
            if (node.sub != null) {
                builder.pushStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 11.sp))
                appendInlineNode(builder, node.sub, isDark, baseColor, style, colorOverride)
                builder.pop()
            }
            if (node.sup != null) {
                builder.pushStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 11.sp))
                appendInlineNode(builder, node.sup, isDark, baseColor, style, colorOverride)
                builder.pop()
            }
        }
        is MathNode.BigOp -> {
            builder.append(node.symbol)
            if (node.lower != null) {
                builder.pushStyle(SpanStyle(baselineShift = BaselineShift.Subscript, fontSize = 10.sp))
                appendInlineNode(builder, node.lower, isDark, baseColor, style, colorOverride)
                builder.pop()
            }
            if (node.upper != null) {
                builder.pushStyle(SpanStyle(baselineShift = BaselineShift.Superscript, fontSize = 10.sp))
                appendInlineNode(builder, node.upper, isDark, baseColor, style, colorOverride)
                builder.pop()
            }
        }
        is MathNode.Delimited -> {
            builder.append(node.left)
            appendInlineNode(builder, node.body, isDark, baseColor, style, colorOverride)
            builder.append(node.right)
        }
        is MathNode.Matrix -> {
            builder.append(node.leftDelim.ifEmpty { "[" })
            node.rows.forEachIndexed { rIdx, row ->
                if (rIdx > 0) builder.append("; ")
                row.forEachIndexed { cIdx, cell ->
                    if (cIdx > 0) builder.append(", ")
                    appendInlineNode(builder, cell, isDark, baseColor, style, colorOverride)
                }
            }
            builder.append(node.rightDelim.ifEmpty { "]" })
        }
        is MathNode.Accent -> {
            appendInlineNode(builder, node.body, isDark, baseColor, style, colorOverride)
            val combining = when (node.kind) {
                MathAccentKind.HAT -> "\u0302"
                MathAccentKind.BAR, MathAccentKind.OVERLINE -> "\u0304"
                MathAccentKind.VEC -> "\u20D7"
                MathAccentKind.TILDE -> "\u0303"
                MathAccentKind.DOT -> "\u0307"
                MathAccentKind.DDOT -> "\u0308"
                else -> ""
            }
            if (combining.isNotEmpty()) builder.append(combining)
        }
        is MathNode.Boxed -> {
            builder.append("[")
            appendInlineNode(builder, node.body, isDark, baseColor, style, colorOverride)
            builder.append("]")
        }
        is MathNode.Styled -> {
            appendInlineNode(
                builder,
                node.body,
                isDark,
                baseColor,
                if (node.style == MathFontStyle.NORMAL) style else node.style,
                node.colorOverride ?: colorOverride,
            )
        }
    }
}
