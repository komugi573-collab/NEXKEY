package com.nexkey.keyboard.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ScrollView
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Theme

/** Главное окно приложения: разделы строятся функциями и складываются в стек. */
class MainActivity : Activity() {
    private val stack = ArrayList<String>()
    private var currentScroll: ScrollView? = null
    private val scrollMemory = HashMap<String, Int>()
    private val state get() = getSharedPreferences("nexkey_state", Context.MODE_PRIVATE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Экран восстанавливается и после поворота, и после полного закрытия приложения.
        val saved = savedInstanceState?.getStringArrayList(KEY_STACK)
            ?: state.getString(KEY_STACK, null)?.split('|')?.filter { it.substringBefore(':') in SCREENS }
        stack.addAll(saved?.takeIf { it.isNotEmpty() && it.first() == HOME } ?: arrayListOf(HOME))
        if (savedInstanceState == null) {
            openRequested(intent)
            // Знакомство предлагается один раз; повторить его можно в настройках.
            if (!nexkey.settings.current[S.onboarded] && !state.getBoolean(KEY_OFFERED, false)) {
                state.edit().putBoolean(KEY_OFFERED, true).apply()
                startActivity(Intent(this, OnboardingActivity::class.java))
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openRequested(intent)
        render()
    }

    private fun openRequested(intent: Intent) {
        val screen = intent.getStringExtra(EXTRA_SCREEN) ?: return
        stack.clear()
        stack.add(HOME)
        stack.add(screen)
    }

    override fun onResume() {
        super.onResume()
        com.nexkey.keyboard.data.ThemeAuto.sync(nexkey.settings, this)
        render()
    }

    override fun onPause() {
        super.onPause()
        rememberScroll()
        state.edit().putString(KEY_STACK, stack.joinToString("|")).apply()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_STACK, stack)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Системный выбор клавиатуры не вызывает onResume.
        if (hasFocus && stack.last() == HOME && status != (imeEnabled() to imeSelected())) render()
    }

    private var status: Pair<Boolean, Boolean>? = null

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode == RESULT_OK) handleFile(requestCode, uri)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (stack.size > 1) back() else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    fun navigate(screen: String) {
        rememberScroll()
        stack.add(screen)
        render(animate = true)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
        render(animate = true)
    }

    private var shownId = ""

    private fun rememberScroll() {
        currentScroll?.let { scrollMemory[shownId] = it.scrollY }
    }

    fun render(animate: Boolean = false) {
        val id = stack.last()
        rememberScroll()
        currentScroll = null
        shownId = id
        val argument = id.substringAfter(':', "")
        val view = try { buildScreen(id, argument) } catch (e: Throwable) { errorScreen(e) }
        view.fitsSystemWindows = true
        view.setBackgroundColor(Ui.BG)
        setContentView(view)
        // Прокрутка возвращается туда, где пользователь остановился.
        currentScroll?.let { sv -> sv.post { sv.scrollTo(0, scrollMemory[id] ?: 0) } }
    }

    /** Если экран не удалось построить, вместо пустоты показывается причина (без текста сообщения). */
    private fun errorScreen(e: Throwable): View {
        currentScroll = null
        val box = column(16)
        box.add(label("Не удалось показать экран", 20f))
        box.add(label("Сделайте снимок этого экрана и покажите разработчику.", 13f, Ui.MUTED), margin = 4)
        box.add(label(com.nexkey.keyboard.trace(e), 11f, Ui.MUTED), margin = 4)
        box.add(chip("На главную", true) { stack.clear(); stack.add(HOME); render() }, margin = 6)
        return ScrollView(this).apply { addView(box) }
    }

    private fun buildScreen(id: String, argument: String): View {
        return when (id.substringBefore(':')) {
            "themes" -> themesScreen()
            "theme_preview" -> themePreviewScreen(argument)
            "theme_edit" -> themeEditScreen(argument)
            "look" -> lookScreen()
            "effects" -> effectsScreen()
            "clipboard" -> clipboardScreen()
            "clips" -> clipListScreen()
            "sounds" -> soundsScreen()
            "languages" -> languagesScreen()
            "smart" -> smartScreen()
            "tools" -> toolsScreen()
            "settings" -> settingsScreen()
            "privacy" -> privacyScreen()
            "about" -> aboutScreen()
            "schedule" -> scheduleScreen()
            "bottom" -> bottomRowScreen()
            "presets" -> presetsScreen()
            else -> homeScreen()
        }
    }

    private fun header(title: String): View {
        if (title.isEmpty()) return View(this)
        val box = column()
        val line = row()
        if (stack.size > 1) line.add(chip("‹") { back() }.apply { contentDescription = "Назад" }.pressable(), dp(48), dp(44))
        line.add(label(title, 22f), 0, Ui.WRAP, 1f, 6)
        box.add(line)
        box.add(View(this).apply { background = Ui.gradient(context, Ui.ACCENT, 0x00A855F7, 2, 0, GradientDrawable.Orientation.LEFT_RIGHT) },
            Ui.MATCH, dp(2), margin = 4)
        return box
    }

    fun scroller(content: View): ScrollView {
        val sv = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(content)
        }
        currentScroll = sv
        return sv
    }

    /** Обычный прокручиваемый раздел. */
    fun screen(title: String, build: LinearLayout.() -> Unit): View {
        val body = column(4)
        body.build()
        val root = column(8)
        if (title.isNotEmpty()) root.add(header(title))
        root.add(scroller(body), Ui.MATCH, 0, 1f)
        return root
    }

    /** Раздел с закреплённой верхней частью и списком, который прокручивается сам. */
    fun fixedScreen(title: String, build: LinearLayout.() -> Unit): View {
        val root = column(8)
        if (title.isNotEmpty()) root.add(header(title))
        root.build()
        return root
    }

    /** Тестовая клавиатура и настройки под ней; в альбомной ориентации прокручивается всё вместе. */
    fun previewScreen(title: String, preview: View, controls: View): View =
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            screen(title) {
                add(preview)
                add(controls)
            }
        } else {
            fixedScreen(title) {
                add(preview)
                add(scroller(controls), Ui.MATCH, 0, 1f)
            }
        }

    private class Tile(val icon: String, val title: String, val hint: String, val screen: String, val color: Int)

    private val tiles = listOf(
        Tile("🎨", "Темы", "Коллекция и свои темы", "themes", 0xFFC084FC.toInt()),
        Tile("🌗", "Тема по времени", "День и ночь сами", "schedule", 0xFFFDE047.toInt()),
        Tile("✨", "Эффекты", "16 эффектов нажатия", "effects", 0xFF38BDF8.toInt()),
        Tile("🎛", "Наборы эффектов", "Свои и по темам", "presets", 0xFF2DD4BF.toInt()),
        Tile("🖌", "Вид", "Размеры, фон, шрифт", "look", 0xFFF472B6.toInt()),
        Tile("📋", "Буфер", "История и избранное", "clipboard", 0xFF34D399.toInt()),
        Tile("🔊", "Звуки", "Звук и вибрация", "sounds", 0xFFFBBF24.toInt()),
        Tile("🌐", "Языки", "Раскладки и жесты", "languages", 0xFF60A5FA.toInt()),
        Tile("🧠", "Умный ввод", "Подсказки и словарь", "smart", 0xFFA78BFA.toInt()),
        Tile("🧰", "Инструменты", "Панель и шаблоны", "tools", 0xFFFB923C.toInt()),
        Tile("⚙️", "Настройки", "Размеры, режимы", "settings", 0xFF94A3B8.toInt()),
        Tile("🔒", "Приватность", "Данные и удаление", "privacy", 0xFF4ADE80.toInt()),
    )

    private fun tileView(t: Tile): View {
        val box = column(12)
        box.background = Ui.clickableGradient(this, Ui.mix(t.color, 0xFF171030.toInt(), .78f), 0xFF171030.toInt(), 20, (t.color and 0x00FFFFFF) or 0x55000000)
        val icon = label(t.icon, 22f).apply {
            gravity = Gravity.CENTER
            background = Ui.shape(context, (t.color and 0x00FFFFFF) or 0x33000000, 12)
        }
        box.add(icon, dp(44), dp(44))
        box.add(label(t.title, 16f), margin = 2)
        box.add(label(t.hint, 11f, Ui.MUTED), margin = 2)
        box.isClickable = true
        box.isFocusable = true
        box.contentDescription = "${t.title}. ${t.hint}"
        box.setOnClickListener { navigate(t.screen) }
        box.pressable()
        return box
    }

    private fun homeScreen(): View = screen("") {
        val enabled = imeEnabled()
        val selected = imeSelected()
        status = enabled to selected
        val theme: Theme = nexkey.repository.theme(nexkey.settings.current[S.theme])

        state.getString(KEY_CRASH, null)?.let { crash ->
            add(card(
                label("Последний сбой приложения. Покажите этот текст разработчику.", 12f, Ui.MUTED),
                label(crash.take(700), 10f),
                chip("Скрыть") { state.edit().remove(KEY_CRASH).apply(); render() }
            ), margin = 4)
        }

        // Верхняя карточка окрашена в цвета выбранной темы клавиатуры.
        val hero = column(16)
        hero.background = Ui.gradient(this@MainActivity, theme.bg1 or 0xFF000000.toInt(), Ui.mix(theme.bg2 or 0xFF000000.toInt(), theme.glow, .12f), 26, (theme.glow and 0x00FFFFFF) or 0x88000000.toInt())
        val top = row()
        top.add(MascotView(this@MainActivity, nexkey.settings.current[S.mascotMotion]).apply {
            pose = if (selected) Pose.JOY else if (enabled) Pose.POINT else Pose.HELLO
        }, dp(104), dp(104))
        val words = column(8)
        words.add(label("NEXKEY", 28f))
        words.add(label(when {
            selected -> "Ваша клавиатура · тема ${theme.name}"
            enabled -> "Клавиатура включена, осталось выбрать её"
            else -> "Осталось включить клавиатуру"
        }, 13f, Ui.MUTED))
        top.add(words, 0, Ui.WRAP, 1f)
        hero.add(top)
        if (!enabled) hero.add(chip("Включить в настройках Android", true) { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }.pressable(), margin = 3)
        if (enabled && !selected) hero.add(chip("Выбрать NEXKEY", true) {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }.pressable(), margin = 3)
        if (selected) hero.add(input("Проверьте клавиатуру здесь", lines = 2), margin = 2)
        hero.add(chip("Тестовая клавиатура") { navigate("effects") }.pressable(), margin = 3)
        add(hero, margin = 4)

        tiles.chunked(2).forEachIndexed { rowIndex, pair ->
            val line = row()
            pair.forEachIndexed { i, tile ->
                val view = tileView(tile)
                line.add(view, 0, Ui.WRAP, 1f, 4)
            }
            add(line)
        }
        add(chip("О приложении") { navigate("about") }.pressable(), margin = 6)
    }

    companion object {
        const val EXTRA_SCREEN = "screen"
        private const val HOME = "home"
        private const val KEY_STACK = "stack"
        private const val KEY_CRASH = "crash"
        private const val KEY_OFFERED = "onboardingOffered"
        private val SCREENS = setOf("home", "themes", "theme_preview", "theme_edit", "look", "effects", "clipboard", "clips",
            "sounds", "languages", "smart", "tools", "settings", "privacy", "about", "schedule", "bottom", "presets")
    }
}
