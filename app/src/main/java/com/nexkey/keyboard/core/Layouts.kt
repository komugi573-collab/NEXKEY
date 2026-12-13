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

    private fun bottom(field: FieldKind, page: Page, multiLang: Boolean, lang: String, emoji: Boolean): List<Key> {
        val switch = if (page == Page.LETTERS) Key(KeyKind.SYMBOLS, "?123", weight = 1.4f)
        else Key(KeyKind.LETTERS, if (lang == "ru") "АБВ" else "ABC", weight = 1.4f)
        val left = when (field) {
            FieldKind.EMAIL -> ch("@", "_ - +")
            FieldKind.URL -> ch("/", ": - _ ?")
            else -> ch(",", "; : « » \"")
        }
        val dot = if (field == FieldKind.EMAIL || field == FieldKind.URL) ch(".", ".ru .com .рф .org .net")
        else ch(".", "! ? … - — ' ( )")
        val keys = mutableListOf(switch, left)
        val withEmoji = emoji && field == FieldKind.TEXT
        if (withEmoji) keys += Key(KeyKind.EMOJI, "🙂")
        if (multiLang) keys += Key(KeyKind.LANG, "🌐")
        val space = 4.8f - (if (multiLang) 1f else 0f) - (if (withEmoji) 1f else 0f)
        keys += Key(KeyKind.SPACE, if (lang == "ru") "Русский" else "English", weight = space)
        keys += dot
        keys += Key(KeyKind.ENTER, "⏎", weight = 1.6f)
        return keys
    }

    fun build(page: Page, lang: String, field: FieldKind, numberRow: Boolean, multiLang: Boolean, emoji: Boolean = true): List<List<Key>> = when (page) {
        Page.LETTERS -> buildList {
            if (numberRow) add(digits)
            val hint = if (numberRow) emptyMap() else
                (if (lang == "ru") "йцукенгшщз" else "qwertyuiop").mapIndexed { i, c -> c.toString() to ((i + 1) % 10).toString() }.toMap()
            if (lang == "ru") {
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
            add(bottom(field, page, multiLang, lang, emoji))
        }
        Page.SYMBOLS -> listOf(
            digits,
            row("@#₽_&-+()/", mapOf("₽" to "$ € £ ¥ ₴ ₸", "-" to "– — −", "+" to "±", "(" to "[ { <", ")" to "] } >")),
            listOf(Key(KeyKind.SYMBOLS2, "=\\<", weight = 1.5f)) + row("*\"':;!?", mapOf("!" to "¡", "?" to "¿", "\"" to "« » „ “ ”")) + del(1.5f),
            bottom(field, page, false, lang, emoji))
        Page.SYMBOLS2 -> listOf(
            row("~`|•√π÷×§∆", mapOf("•" to "· ● ○")),
            row("£¢€¥^°={}\\", mapOf("=" to "≠ ≈ ≤ ≥")),
            listOf(Key(KeyKind.SYMBOLS, "?123", weight = 1.5f)) + row("%©®™✓[]") + del(1.5f),
            bottom(field, page, false, lang, emoji))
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
