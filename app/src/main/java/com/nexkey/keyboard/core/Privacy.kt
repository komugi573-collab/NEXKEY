package com.nexkey.keyboard.core

/** Правила конфиденциальности. Константы повторяют android.text.InputType / EditorInfo. */
object Privacy {
    private const val CLASS_MASK = 0x0000000f
    private const val VARIATION_MASK = 0x00000ff0
    private const val CLASS_TEXT = 1
    private const val CLASS_NUMBER = 2
    private const val CLASS_PHONE = 3
    const val NO_PERSONALIZED_LEARNING = 0x1000000

    fun isPassword(inputType: Int): Boolean {
        val v = inputType and VARIATION_MASK
        return when (inputType and CLASS_MASK) {
            CLASS_TEXT -> v == 0x80 || v == 0x90 || v == 0xe0
            CLASS_NUMBER -> v == 0x10
            else -> false
        }
    }

    /** В таком поле нельзя учить слова и писать историю. */
    fun isPrivate(inputType: Int, imeOptions: Int): Boolean =
        isPassword(inputType) || (imeOptions and NO_PERSONALIZED_LEARNING) != 0

    fun fieldKind(inputType: Int): FieldKind = when (inputType and CLASS_MASK) {
        CLASS_NUMBER, 4 -> FieldKind.NUMBER
        CLASS_PHONE -> FieldKind.PHONE
        CLASS_TEXT -> when (inputType and VARIATION_MASK) {
            0x20, 0xd0 -> FieldKind.EMAIL
            0x10 -> FieldKind.URL
            else -> FieldKind.TEXT
        }
        else -> FieldKind.TEXT
    }

    /** Подсказки и автокоррекция уместны только в обычном тексте. */
    fun allowsSuggestions(inputType: Int, imeOptions: Int): Boolean =
        (inputType and CLASS_MASK) == CLASS_TEXT && !isPrivate(inputType, imeOptions) &&
            fieldKind(inputType) == FieldKind.TEXT && (inputType and 0x00080000) == 0

    /** Похоже на номер банковской карты (алгоритм Луна) или короткий одноразовый код. */
    fun looksSecret(text: String): Boolean {
        val t = text.trim()
        if (t.length in 4..8 && t.all { it.isDigit() }) return true
        if (t.length > 25 || t.any { !it.isDigit() && it != ' ' && it != '-' }) return false
        val d = t.filter { it.isDigit() }
        if (d.length !in 13..19) return false
        var sum = 0
        d.reversed().forEachIndexed { i, ch ->
            var n = ch - '0'
            if (i % 2 == 1) { n *= 2; if (n > 9) n -= 9 }
            sum += n
        }
        return sum % 10 == 0
    }
}
