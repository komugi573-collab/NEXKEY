package com.nexkey.keyboard.core

enum class KeyKind { CHAR, SHIFT, DELETE, SPACE, ENTER, SYMBOLS, SYMBOLS2, LETTERS, LANG, EMOJI, SPACER }

data class Key(val kind: KeyKind, val label: String, val alts: List<String> = emptyList(), val weight: Float = 1f)

enum class Page { LETTERS, SYMBOLS, SYMBOLS2, NUMBER, PHONE }

enum class FieldKind { TEXT, EMAIL, URL, NUMBER, PHONE }

object Layouts {
    private fun ch(label: String, alts: String = "", weight: Float = 1f) =
        Key(KeyKind.CHAR, label, if (alts.isEmpty()) emptyList() else alts.split(' '), weight)

    private fun row(chars: String, alts: Map<String, String> = emptyMap()) = chars.map { ch(it.toString(), alts[it.toString()] ?: "") }

    private val digits = row("1234567890", mapOf(
        "1" to "¹ ½ ⅓ ¼", "2" to "² ⅔", "3" to "³ ¾", "4" to "⁴", "5" to "⁵", "6" to "⁶", "7" to "⁷",
        "8" to "⁸", "9" to "⁹", "0" to "⁰ °"))

    private fun shift(w: Float) = Key(KeyKind.SHIFT, "⇧", weight = w)
    private fun del(w: Float) = Key(KeyKind.DELETE, "⌫", weight = w)

    /** Клавиши нижней строки, которые можно включать и переставлять. «Пробел» обязателен. */
    val BOTTOM_KEYS = listOf(
        "comma" to "Запятая", "emoji" to "Эмодзи", "lang" to "Язык", "space" to "Пробел", "period" to "Точка",
        "at" to "@", "slash" to "/", "dash" to "−", "question" to "?"
    )
    const val BOTTOM_DEFAULT = "comma,emoji,lang,space,period"

    /** Разбирает список клавиш: неизвестные и повторы отбрасываются, пробел всегда есть. */
    fun parseBottom(spec: String): List<String> {
        val known = BOTTOM_KEYS.map { it.first }.toSet()
        val list = spec.split(',').map { it.trim() }.filter { it in known }.distinct().toMutableList()
        if ("space" !in list) list.add(list.size.coerceAtMost(2), "space")
        return list
    }

    private fun bottom(field: FieldKind, page: Page, multiLang: Boolean, lang: String, emoji: Boolean, spec: String): List<Key> {
        val language = Languages.of(lang)
        val switch = if (page == Page.LETTERS) Key(KeyKind.SYMBOLS, "?123", weight = 1.4f)
        else Key(KeyKind.LETTERS, language.abc, weight = 1.4f)
        val left = when (field) {
            FieldKind.EMAIL -> ch("@", "_ - +")
            FieldKind.URL -> ch("/", ": - _ ?")
            else -> ch(",", "; : « » \"")
        }
        val dot = if (field == FieldKind.EMAIL || field == FieldKind.URL) ch(".", ".ru .com .рф .org .net")
        else ch(".", "! ? … - — ' ( )")
        val withEmoji = emoji && field == FieldKind.TEXT
        val keys = mutableListOf(switch)
        var others = 0
        for (token in parseBottom(spec)) {
            val key = when (token) {
                "comma" -> left
                "period" -> dot
                "emoji" -> if (withEmoji) Key(KeyKind.EMOJI, "🙂") else null
                "lang" -> if (multiLang) Key(KeyKind.LANG, "🌐") else null
                "at" -> ch("@", "_ - + #")
                "slash" -> ch("/", "\\ | : ;")
                "dash" -> ch("-", "– — _ ~")
                "question" -> ch("?", "! ¿ ¡")
                else -> null
            }
            if (token == "space") {
                keys += Key(KeyKind.SPACE, language.title, weight = 1f)
            } else if (key != null) {
                keys += key
                others++
            }
        }
        val index = keys.indexOfFirst { it.kind == KeyKind.SPACE }
        keys[index] = keys[index].copy(weight = (9.8f - 1.4f - 1.6f - others).coerceAtLeast(1.5f))
        keys += Key(KeyKind.ENTER, "⏎", weight = 1.6f)
        return keys
    }

    /** Ряды букв языков без собственной ветки: три ряда из описания языка, цифровые подсказки на первом ряду. */
    private fun generic(language: Language, numberRow: Boolean): List<List<Key>> {
        val hint = if (numberRow) emptyMap() else
            language.rows[0].take(10).mapIndexed { i, c -> c.toString() to ((i + 1) % 10).toString() }.toMap()
        fun letters(s: String) = s.map { c ->
            val k = c.toString()
            ch(k, listOfNotNull(hint[k], language.alts[k]).joinToString(" "))
        }
        val side = if (language.rows[2].length >= 9) 1.2f else 1.5f
        return listOf(letters(language.rows[0]), letters(language.rows[1]), listOf(shift(side)) + letters(language.rows[2]) + del(side))
    }

    fun build(page: Page, lang: String, field: FieldKind, numberRow: Boolean, multiLang: Boolean, emoji: Boolean = true,
              bottomRow: String = BOTTOM_DEFAULT): List<List<Key>> = when (page) {
        Page.LETTERS -> buildList {
            if (numberRow) add(digits)
            val hint = if (numberRow) emptyMap() else
                (if (lang == "ru") "йцукенгшщз" else "qwertyuiop").mapIndexed { i, c -> c.toString() to ((i + 1) % 10).toString() }.toMap()
            if (lang != "ru" && lang != "en") {
                addAll(generic(Languages.of(lang), numberRow))
            } else if (lang == "ru") {
                add(row("йцукенгшщзх", hint.toMutableMap().apply { put("е", listOfNotNull(this["е"], "ё").joinToString(" ")) }))
                add(row("фывапролджэ", mapOf("ф" to "@", "ы" to "#", "в" to "₽", "а" to "&", "п" to "%", "р" to "-", "о" to "+", "л" to "(", "д" to ")", "ж" to "*", "э" to "\"")))
                add(listOf(shift(1.2f)) + row("ячсмитьбю", mapOf("ь" to "ъ")) + del(1.2f))
            } else {
                add(row("qwertyuiop", hint))
                add(listOf(Key(KeyKind.SPACER, "", weight = .5f)) +
                    row("asdfghjkl", mapOf("a" to "@", "s" to "# $", "d" to "&", "f" to "_", "g" to "-", "h" to "+", "j" to "(", "k" to ")", "l" to "*")) +
                    Key(KeyKind.SPACER, "", weight = .5f))
                add(listOf(shift(1.5f)) + row("zxcvbnm", mapOf("z" to "\"", "x" to "'", "c" to "ç :", "v" to ";", "b" to "!", "n" to "ñ ?", "m" to "…")) + del(1.5f))
            }
            add(bottom(field, page, multiLang, lang, emoji, bottomRow))
        }
        Page.SYMBOLS -> listOf(
            digits,
            row("@#₽_&-+()/", mapOf("₽" to "$ € £ ¥ ₴ ₸", "-" to "– — −", "+" to "±", "(" to "[ { <", ")" to "] } >")),
            listOf(Key(KeyKind.SYMBOLS2, "=\\<", weight = 1.5f)) + row("*\"':;!?", mapOf("!" to "¡", "?" to "¿", "\"" to "« » „ “ ”")) + del(1.5f),
            bottom(field, page, false, lang, emoji, bottomRow))
        Page.SYMBOLS2 -> listOf(
            row("~`|•√π÷×§∆", mapOf("•" to "· ● ○")),
            row("£¢€¥^°={}\\", mapOf("=" to "≠ ≈ ≤ ≥")),
            listOf(Key(KeyKind.SYMBOLS, "?123", weight = 1.5f)) + row("%©®™✓[]") + del(1.5f),
            bottom(field, page, false, lang, emoji, bottomRow))
        Page.NUMBER -> listOf(
            listOf(ch("1"), ch("2"), ch("3"), ch("-", "+ * / =")),
            listOf(ch("4"), ch("5"), ch("6"), ch(".", ",")),
            listOf(ch("7"), ch("8"), ch("9"), del(1f)),
            listOf(Key(KeyKind.LETTERS, "ABC"), ch("0"), Key(KeyKind.SPACE, "␣"), Key(KeyKind.ENTER, "⏎")))
        Page.PHONE -> listOf(
            listOf(ch("1"), ch("2"), ch("3"), ch("-")),
            listOf(ch("4"), ch("5"), ch("6"), ch("(", ")")),
            listOf(ch("7"), ch("8"), ch("9"), del(1f)),
            listOf(ch("*", "# , ;"), ch("0", "+"), ch("#"), Key(KeyKind.ENTER, "⏎")))
    }
}
