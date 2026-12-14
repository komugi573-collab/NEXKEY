package com.nexkey.keyboard.ui

import android.view.View
import android.widget.LinearLayout
import com.nexkey.keyboard.core.FxPresets
import com.nexkey.keyboard.core.Layouts
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Str
import com.nexkey.keyboard.core.Theme
import com.nexkey.keyboard.data.ThemeAuto

private fun MainActivity.allThemes(): List<Theme> = nexkey.repository.customThemes + Theme.presets

private fun MainActivity.themeName(id: String): String = allThemes().firstOrNull { it.id == id }?.name ?: id

/** Дневная и ночная темы, время и плавная смена. */
fun MainActivity.scheduleScreen(): View = screen("Тема по времени") {
    optionViews(listOf(S.scheduleMode)).forEach { add(it, margin = 2) }
    fun picker(title: String, opt: Str) {
        val view = chip("$title: ${themeName(nexkey.settings.current[opt])}") {}
        view.setOnClickListener {
            val themes = allThemes()
            chooser(title, themes.map { it.name }, themes.indexOfFirst { it.id == nexkey.settings.current[opt] }) {
                nexkey.settings.set(opt, themes[it].id)
                view.text = "$title: ${themes[it].name}"
            }
        }
        add(view, margin = 2)
    }
    picker("Дневная тема", S.dayTheme)
    picker("Ночная тема", S.nightTheme)
    optionViews(listOf(S.nightFrom, S.nightTo, S.themeFade)).forEach { add(it, margin = 2) }
    add(chip("Применить сейчас") {
        if (!ThemeAuto.sync(nexkey.settings, this@scheduleScreen)) toast("Тема уже подходит или расписание выключено")
        render()
    }, margin = 4)
    add(label("Клавиатура проверяет время при открытии и раз в минуту, пока она на экране. " +
        "Пока расписание включено, тема, выбранная вручную, сменится при следующей проверке. " +
        "Режим «как тёмная тема системы» следует за настройкой телефона.", 13f, Ui.MUTED))
}

private const val BOTTOM_LIMIT = 6

/** Состав и порядок клавиш нижней строки. */
fun MainActivity.bottomRowScreen(): View = screen("Нижняя строка") {
    val keys = Layouts.parseBottom(nexkey.settings.current[S.bottomRow])
    val names = Layouts.BOTTOM_KEYS.toMap()
    fun save(list: List<String>) {
        nexkey.settings.set(S.bottomRow, list.joinToString(","))
        render()
    }
    add(label("Слева всегда «?123», справа — «Ввод». Здесь настраивается середина.", 13f, Ui.MUTED))
    keys.forEachIndexed { i, key ->
        val line = row()
        line.add(label("${i + 1}. ${names[key] ?: key}", 16f), 0, Ui.WRAP, 1f)
        if (i > 0) line.add(chip("↑") { save(keys.toMutableList().apply { add(i - 1, removeAt(i)) }) }, Ui.WRAP, Ui.WRAP, margin = 2)
        if (i < keys.lastIndex) line.add(chip("↓") { save(keys.toMutableList().apply { add(i + 1, removeAt(i)) }) }, Ui.WRAP, Ui.WRAP, margin = 2)
        if (key != "space") line.add(chip("Убрать") { save(keys - key) }, Ui.WRAP, Ui.WRAP, margin = 2)
        add(line, margin = 2)
    }
    val rest = Layouts.BOTTOM_KEYS.filter { it.first !in keys }
    if (rest.isNotEmpty()) {
        add(label("Добавить", 18f), margin = 4)
        rest.forEach { (key, title) ->
            add(chip("＋ $title") {
                if (keys.size >= BOTTOM_LIMIT) toast("Больше $BOTTOM_LIMIT клавиш не поместится: пробел станет слишком узким")
                else save(keys + key)
            }, margin = 2)
        }
    }
    add(chip("Вернуть по умолчанию") { save(Layouts.BOTTOM_DEFAULT.split(',')) }, margin = 6)
    add(label("Клавиша языка видна, только если включено больше одного языка. В полях почты и адресов слева стоят @ и /, " +
        "а в числовых полях нижняя строка своя.", 13f, Ui.MUTED))
}

/** Свои наборы настроек эффектов: сохранить, применить и привязать к теме. */
fun MainActivity.presetsScreen(): View = screen("Наборы эффектов") {
    val settings = nexkey.settings
    add(label("Набор запоминает все настройки эффектов: какой эффект на буквах, пробеле и т. д., цвет и яркость. " +
        "Набор можно привязать к теме, и он включится вместе с ней.", 13f, Ui.MUTED))
    val name = input("Название набора")
    add(name, margin = 4)
    add(chip("Сохранить текущие эффекты", true) {
        val title = name.text.toString().filter { !it.isISOControl() }.trim().take(FxPresets.MAX_NAME)
        if (title.isEmpty()) {
            toast("Введите название")
        } else {
            val list = FxPresets.with(FxPresets.parse(settings.current[S.fxPresets]), FxPresets.Preset(title, FxPresets.capture(settings.current, S.effectOptions)))
            settings.set(S.fxPresets, FxPresets.toJson(list))
            render()
        }
    }, margin = 4)

    val presets = FxPresets.parse(settings.current[S.fxPresets])
    val bindings = FxPresets.parseBindings(settings.current[S.fxBindings])
    if (presets.isEmpty()) add(label("Своих наборов пока нет.", 14f, Ui.MUTED), margin = 4)
    presets.forEach { preset ->
        val boundTo = bindings.filterValues { it == preset.name }.keys.map { themeName(it) }
        val box = column(10)
        box.add(label(preset.name, 16f))
        if (boundTo.isNotEmpty()) box.add(label("Тема: " + boundTo.joinToString(", "), 12f, Ui.MUTED), margin = 2)
        val line = row()
        line.add(chip("Применить") { settings.apply(S.effectOptions, preset.values); toast("Эффекты применены") }, 0, Ui.WRAP, 1f, 2)
        line.add(chip("К теме") {
            val themes = allThemes()
            chooser("Включать с темой", themes.map { it.name }, -1) { i ->
                settings.set(S.fxBindings, FxPresets.bindingsJson(bindings + (themes[i].id to preset.name)))
                render()
            }
        }, 0, Ui.WRAP, 1f, 2)
        line.add(chip("Удалить") {
            confirm("Удалить набор «${preset.name}»?") {
                settings.set(S.fxPresets, FxPresets.toJson(presets - preset))
                settings.set(S.fxBindings, FxPresets.bindingsJson(bindings.filterValues { it != preset.name }))
                render()
            }
        }, 0, Ui.WRAP, 1f, 2)
        box.add(line, margin = 2)
        add(card(box), margin = 3)
    }
    if (bindings.isNotEmpty()) {
        add(label("Привязки к темам", 18f), margin = 4)
        bindings.forEach { (themeId, presetName) ->
            val line = row()
            line.add(label("${themeName(themeId)} → $presetName", 14f), 0, Ui.WRAP, 1f)
            line.add(chip("Отвязать") {
                settings.set(S.fxBindings, FxPresets.bindingsJson(bindings - themeId))
                render()
            }, Ui.WRAP, Ui.WRAP, margin = 2)
            add(line, margin = 2)
        }
    }
}
