package com.nexkey.keyboard.core

import java.time.LocalDateTime

/** Переменные в шаблонах: {дата}, {время}, {день}, {год}, {дата_текстом}, {буфер}. */
object TemplateVars {
    val NAMES = listOf("{дата}", "{время}", "{день}", "{год}", "{дата_текстом}", "{буфер}")

    private val days = arrayOf("понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье")
    private val months = arrayOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа",
        "сентября", "октября", "ноября", "декабря")
    private val pattern = Regex("\\{[^{}]{1,20}\\}")

    fun has(text: String): Boolean = pattern.containsMatchIn(text)

    private fun two(n: Int) = n.toString().padStart(2, '0')

    /** Неизвестные переменные остаются как есть. [clipboard] подставляется в {буфер}, пустой — если читать буфер нельзя. */
    fun expand(text: String, now: LocalDateTime, clipboard: String = ""): String =
        pattern.replace(text) { m ->
            when (m.value) {
                "{дата}" -> "${two(now.dayOfMonth)}.${two(now.monthValue)}.${now.year}"
                "{время}" -> "${two(now.hour)}:${two(now.minute)}"
                "{день}" -> days[now.dayOfWeek.value - 1]
                "{год}" -> now.year.toString()
                "{дата_текстом}" -> "${now.dayOfMonth} ${months[now.monthValue - 1]} ${now.year}"
                "{буфер}" -> clipboard.take(500)
                else -> m.value
            }
        }
}

/** Расписание дневной и ночной темы. */
object ThemeSchedule {
    /** Ночь с [fromHour] до [toHour] (может переходить через полночь). Если часы равны, ночи нет. */
    fun isNight(minuteOfDay: Int, fromHour: Int, toHour: Int): Boolean {
        val hour = (minuteOfDay / 60).coerceIn(0, 23)
        return when {
            fromHour == toHour -> false
            fromHour < toHour -> hour in fromHour until toHour
            else -> hour >= fromHour || hour < toHour
        }
    }

    /** "off", "time" или "system": какую тему выбрать; null, если расписание выключено. */
    fun pick(mode: String, minuteOfDay: Int, fromHour: Int, toHour: Int, systemDark: Boolean): Boolean? = when (mode) {
        "time" -> isNight(minuteOfDay, fromHour, toHour)
        "system" -> systemDark
        else -> null
    }
}
