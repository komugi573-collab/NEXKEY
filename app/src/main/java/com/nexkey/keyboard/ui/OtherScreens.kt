package com.nexkey.keyboard.ui

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.LinearLayout
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Lines
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.ime.Feedback
import kotlinx.coroutines.launch

private var previewFeedback: Feedback? = null

fun MainActivity.soundsScreen(): View = screen("Звуки и вибрация") {
    optionViews(S.soundOptions).forEach { add(it, margin = 2) }
    add(label("Предпрослушивание", 13f, Ui.MUTED))
    val feedback = previewFeedback ?: Feedback(applicationContext).also { previewFeedback = it }
    val line = row()
    listOf("Буква" to KeyKind.CHAR, "Пробел" to KeyKind.SPACE, "Enter" to KeyKind.ENTER, "Удаление" to KeyKind.DELETE).forEach { (name, kind) ->
        line.add(chip(name) { feedback.key(kind, nexkey.settings.current) }, 0, dp(48), 1f, 2)
    }
    add(line)
    add(label("Сразу после выбора набора первый звук может не прозвучать, пока он загружается. " +
        "Сила вибрации зависит от возможностей устройства.", 13f, Ui.MUTED))
}

fun MainActivity.languagesScreen(): View = screen("Языки и жесты") {
    optionViews(S.languageOptions).forEach { add(it, margin = 2) }
    add(label("Если выключить обе раскладки, останется русская. Раскладки цифр, телефона, почты и адресов " +
        "включаются сами по типу поля. Свайп по пробелу выполняет только одно действие — выберите его выше.", 13f, Ui.MUTED))
    add(chip("Системный выбор клавиатуры") {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }, margin = 4)
}

fun MainActivity.smartScreen(): View = screen("Умный ввод") {
    optionViews(S.smartOptions).forEach { add(it, margin = 2) }
    add(label("Словари работают без интернета. Новое слово запоминается после трёх использований " +
        "или кнопкой «＋» над клавиатурой.", 13f, Ui.MUTED))
    add(label("Мой словарь", 18f))
    val words = column()
    fun reload() {
        nexkey.scope.launch {
            val list = nexkey.repository.words()
            words.removeAllViews()
            if (list.isEmpty()) words.add(label("Пока пусто", 14f, Ui.MUTED))
            list.forEach { w ->
                val line = row()
                line.add(label(w.word), 0, Ui.WRAP, 1f)
                line.add(chip("Удалить") {
                    nexkey.scope.launch {
                        nexkey.repository.deleteWord(w.id)
                        reload()
                    }
                }, Ui.WRAP, Ui.WRAP, margin = 2)
                words.add(line)
            }
        }
    }
    val field = input("Новое слово")
    add(field)
    add(chip("Добавить в словарь") {
        val word = field.text.toString().trim()
        if (word.length !in 2..40 || word.any { it.isWhitespace() }) {
            toast("Введите одно слово от 2 до 40 символов")
        } else {
            nexkey.scope.launch {
                nexkey.repository.addWord(word)
                field.setText("")
                reload()
            }
        }
    }, margin = 4)
    add(words)
    reload()
}

private val toolNames = linkedMapOf(
    "settings" to "Настройки", "clipboard" to "Буфер", "emoji" to "Эмодзи", "symbols" to "Символы", "themes" to "Темы",
    "calc" to "Калькулятор", "edit" to "Редактирование", "templates" to "Шаблоны", "size" to "Размер и режимы"
)

fun MainActivity.toolsScreen(): View = screen("Инструменты") {
    val settings = nexkey.settings
    add(label("Верхняя панель: галочка показывает инструмент, ⤒ закрепляет в начале.", 13f, Ui.MUTED))
    val shown = settings.current[S.toolbar].split(',').filter { it in toolNames }
    val order = shown + toolNames.keys.filter { it !in shown }
    fun save(list: List<String>) {
        settings.set(S.toolbar, list.joinToString(","))
        render()
    }
    order.forEach { id ->
        val line = row()
        val box = CheckBox(context).apply {
            text = toolNames.getValue(id)
            setTextColor(Ui.TEXT)
            isChecked = id in shown
            setOnCheckedChangeListener { _, on -> save(if (on) shown + id else shown - id) }
        }
        line.add(box, 0, dp(48), 1f)
        if (id in shown) {
            val index = shown.indexOf(id)
            fun moved(to: Int) = shown.toMutableList().apply { removeAt(index); add(to.coerceIn(0, size), id) }
            line.add(chip("⤒") { save(moved(0)) }.apply { contentDescription = "Закрепить в начале" }, dp(44), dp(44), margin = 1)
            line.add(chip("↑") { save(moved(index - 1)) }.apply { contentDescription = "Выше" }, dp(44), dp(44), margin = 1)
            line.add(chip("↓") { save(moved(index + 1)) }.apply { contentDescription = "Ниже" }, dp(44), dp(44), margin = 1)
        }
        add(line)
    }

    add(label("Шаблоны и быстрые ответы", 18f))
    val templates = Lines.parse(settings.current[S.templates])
    fun saveTemplates(list: List<String>) {
        settings.set(S.templates, list.joinToString("\n"))
        render()
    }
    fun edit(index: Int) {
        val field = input("Текст шаблона", templates.getOrElse(index) { "" }, lines = 3)
        AlertDialog.Builder(this@toolsScreen).setTitle("Шаблон").setView(field)
            .setPositiveButton("Сохранить") { _, _ ->
                val text = field.text.toString().replace('\n', ' ').trim().take(500)
                val list = templates.toMutableList()
                if (index in list.indices) {
                    if (text.isEmpty()) list.removeAt(index) else list[index] = text
                } else if (text.isNotEmpty()) {
                    list.add(text)
                }
                saveTemplates(list)
            }
            .setNegativeButton("Отмена", null).show()
    }
    templates.forEachIndexed { index, text ->
        val line = row()
        line.add(chip(text) { edit(index) }, 0, Ui.WRAP, 1f, 2)
        line.add(chip("✕") { saveTemplates(templates.filterIndexed { i, _ -> i != index }) }.apply { contentDescription = "Удалить шаблон" }, dp(44), dp(44), margin = 2)
        add(line)
    }
    add(chip("＋ Добавить шаблон") { edit(-1) }, margin = 4)
}

fun MainActivity.settingsScreen(): View {
    val preview = PreviewKeyboard(this)
    val controls = column(4)
    val sizes = listOf(S.height, S.kbWidth, S.fontSize, S.keyGap, S.fontBold)
    controls.add(label("Размер клавиатуры и шрифта", 18f))
    optionViews(sizes).forEach { controls.add(it, margin = 2) }
    controls.add(chip("Сбросить размеры") {
        nexkey.settings.reset(sizes)
        render()
    }, margin = 3)
    controls.add(label("Режимы", 18f))
    optionViews(listOf(S.mode, S.gameMode, S.powerSave, S.incognito, S.mascotMotion)).forEach { controls.add(it, margin = 2) }
    controls.add(label("«Приподнятый узкий» заменяет плавающий режим: свободно перемещать окно клавиатуры по экрану это приложение не умеет.", 13f, Ui.MUTED))
    controls.add(chip("Нижняя строка: состав и порядок клавиш") { navigate("bottom") }, margin = 4)
    controls.add(chip("Повторить знакомство") { startActivity(Intent(this@settingsScreen, OnboardingActivity::class.java)) }, margin = 4)
    controls.add(chip("Сбросить все настройки") {
        confirm("Вернуть настройки по умолчанию? Буфер, словарь и темы останутся.") {
            nexkey.settings.reset(S.effectOptions + S.lookOptions + S.soundOptions + S.languageOptions + S.smartOptions + S.clipOptions +
                listOf(S.theme, S.mode, S.gameMode, S.powerSave, S.incognito, S.mascotMotion, S.toolbar, S.bottomRow) + S.scheduleOptions)
            render()
        }
    }, margin = 4)
    return previewScreen("Настройки", preview, controls)
}

private fun LinearLayout.paragraph(title: String, text: String) {
    add(context.card(context.label(title, 16f), context.label(text, 13f, Ui.MUTED)), margin = 4)
}

fun MainActivity.privacyScreen(): View = screen("Конфиденциальность") {
    paragraph("Без интернета", "Приложение не запрашивает разрешение INTERNET, в нём нет рекламы и аналитики. Единственное разрешение — вибрация.")
    paragraph("Что не сохраняется", "Нажатия клавиш не записываются. В парольных полях, полях с запретом обучения и в режиме инкогнито " +
        "отключены словарь, подсказки, история буфера и список недавних символов.")
    paragraph("Что хранится", "Только на устройстве: настройки и шаблоны, свои темы и фон, недавние эмодзи и символы. " +
        "Буфер и личный словарь зашифрованы ключом из Android Keystore. Резервное копирование и перенос данных отключены.")
    paragraph("Ограничения", "Если приложение не пометило поле как парольное или скопированный текст как конфиденциальный, " +
        "клавиатура не может это угадать. Настройки и шаблоны не шифруются отдельно — не храните в шаблонах пароли. " +
        "Файл темы, который вы экспортируете сами, не шифруется.")
    add(chip("Удалить все мои данные") {
        confirm("Удалить буфер, словарь, темы, фон, настройки и ключ шифрования? Отменить это нельзя.") {
            nexkey.scope.launch {
                nexkey.repository.wipe()
                nexkey.settings.wipe()
                getSharedPreferences("nexkey_state", Context.MODE_PRIVATE).edit().clear().apply()
                cacheDir.deleteRecursively()
                toast("Все данные удалены")
                render()
            }
        }
    }, margin = 4)
}

fun MainActivity.aboutScreen(): View = screen("О приложении") {
    val version = packageManager.getPackageInfo(packageName, 0).versionName
    paragraph("NEXKEY $version", "Офлайн-клавиатура для Android 8.0 и новее.")
    paragraph("Словари", "Частотные списки русского и английского языков из проекта wordfreq (Robyn Speer), данные по лицензии CC BY-SA 4.0.")
    paragraph("Эмодзи", "Список и названия: Unicode Emoji и Unicode CLDR, лицензия Unicode License.")
    paragraph("Звуки и графика", "Звуки синтезируются на устройстве, значки и маскот нарисованы для NEXKEY.")
    paragraph("Ограничения Android", "Клавиатура не размывает содержимое чужих приложений: «стекло» — это имитация поверх собственного фона. " +
        "Часть полей (игры, терминалы, некоторые мессенджеры) может не поддерживать выделение, отмену и перемещение курсора.")
}
