package com.nexkey.keyboard.core

/** Минимальный доступ к полю ввода; в тестах подменяется. */
interface Editor {
    fun textBefore(n: Int): String
    fun commit(text: String)
    fun deleteBefore(chars: Int)
}

data class TypingRules(
    val correctionLevel: Int = 0,
    val doubleSpacePeriod: Boolean = false,
    val autoCap: Boolean = false,
    val fixLayout: Boolean = true,
    val fixCaps: Boolean = true
)

class Typing(private val editor: Editor) {
    var rules = TypingRules()
    var suggester: Suggester? = null
    private var undo: Pair<String, String>? = null
    private var lastWasSpace = false

    /** Вызывается после слова, не найденного в словарях. */
    var onUnknownWord: (String) -> Unit = {}

    fun currentWord(): String = wordAtEnd(editor.textBefore(48))

    fun type(text: String) {
        undo = null
        val separator = text.length == 1 && text[0] in SEPARATORS
        if (text == " " && rules.doubleSpacePeriod && lastWasSpace) {
            val b = editor.textBefore(2)
            if (b.length == 2 && b[1] == ' ' && b[0].isLetterOrDigit()) {
                editor.deleteBefore(1)
                editor.commit(". ")
                lastWasSpace = false
                return
            }
        }
        lastWasSpace = text == " "
        if (separator) finishWord(text) else editor.commit(text)
    }

    private fun finishWord(separator: String) {
        val before = editor.textBefore(64)
        val word = wordAtEnd(before)
        val s = suggester
        // Случайный Caps Lock: «пРИВЕТ» → «Привет» (нужно минимум три заглавные подряд, чтобы не трогать iOS, mRNA и т. п.).
        if (rules.fixCaps && word.length >= 4 && !word.any { it.isDigit() } && before.dropLast(word.length).lastOrNull().let { it == null || it !in "@./\\_:#" }) {
            val capsFixed = CaseFix.fixWord(word, 3)
            if (capsFixed != word) {
                editor.deleteBefore(word.length)
                editor.commit(capsFixed + separator)
                undo = (capsFixed + separator) to (word + separator)
                return
            }
        }
        // Части адресов и почты (после . @ /) не исправляются.
        val glued = word.isNotEmpty() && before.dropLast(word.length).lastOrNull().let { it != null && it in "@./\\_:#" }
        if (s != null && word.isNotEmpty() && !glued) {
            val fixed = s.correct(word, rules.correctionLevel, isSentenceStart(before.dropLast(word.length)), rules.fixLayout)
            if (fixed != null && fixed != word) {
                editor.deleteBefore(word.length)
                editor.commit(fixed + separator)
                undo = (fixed + separator) to (word + separator)
                return
            }
            if (!s.isKnown(word)) onUnknownWord(word)
        }
        editor.commit(separator)
    }

    /** Если только что сработала автокоррекция, возвращает исходное слово. */
    fun undoCorrection(): Boolean {
        val (fixed, original) = undo ?: return false
        undo = null
        if (!editor.textBefore(fixed.length).endsWith(fixed)) return false
        editor.deleteBefore(fixed.length)
        editor.commit(original)
        onUnknownWord(original.dropLast(1))
        return true
    }

    fun accept(suggestion: String) {
        val word = currentWord()
        if (word.isNotEmpty()) editor.deleteBefore(word.length)
        editor.commit("$suggestion ")
        undo = null
        lastWasSpace = true
    }

    fun reset() {
        undo = null
        lastWasSpace = false
    }

    fun wantsCapital(): Boolean = rules.autoCap && isSentenceStart(editor.textBefore(8))

    companion object {
        const val SEPARATORS = " .,!?;:)\n"

        fun wordAtEnd(s: String): String {
            var i = s.length
            while (i > 0 && (s[i - 1].isLetterOrDigit() || s[i - 1] == '\'' || s[i - 1] == '-')) i--
            return s.substring(i).trimStart('\'', '-')
        }

        fun isSentenceStart(before: String): Boolean {
            if (before.isEmpty() || before.last() == '\n') return true
            if (!before.last().isWhitespace()) return false
            val t = before.trimEnd()
            return t.isEmpty() || t.last() in ".!?…"
        }
    }
}
