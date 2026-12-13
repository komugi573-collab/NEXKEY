package com.nexkey.keyboard.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Theme

/** Знакомство с клавиатурой. Системные шаги подтверждает сам пользователь. */
class OnboardingActivity : Activity() {
    private var step = 0
    private var shownEnabled = false
    private var shownSelected = false
    private val settings get() = nexkey.settings

    private val titles = listOf("Привет!", "Ваши данные", "Включаем клавиатуру", "Выбираем NEXKEY", "Языки",
        "Темы", "Эффекты", "Пробуем печатать", "Готово!")
    private val speech = listOf(
        "Я Некси, робот NEXKEY. Покажу, как всё настроить.",
        "У приложения нет доступа в интернет. История буфера выключена, пока вы сами её не включите. Пароли я не запоминаю.",
        "Нажмите кнопку и включите «Клавиатуру NEXKEY». Android покажет предупреждение — это стандартное сообщение для любой клавиатуры.",
        "Теперь выберите NEXKEY в системном окне.",
        "Какие раскладки нужны? Переключать их можно кнопкой с глобусом.",
        "Выберите оформление. Потом его можно изменить или создать своё.",
        "Выберите эффект нажатия и постучите по клавишам.",
        "Попробуйте! Долгое нажатие открывает доп. символы, свайп по пробелу двигает курсор.",
        "Всё готово. Приятной печати!"
    )
    private val poses = listOf(Pose.HELLO, Pose.IDLE, Pose.POINT, Pose.POINT, Pose.IDLE, Pose.IDLE, Pose.TYPE, Pose.TYPE, Pose.JOY)
    private val optional = setOf(1, 4, 5, 6, 7)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        step = savedInstanceState?.getInt(KEY_STEP) ?: 0
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_STEP, step)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && (step == 2 || step == 3) && (shownEnabled != imeEnabled() || shownSelected != imeSelected())) render()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (step > 0) go(step - 1) else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun go(next: Int) {
        step = next.coerceIn(0, titles.lastIndex)
        render()
    }

    private fun render() {
        shownEnabled = imeEnabled()
        shownSelected = imeSelected()
        val root = column(12)
        root.fitsSystemWindows = true
        root.setBackgroundColor(Ui.BG)
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = titles.size
            this.progress = step + 1
            contentDescription = "Шаг ${step + 1} из ${titles.size}"
        }
        root.add(label("Шаг ${step + 1} из ${titles.size}", 12f, Ui.MUTED))
        root.add(progress)
        val body = column()
        val mascot = MascotView(this, settings.current[S.mascotMotion]).apply { pose = poses[step] }
        val preview = step in 5..7
        body.add(mascot, Ui.MATCH, dp(if (preview) 110 else 200))
        body.add(label(titles[step], 22f).apply { gravity = Gravity.CENTER })
        body.add(card(label(speech[step], 15f)), margin = 6)
        content(body, mascot)
        root.add(ScrollView(this).apply { addView(body) }, Ui.MATCH, 0, 1f)

        val ready = when (step) {
            2 -> shownEnabled
            3 -> shownSelected
            else -> true
        }
        val buttons = row()
        if (step > 0) buttons.add(chip("Назад") { go(step - 1) }, 0, dp(48), 1f, 4)
        if (step in optional) buttons.add(chip("Пропустить") { go(step + 1) }, 0, dp(48), 1f, 4)
        val next = chip(if (step == titles.lastIndex) "Начать" else "Далее", true) {
            if (step == titles.lastIndex) finishOnboarding() else go(step + 1)
        }
        next.isEnabled = ready
        next.alpha = if (ready) 1f else .4f
        buttons.add(next, 0, dp(48), 1f, 4)
        root.add(buttons)
        if (!ready) root.add(chip("Выйти и настроить позже") { finish() }, margin = 4)
        setContentView(root)
    }

    private fun finishOnboarding() {
        settings.set(S.onboarded, true)
        // Явно возвращаемся на главный экран приложения, а не полагаемся на стек задач.
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    private fun content(body: LinearLayout, mascot: MascotView) {
        when (step) {
            1 -> body.add(label("• Нет разрешения INTERNET и аналитики\n• Нажатия клавиш не записываются\n" +
                "• Буфер и словарь шифруются ключом Android Keystore\n• Всё можно удалить в разделе «Конфиденциальность»", 14f, Ui.MUTED))
            2 -> {
                body.add(status(shownEnabled, "Клавиатура включена", "Клавиатура пока не включена"))
                body.add(chip("Открыть настройки клавиатур", true) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }, margin = 6)
            }
            3 -> {
                body.add(status(shownSelected, "NEXKEY выбрана", "Сейчас выбрана другая клавиатура"))
                body.add(chip("Выбрать клавиатуру", true) {
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
                }, margin = 6)
            }
            4 -> optionViews(listOf(S.langRu, S.langEn)).forEach { body.add(it) }
            5 -> {
                val preview = PreviewKeyboard(this, onPress = { mascot.react() })
                Theme.presets.chunked(3).forEach { three ->
                    val line = row()
                    three.forEach { t ->
                        line.add(chip(t.name) { settings.set(S.theme, t.id) }, 0, dp(48), 1f, 2)
                    }
                    body.add(line)
                }
                body.add(preview)
            }
            6 -> {
                optionViews(listOf(S.effect)).forEach { body.add(it) }
                body.add(PreviewKeyboard(this, onPress = { mascot.react() }))
            }
            7 -> {
                body.add(PreviewKeyboard(this, onPress = { mascot.react() }))
                if (shownSelected) body.add(input("Поле для настоящей клавиатуры", lines = 2))
                body.add(demoClipboard())
            }
            else -> Unit
        }
    }

    private fun status(ok: Boolean, yes: String, no: String): View =
        label(if (ok) "✓ $yes" else "○ $no", 16f, if (ok) 0xFF4ADE80.toInt() else Ui.MUTED).apply { gravity = Gravity.CENTER }

    /** Учебный пример: ничего не читает и не сохраняет. */
    private fun demoClipboard(): View {
        val box = card(label("Так выглядят буфер и избранное (пример)", 13f, Ui.MUTED))
        listOf("Адрес: ул. Примерная, 1", "https://example.com", "Спасибо, всё получил!").forEach { text ->
            var favorite = false
            val view = chip("☆  $text") {}
            view.setOnClickListener {
                favorite = !favorite
                view.text = (if (favorite) "★  " else "☆  ") + text
            }
            box.add(view, margin = 3)
        }
        return box
    }

    private companion object {
        const val KEY_STEP = "step"
    }
}
