package com.nexkey.keyboard.core

import java.util.Locale

/** Язык ввода. У русского и английского раскладки собраны в Layouts, у остальных — по строкам из этого описания. */
class Language(
    val code: String,
    /** Название на самой клавише пробела. */
    val title: String,
    /** Название в списке настроек. */
    val settingTitle: String,
    val locale: Locale,
    val cyrillic: Boolean,
    /** Три ряда букв; пусто у ru и en. */
    val rows: List<String> = emptyList(),
    /** Дополнительные знаки под долгим нажатием, через пробел. */
    val alts: Map<String, String> = emptyMap(),
    /** Есть ли встроенный словарь для подсказок. */
    val hasDictionary: Boolean = true
) {
    /** Подпись клавиши возврата к буквам. */
    val abc: String get() = if (cyrillic) "АБВ" else "ABC"

    fun upper(s: String): String = s.uppercase(locale)
}

object Languages {
    val all: List<Language> = listOf(
        Language("ru", "Русский", "Русский (ЙЦУКЕН)", Locale("ru"), true),
        Language("en", "English", "English (QWERTY)", Locale.ENGLISH, false),
        Language("uk", "Українська", "Українська", Locale("uk"), true,
            listOf("йцукенгшщзхї", "фівапролджє", "ячсмитьбюґ"), mapOf("ь" to "ʼ '")),
        Language("be", "Беларуская", "Беларуская", Locale("be"), true,
            listOf("йцукенгшўзх'", "фывапролджэ", "ячсмітьбю"), hasDictionary = false),
        Language("kk", "Қазақша", "Қазақша", Locale("kk"), true,
            listOf("йцукенгшщзхъ", "фывапролджэ", "ячсмитьбю"),
            mapOf("а" to "ә", "ы" to "і", "н" to "ң", "г" to "ғ", "у" to "ү ұ", "к" to "қ", "о" to "ө", "х" to "һ"),
            hasDictionary = false),
        Language("de", "Deutsch", "Deutsch (QWERTZ)", Locale.GERMAN, false,
            listOf("qwertzuiopü", "asdfghjklöä", "yxcvbnm"),
            mapOf("s" to "ß", "e" to "é è ê €", "a" to "à â", "o" to "ô", "c" to "ç", "n" to "ñ")),
        Language("tr", "Türkçe", "Türkçe (Q)", Locale("tr"), false,
            listOf("qwertyuıopğü", "asdfghjklşi", "zxcvbnmöç"), mapOf("a" to "â", "u" to "û", "i" to "î", "o" to "ô"))
    )

    fun of(code: String): Language = all.firstOrNull { it.code == code } ?: all[0]

    /** Раскладка для расстояния между клавишами: кириллические языки считаются по ЙЦУКЕН, остальные по QWERTY. */
    fun usesCyrillicRows(code: String): Boolean = of(code).cyrillic
}
