package com.nexkey.keyboard.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Числа и суммы прописью по-русски. */
object NumberWords {
    private val ones = arrayOf("", "один", "два", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять")
    private val onesFeminine = arrayOf("", "одна", "две", "три", "четыре", "пять", "шесть", "семь", "восемь", "девять")
    private val teens = arrayOf("десять", "одиннадцать", "двенадцать", "тринадцать", "четырнадцать", "пятнадцать",
        "шестнадцать", "семнадцать", "восемнадцать", "девятнадцать")
    private val tens = arrayOf("", "", "двадцать", "тридцать", "сорок", "пятьдесят", "шестьдесят", "семьдесят", "восемьдесят", "девяносто")
    private val hundreds = arrayOf("", "сто", "двести", "триста", "четыреста", "пятьсот", "шестьсот", "семьсот", "восемьсот", "девятьсот")

    private class Scale(val one: String, val few: String, val many: String, val feminine: Boolean)

    private val scales = listOf(
        null,
        Scale("тысяча", "тысячи", "тысяч", true),
        Scale("миллион", "миллиона", "миллионов", false),
        Scale("миллиард", "миллиарда", "миллиардов", false),
        Scale("триллион", "триллиона", "триллионов", false)
    )

    fun plural(n: Long, one: String, few: String, many: String): String {
        val m100 = n % 100
        val m10 = n % 10
        return when {
            m100 in 11..14 -> many
            m10 == 1L -> one
            m10 in 2..4 -> few
            else -> many
        }
    }

    private fun triple(v: Int, feminine: Boolean): List<String> {
        val out = ArrayList<String>()
        if (v / 100 > 0) out += hundreds[v / 100]
        val rest = v % 100
        if (rest in 10..19) out += teens[rest - 10]
        else {
            if (rest / 10 >= 2) out += tens[rest / 10]
            if (rest % 10 > 0) out += (if (feminine) onesFeminine else ones)[rest % 10]
        }
        return out
    }

    /** Число прописью; поддерживаются значения до 10^15 по модулю. */
    fun ru(n: Long, feminine: Boolean = false): String {
        require(n > -1_000_000_000_000_000L && n < 1_000_000_000_000_000L) { "Число слишком большое" }
        if (n == 0L) return "ноль"
        val words = ArrayList<String>()
        if (n < 0) words += "минус"
        var rest = kotlin.math.abs(n)
        val groups = ArrayList<Int>()
        while (rest > 0) {
            groups += (rest % 1000).toInt()
            rest /= 1000
        }
        for (i in groups.indices.reversed()) {
            val v = groups[i]
            if (v == 0) continue
            val scale = scales[i]
            words += triple(v, if (scale != null) scale.feminine else feminine)
            if (scale != null) words += plural(v.toLong(), scale.one, scale.few, scale.many)
        }
        return words.joinToString(" ")
    }

    /** Сумма в рублях прописью: «1234,56» → «Одна тысяча двести тридцать четыре рубля 56 копеек». */
    fun rubles(amount: String): String? {
        val cleaned = amount.filter { !it.isWhitespace() && it != ' ' }.replace(',', '.')
        if (cleaned.isEmpty() || cleaned.length > 24) return null
        val value = cleaned.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0) return null
        val rounded = value.setScale(2, RoundingMode.HALF_UP)
        val whole = rounded.toBigInteger()
        if (whole.bitLength() > 53) return null
        val rub = whole.toLong()
        if (rub >= 1_000_000_000_000_000L) return null
        val kop = rounded.subtract(BigDecimal(whole)).movePointRight(2).toInt()
        val text = ru(rub) + " " + plural(rub, "рубль", "рубля", "рублей") + " " +
            kop.toString().padStart(2, '0') + " " + plural(kop.toLong(), "копейка", "копейки", "копеек")
        return text.replaceFirstChar { it.uppercaseChar() }
    }
}

/** Транслитерация русских слов латиницей и обратно (упрощённо, по звучанию). */
object Translit {
    private val toLatin = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'д' to "d", 'е' to "e", 'ё' to "yo", 'ж' to "zh", 'з' to "z",
        'и' to "i", 'й' to "y", 'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
        'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "kh", 'ц' to "ts", 'ч' to "ch", 'ш' to "sh",
        'щ' to "shch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya"
    )

    private val digraphs = listOf(
        "shch" to "щ", "sch" to "щ", "yo" to "ё", "yu" to "ю", "ya" to "я", "zh" to "ж", "kh" to "х",
        "ts" to "ц", "ch" to "ч", "sh" to "ш", "ye" to "е"
    )

    private val toCyrillic = mapOf(
        'a' to "а", 'b' to "б", 'c' to "к", 'd' to "д", 'e' to "е", 'f' to "ф", 'g' to "г", 'h' to "х", 'i' to "и",
        'j' to "й", 'k' to "к", 'l' to "л", 'm' to "м", 'n' to "н", 'o' to "о", 'p' to "п", 'q' to "к", 'r' to "р",
        's' to "с", 't' to "т", 'u' to "у", 'v' to "в", 'w' to "в", 'x' to "кс", 'y' to "ы", 'z' to "з"
    )

    fun hasCyrillic(s: String): Boolean = s.any { it in 'а'..'я' || it in 'А'..'Я' || it == 'ё' || it == 'Ё' }

    /** Определяет направление сам: русский текст становится латиницей, латиница — кириллицей. */
    fun convert(s: String): String = if (hasCyrillic(s)) toLatin(s) else toCyrillic(s)

    private fun shape(piece: String, source: Char, prev: Char?, next: Char?): String {
        if (piece.isEmpty() || !source.isUpperCase()) return piece
        val neighbourUpper = (prev?.isUpperCase() == true) || (next?.isUpperCase() == true)
        return if (neighbourUpper) piece.uppercase() else piece.replaceFirstChar { it.uppercaseChar() }
    }

    fun toLatin(s: String): String = buildString {
        for (i in s.indices) {
            val c = s[i]
            val piece = toLatin[c.lowercaseChar()]
            if (piece == null) append(c) else append(shape(piece, c, s.getOrNull(i - 1), s.getOrNull(i + 1)))
        }
    }

    fun toCyrillic(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val rest = s.substring(i).lowercase()
            val pair = digraphs.firstOrNull { rest.startsWith(it.first) }
            if (pair != null) {
                append(shape(pair.second, s[i], s.getOrNull(i - 1), s.getOrNull(i + pair.first.length)))
                i += pair.first.length
                continue
            }
            val c = s[i]
            val piece = toCyrillic[c.lowercaseChar()]
            if (piece == null) append(c) else append(shape(piece, c, s.getOrNull(i - 1), s.getOrNull(i + 1)))
            i++
        }
    }
}

/** Исправление случайного Caps Lock: «пРИВЕТ» → «Привет». */
object CaseFix {
    /** [minUpper] — сколько заглавных должно идти после первой строчной, чтобы слово считалось ошибочным. */
    fun fixWord(word: String, minUpper: Int = 2): String {
        val first = word.indexOfFirst { it.isLetter() }
        if (first < 0 || !word[first].isLowerCase()) return word
        val rest = word.substring(first + 1).filter { it.isLetter() }
        if (rest.length < minUpper || !rest.all { it.isUpperCase() }) return word
        return word.substring(0, first) + word[first].uppercaseChar() + word.substring(first + 1).lowercase()
    }

    /** Применяет исправление к каждому слову текста. */
    fun fixText(text: String, minUpper: Int = 2): String {
        val out = StringBuilder()
        var start = 0
        fun isWordChar(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '-'
        var i = 0
        while (i <= text.length) {
            if (i == text.length || !isWordChar(text[i])) {
                if (i > start) out.append(fixWord(text.substring(start, i), minUpper))
                if (i < text.length) out.append(text[i])
                start = i + 1
            }
            i++
        }
        return out.toString()
    }
}
