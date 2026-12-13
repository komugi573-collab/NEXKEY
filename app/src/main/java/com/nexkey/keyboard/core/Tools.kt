package com.nexkey.keyboard.core

import java.math.BigDecimal
import java.math.MathContext

/**
 * Калькулятор: + − × ÷ ^ % !, скобки, √ ∛ π e, функции sin cos tan asin acos atan ln log lg exp abs sqrt cbrt
 * floor ceil round, неявное умножение (2π, 2(3+4)), десятичная точка или запятая, значение Ans.
 * Незакрытые скобки в конце закрываются сами, поэтому результат можно показывать по мере набора.
 */
object Calculator {
    val FUNCTIONS = listOf("sin", "cos", "tan", "asin", "acos", "atan", "ln", "log", "lg", "exp", "abs", "sqrt", "cbrt", "floor", "ceil", "round")

    fun evaluate(expression: String, degrees: Boolean = true, ans: String? = null): String? {
        var s = expression.replace('×', '*').replace('÷', '/').replace('−', '-').replace('–', '-').replace(',', '.')
            .filter { !it.isWhitespace() }.lowercase()
        if (s.isEmpty() || s.length > 200) return null
        val open = s.count { it == '(' } - s.count { it == ')' }
        if (open > 0) s += ")".repeat(open)
        return try {
            val p = Parser(s, degrees, ans?.replace(',', '.')?.toDoubleOrNull())
            val v = p.sum()
            if (p.pos != s.length || v.isNaN() || v.isInfinite()) null else format(v)
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    /** Результат до 12 значащих цифр без хвостовых нулей. */
    fun format(v: Double): String {
        if (v == 0.0) return "0"
        val abs = kotlin.math.abs(v)
        return BigDecimal(v).round(MathContext(12)).stripTrailingZeros().let {
            if (abs < 1e15 && abs > 1e-9) it.toPlainString() else it.toString()
        }
    }

    /** Удаляет последний «знак» выражения целиком: sin( и √( исчезают вместе со скобкой. */
    fun backspace(expression: String): String {
        if (expression.isEmpty()) return expression
        val low = expression.lowercase()
        for (token in FUNCTIONS.sortedByDescending { it.length } + listOf("ans")) {
            val withParen = "$token("
            if (low.endsWith(withParen)) return expression.dropLast(withParen.length)
            if (low.endsWith(token)) return expression.dropLast(token.length)
        }
        return expression.dropLast(1)
    }

    private class Parser(val s: String, val degrees: Boolean, val ans: Double?) {
        var pos = 0
        private var depth = 0

        private fun eat(c: Char): Boolean = if (pos < s.length && s[pos] == c) { pos++; true } else false

        private inline fun <T> guarded(block: () -> T): T {
            require(++depth < 240)
            try {
                return block()
            } finally {
                depth--
            }
        }

        private fun startsAtom(): Boolean {
            if (pos >= s.length) return false
            val c = s[pos]
            return c in '0'..'9' || c == '.' || c == '(' || c in 'a'..'z' || c == 'π' || c == '√' || c == '∛'
        }

        fun sum(): Double = guarded {
            var v = product()
            var more = true
            while (more) {
                when {
                    eat('+') -> v += percentOf(v)
                    eat('-') -> v -= percentOf(v)
                    else -> more = false
                }
            }
            v
        }

        // 200+10% = 220: процент после + и − считается от левой части.
        private fun percentOf(base: Double): Double {
            val start = pos
            val n = try { simpleOperand() } catch (e: IllegalArgumentException) { pos = start; return product() }
            if (pos < s.length && s[pos] == '%') {
                pos++
                if (pos >= s.length || s[pos] == '+' || s[pos] == '-' || s[pos] == ')') return base * n / 100
            }
            pos = start
            return product()
        }

        private fun simpleOperand(): Double {
            var sign = 1.0
            while (true) {
                if (eat('-')) sign = -sign else if (!eat('+')) break
            }
            var v = atom()
            while (eat('!')) v = factorial(v)
            return sign * v
        }

        private fun product(): Double {
            var v = signed()
            while (true) {
                v = when {
                    eat('*') -> v * signed()
                    eat('/') -> v / signed()
                    startsAtom() -> v * power()
                    else -> return v
                }
            }
        }

        // Минус слабее степени: -2^2 = -4.
        private fun signed(): Double = guarded {
            if (eat('-')) -signed() else if (eat('+')) signed() else power()
        }

        private fun power(): Double {
            val v = postfix()
            return if (eat('^')) Math.pow(v, signed()) else v
        }

        private fun postfix(): Double {
            var v = atom()
            while (true) {
                v = when {
                    eat('!') -> factorial(v)
                    eat('%') -> v / 100
                    else -> return v
                }
            }
        }

        private fun factorial(v: Double): Double {
            require(v >= 0 && v <= 170 && v == Math.floor(v))
            var r = 1.0
            for (i in 2..v.toInt()) r *= i
            return r
        }

        private fun argument(): Double = if (eat('(')) {
            val v = sum()
            require(eat(')'))
            v
        } else postfix()

        private fun atom(): Double = guarded {
            when {
                eat('(') -> {
                    val v = sum()
                    require(eat(')'))
                    v
                }
                eat('√') -> Math.sqrt(argument())
                eat('∛') -> Math.cbrt(argument())
                eat('π') -> Math.PI
                pos < s.length && s[pos] in 'a'..'z' -> named()
                else -> {
                    val start = pos
                    while (pos < s.length && (s[pos] in '0'..'9' || s[pos] == '.')) pos++
                    requireNotNull(s.substring(start, pos).toDoubleOrNull())
                }
            }
        }

        private fun named(): Double {
            val start = pos
            while (pos < s.length && s[pos] in 'a'..'z') pos++
            return when (val name = s.substring(start, pos)) {
                "pi" -> Math.PI
                "e" -> Math.E
                "ans" -> requireNotNull(ans)
                else -> function(name, argument())
            }
        }

        private fun clean(v: Double) = if (kotlin.math.abs(v) < 1e-12) 0.0 else v

        private fun function(name: String, x: Double): Double {
            val rad = if (degrees) Math.toRadians(x) else x
            return when (name) {
                "sin" -> clean(Math.sin(rad))
                "cos" -> clean(Math.cos(rad))
                "tan" -> if (degrees && ((x % 180.0) + 180.0) % 180.0 == 90.0) Double.NaN else clean(Math.tan(rad))
                "asin" -> Math.asin(x).let { if (degrees) Math.toDegrees(it) else it }
                "acos" -> Math.acos(x).let { if (degrees) Math.toDegrees(it) else it }
                "atan" -> Math.atan(x).let { if (degrees) Math.toDegrees(it) else it }
                "ln" -> Math.log(x)
                "log", "lg" -> Math.log10(x)
                "exp" -> Math.exp(x)
                "abs" -> Math.abs(x)
                "sqrt" -> Math.sqrt(x)
                "cbrt" -> Math.cbrt(x)
                "floor" -> Math.floor(x)
                "ceil" -> Math.ceil(x)
                "round" -> Math.floor(x + 0.5)
                else -> throw IllegalArgumentException(name)
            }
        }
    }
}

/** Преобразование регистра и декоративный Unicode. */
object TextTools {
    fun sentenceCase(s: String): String {
        var start = true
        val b = StringBuilder()
        for (c in s.lowercase()) {
            b.append(if (start && c.isLetter()) c.uppercaseChar() else c)
            if (c.isLetterOrDigit()) start = false
            if (c == '.' || c == '!' || c == '?' || c == '\n') start = true
        }
        return b.toString()
    }

    fun titleCase(s: String): String {
        var start = true
        val b = StringBuilder()
        for (c in s.lowercase()) {
            b.append(if (start) c.uppercaseChar() else c)
            start = !c.isLetterOrDigit() && c != '\''
        }
        return b.toString()
    }

    private fun map(s: String, upper: Int, lower: Int, digit: Int = 0): String {
        val b = StringBuilder()
        for (c in s) when {
            c in 'A'..'Z' && upper != 0 -> b.appendCodePoint(upper + (c - 'A'))
            c in 'a'..'z' && lower != 0 -> b.appendCodePoint(lower + (c - 'a'))
            c in '0'..'9' && digit != 0 -> b.appendCodePoint(digit + (c - '0'))
            else -> b.append(c)
        }
        return b.toString()
    }

    private fun combine(s: String, mark: Char): String =
        s.map { if (it.isWhitespace() || it.isSurrogate()) it.toString() else "$it$mark" }.joinToString("")

    val styles: List<Pair<String, (String) -> String>> = listOf(
        "ВЕРХНИЙ" to { s -> s.uppercase() },
        "нижний" to { s -> s.lowercase() },
        "Каждое Слово" to { s -> titleCase(s) },
        "Как в предложении" to { s -> sentenceCase(s) },
        "𝐁𝐨𝐥𝐝" to { s -> map(s, 0x1D400, 0x1D41A, 0x1D7CE) },
        "𝘐𝘵𝘢𝘭𝘪𝘤" to { s -> map(s, 0x1D608, 0x1D622) },
        "𝙼𝚘𝚗𝚘" to { s -> map(s, 0x1D670, 0x1D68A, 0x1D7F6) },
        "𝓢𝓬𝓻𝓲𝓹𝓽" to { s -> map(s, 0x1D4D0, 0x1D4EA) },
        "Ｗｉｄｅ" to { s -> map(s, 0xFF21, 0xFF41, 0xFF10) },
        "Ⓒⓘⓡⓒⓛⓔ" to { s -> map(s, 0x24B6, 0x24D0) },
        "З̶а̶ч̶ё̶р̶к̶" to { s -> combine(s, '̶') },
        "П̲о̲д̲ч̲ё̲р̲к̲" to { s -> combine(s, '̲') }
    )
}
