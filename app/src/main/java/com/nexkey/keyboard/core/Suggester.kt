package com.nexkey.keyboard.core

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min

/** Соответствие клавиш ЙЦУКЕН и QWERTY: нужно, чтобы поймать слова, набранные не в той раскладке. */
object LayoutFix {
    private const val EN = "qwertyuiopasdfghjklzxcvbnm"
    private const val RU = "йцукенгшщзфывапролдячсмить"

    /** Латиница → русские буквы той же клавиши; null, если слова нет. */
    fun toRu(word: String): String? {
        val b = StringBuilder(word.length)
        for (c in word) {
            val i = EN.indexOf(c)
            if (i < 0) return null
            b.append(RU[i])
        }
        return b.toString()
    }

    /** Русские буквы → латиница. Буквы х, ъ, ж, э, б, ю, ё лежат на клавишах знаков препинания, их не переводим. */
    fun toEn(word: String): String? {
        val b = StringBuilder(word.length)
        for (c in word) {
            val i = RU.indexOf(c)
            if (i < 0) return null
            b.append(EN[i])
        }
        return b.toString()
    }
}

/**
 * Локальный словарь одного языка. Слова передаются в порядке убывания частоты.
 * Для исправлений используется индекс «слово без одной буквы» (как в SymSpell): он хранится
 * в виде отсортированного массива и занимает порядка двух мегабайт на язык.
 */
class Dictionary(words: List<String>, val lang: String) {
    private val rank = HashMap<String, Int>(words.size * 2)
    private val list: Array<String>
    private val sorted: Array<String>
    private val keys: LongArray

    init {
        val unique = ArrayList<String>(words.size)
        for (w in words) if (w.isNotEmpty() && w !in rank) {
            rank[w] = unique.size
            unique.add(w)
        }
        list = unique.toTypedArray()
        sorted = list.copyOf().also { it.sort() }
        var count = 0
        for (w in list) if (w.length in MIN_LEN..MAX_LEN) count += w.length + 1
        val buffer = LongArray(count)
        var n = 0
        for (id in list.indices) {
            val w = list[id]
            if (w.length !in MIN_LEN..MAX_LEN) continue
            for (skip in -1 until w.length) buffer[n++] = pack(hashWithout(w, skip), id)
        }
        buffer.sort()
        keys = buffer
    }

    private val rows = if (lang == "ru") listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю") else listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val pos = HashMap<Char, Pair<Float, Int>>().also { m ->
        rows.forEachIndexed { r, s -> s.forEachIndexed { i, c -> m[c] = (i + r * .5f) to r } }
    }

    private fun neighbours(a: Char, b: Char): Boolean {
        val p = pos[a] ?: return false
        val q = pos[b] ?: return false
        return abs(p.first - q.first) <= 1.1f && abs(p.second - q.second) <= 1
    }

    fun contains(word: String): Boolean = word.lowercase().let { it in rank || (lang == "ru" && it.replace('ё', 'е') in rank) }

    fun completions(prefix: String, limit: Int): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        var i = sorted.binarySearch(p)
        if (i < 0) i = -i - 1
        val found = ArrayList<String>()
        while (i < sorted.size && sorted[i].startsWith(p)) found.add(sorted[i++])
        found.sortBy { rank.getValue(it) }
        return found.take(limit)
    }

    /** Взвешенное расстояние Дамерау — Левенштейна: соседние клавиши и перестановки дешевле. */
    fun distance(a: String, b: String): Float {
        var prev2 = FloatArray(b.length + 1)
        var prev = FloatArray(b.length + 1) { it.toFloat() }
        for (i in 1..a.length) {
            val cur = FloatArray(b.length + 1)
            cur[0] = i.toFloat()
            for (j in 1..b.length) {
                val x = a[i - 1]
                val y = b[j - 1]
                val sub = when {
                    x == y -> 0f
                    (x == 'е' && y == 'ё') || (x == 'ё' && y == 'е') -> .1f
                    neighbours(x, y) -> .75f
                    else -> 1f
                }
                var best = min(min(prev[j] + 1f, cur[j - 1] + 1f), prev[j - 1] + sub)
                if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y && x != y) best = min(best, prev2[j - 2] + .7f)
                cur[j] = best
            }
            prev2 = prev
            prev = cur
        }
        return prev[b.length]
    }

    /** Слова, у которых после удаления не более одной буквы получается то же, что у запроса. */
    private fun candidates(w: String): Set<Int> {
        val out = HashSet<Int>()
        for (skip in -1 until w.length) {
            val h = hashWithout(w, skip)
            val low = h.toLong() shl 32
            var lo = 0
            var hi = keys.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (keys[mid] < low) lo = mid + 1 else hi = mid
            }
            var taken = 0
            while (lo < keys.size && (keys[lo] shr 32).toInt() == h && taken < MAX_PER_KEY) {
                out.add((keys[lo] and 0xFFFFFFFFL).toInt())
                lo++
                taken++
            }
        }
        return out
    }

    /** Кандидаты на исправление с «ценой» (меньше — лучше): расстояние плюс небольшая поправка на частоту. */
    fun rankedCorrections(word: String, maxDistance: Float, limit: Int): List<Pair<String, Float>> {
        val w = word.lowercase()
        if (w.length !in MIN_LEN..MAX_LEN) return emptyList()
        val scored = ArrayList<Pair<String, Float>>()
        for (id in candidates(w)) {
            val c = list[id]
            if (c == w || abs(c.length - w.length) > 2) continue
            val d = distance(w, c)
            if (d > maxDistance) continue
            // Ошибка в первой букве встречается реже, чем в остальных.
            scored.add(c to d + .15f * ln(id + 2f) + (if (c[0] != w[0]) .5f else 0f))
        }
        scored.sortBy { it.second }
        return scored.take(limit)
    }

    fun corrections(word: String, maxDistance: Float, limit: Int): List<String> =
        rankedCorrections(word, maxDistance, limit).map { it.first }

    private companion object {
        const val MIN_LEN = 3
        const val MAX_LEN = 24
        const val MAX_PER_KEY = 400

        fun pack(hash: Int, id: Int): Long = (hash.toLong() shl 32) or (id.toLong() and 0xFFFFFFFFL)

        /** Хэш строки без символа skip (−1 — без удаления); совпадает с String.hashCode() результата. */
        fun hashWithout(w: String, skip: Int): Int {
            var h = 0
            for (k in w.indices) if (k != skip) h = 31 * h + w[k].code
            return h
        }
    }
}

class Suggester(
    private val dictionary: Dictionary?,
    /** Словарь второго языка: слова из него не считаются ошибками и нужны для исправления раскладки. */
    private val other: Dictionary? = null,
    private val userWords: () -> Set<String>
) {
    private val contractions = mapOf(
        "dont" to "don't", "cant" to "can't", "wont" to "won't", "didnt" to "didn't", "doesnt" to "doesn't",
        "isnt" to "isn't", "wasnt" to "wasn't", "arent" to "aren't", "werent" to "weren't", "couldnt" to "couldn't",
        "wouldnt" to "wouldn't", "shouldnt" to "shouldn't", "havent" to "haven't", "hasnt" to "hasn't",
        "hadnt" to "hadn't", "youre" to "you're", "theyre" to "they're", "thats" to "that's", "theres" to "there's",
        "whats" to "what's", "im" to "I'm", "ive" to "I've", "youve" to "you've", "weve" to "we've", "theyve" to "they've",
        "hes" to "he's", "shes" to "she's", "wouldve" to "would've", "couldve" to "could've", "shouldve" to "should've",
        "i" to "I", "i'm" to "I'm", "i'll" to "I'll", "i've" to "I've", "i'd" to "I'd"
    )

    private fun matchCase(typed: String, word: String): String = when {
        word[0].isUpperCase() && typed.firstOrNull()?.isUpperCase() != true && typed.length > 1 && word.length > 1 && word != "I" && !word.startsWith("I'") -> word
        typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase()
        typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercaseChar() }
        else -> word
    }

    fun isKnown(word: String): Boolean =
        word.lowercase() in userWords() || dictionary?.contains(word) == true || other?.contains(word) == true

    /** Слово, набранное в чужой раскладке (ghbdtn → привет), если перевод есть в словаре. */
    fun layoutFix(typed: String): String? {
        if (typed.length < 3) return null
        val low = typed.lowercase()
        val latin = low.all { it in 'a'..'z' }
        val converted = (if (latin) LayoutFix.toRu(low) else LayoutFix.toEn(low)) ?: return null
        val target = listOfNotNull(dictionary, other).firstOrNull { it.lang == if (latin) "ru" else "en" } ?: return null
        return converted.takeIf { target.contains(it) }
    }

    fun suggest(typed: String): List<String> {
        if (typed.isEmpty()) return emptyList()
        val low = typed.lowercase()
        val out = LinkedHashSet<String>()
        val known = isKnown(typed)
        if (!known) layoutFix(typed)?.let { out += it }
        userWords().filter { it.startsWith(low) && it != low }.sorted().take(2).forEach { out += it }
        dictionary?.let { d ->
            if (!known) out += d.corrections(typed, 1.6f, 3)
            out += d.completions(typed, 4)
        }
        return out.filter { it != low }.take(3).map { matchCase(typed, it) }
    }

    private fun hasRun(word: String, length: Int): Boolean {
        var run = 1
        for (i in 1 until word.length) {
            run = if (word[i] == word[i - 1]) run + 1 else 1
            if (run >= length) return true
        }
        return false
    }

    /** Замена для автокоррекции или null, если слово трогать не нужно. */
    fun correct(typed: String, level: Int, sentenceStart: Boolean, fixLayout: Boolean = true): String? {
        val d = dictionary ?: return null
        if (level <= 0 || typed.isEmpty()) return null
        // Английские сокращения проверяются до словаря: «dont» там тоже есть как слово.
        if (d.lang == "en") contractions[typed.lowercase()]?.let { fixed ->
            if (typed.drop(1).none { it.isUpperCase() } || typed.length == 1) return matchCase(typed, fixed).takeIf { it != typed }
        }
        if (typed.length < 3 || isKnown(typed)) return null
        if (typed.any { !it.isLetter() && it != '\'' && it != '-' }) return null
        // Заглавные внутри слова (аббревиатуры, имена) не исправляются.
        if (typed.drop(1).any { it.isUpperCase() }) return null
        if (typed[0].isUpperCase() && !sentenceStart) return null
        // «ооочень», «дааа» — намеренное растягивание, его не трогаем.
        if (hasRun(typed, 3)) return null
        if (fixLayout) layoutFix(typed)?.let { return matchCase(typed, it) }
        val max = when (level) { 1 -> .75f; 2 -> 1f; else -> if (typed.length >= 5) 2f else 1f }
        val ranked = d.rankedCorrections(typed, max, 2)
        val best = ranked.firstOrNull() ?: return null
        // Если есть почти равноценный вариант, лучше не менять слово, чем ошибиться.
        if (ranked.size > 1 && ranked[1].second - best.second < .35f) return null
        return matchCase(typed, best.first)
    }
}
