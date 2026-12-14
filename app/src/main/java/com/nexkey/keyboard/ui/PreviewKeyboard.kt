package com.nexkey.keyboard.ui

import android.app.Activity
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.nexkey.keyboard.core.languages
import com.nexkey.keyboard.core.Languages
import com.nexkey.keyboard.core.Editor
import com.nexkey.keyboard.core.EmojiCatalog
import com.nexkey.keyboard.core.EmojiItem
import com.nexkey.keyboard.core.FieldKind
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Layouts
import com.nexkey.keyboard.core.Page
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Suggester
import com.nexkey.keyboard.core.Theme
import com.nexkey.keyboard.core.Typing
import com.nexkey.keyboard.core.TypingRules
import com.nexkey.keyboard.ime.Backgrounds
import com.nexkey.keyboard.ime.Feedback
import com.nexkey.keyboard.ime.KeyboardListener
import com.nexkey.keyboard.ime.KeyboardView
import com.nexkey.keyboard.ime.ShiftState
import kotlinx.coroutines.launch

/** Тестовая клавиатура внутри приложения: работает и до включения системной. Набранное никуда не сохраняется. */
class PreviewKeyboard(
    private val activity: Activity,
    private var themeOverride: Theme? = null,
    private val onPress: () -> Unit = {}
) : LinearLayout(activity), KeyboardListener {
    private val app = activity.nexkey
    private val prefs get() = app.settings.current
    private val feedback = Feedback(activity)
    private val keyboard = KeyboardView(activity, feedback)
    private val buffer = StringBuilder()
    private val output: TextView = activity.label("", 17f)
    private val strip = activity.row()
    private val picker = LinearLayout(activity)
    private var page = Page.LETTERS
    private var lang = prefs[S.lang]
    private val observer: () -> Unit = { apply() }
    private val typing = Typing(object : Editor {
        override fun textBefore(n: Int) = buffer.takeLast(n).toString()
        override fun commit(text: String) { buffer.append(text) }
        override fun deleteBefore(chars: Int) { buffer.setLength((buffer.length - chars).coerceAtLeast(0)) }
    })

    init {
        orientation = VERTICAL
        clipChildren = false
        output.hint = "Наберите что-нибудь для проверки"
        output.setHintTextColor(Ui.MUTED)
        output.maxLines = 3
        output.ellipsize = TextUtils.TruncateAt.START
        output.background = Ui.shape(activity, Ui.CARD, 12)
        output.minHeight = activity.dp(56)
        add(output, margin = 4)
        add(strip, Ui.MATCH, activity.dp(40))
        keyboard.listener = this
        add(keyboard)
        picker.orientation = VERTICAL
        picker.visibility = View.GONE
        add(picker)
    }

    private var emojiList: List<EmojiItem>? = null
    private var emojiGroup = "faces"

    /** Выбор эмодзи в тестовой клавиатуре. Набранное никуда не сохраняется. */
    private fun openPicker() {
        val items = emojiList ?: run {
            val paint = android.graphics.Paint()
            EmojiCatalog.parse(activity.assets.open("emoji.tsv").bufferedReader().use { it.readLines() })
                .filter { paint.hasGlyph(it.emoji) }.also { emojiList = it }
        }
        val shown = items.filter { it.group == emojiGroup }.map { it.emoji }
        picker.removeAllViews()
        picker.layoutParams = LayoutParams(Ui.MATCH, keyboard.desiredHeight())
        val grid = GridView(activity).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = activity.dp(44)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            adapter = object : BaseAdapter() {
                override fun getCount() = shown.size
                override fun getItem(position: Int) = shown[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    (convertView as? android.widget.TextView ?: android.widget.TextView(activity).apply {
                        gravity = android.view.Gravity.CENTER
                        minHeight = activity.dp(44)
                        textSize = 26f
                    }).also { it.text = shown[position] }
            }
            setOnItemClickListener { _, _, position, _ -> onChar(shown[position]) }
        }
        picker.add(grid, Ui.MATCH, 0, 1f)
        val bar = activity.row()
        bar.add(activity.chip("АБВ", true) { closePicker() }, Ui.WRAP, activity.dp(42), margin = 2)
        val tabs = activity.row()
        EmojiCatalog.groups.forEach { (id, icon) ->
            tabs.add(activity.chip(icon, id == emojiGroup) { emojiGroup = id; openPicker() }, Ui.WRAP, activity.dp(42), margin = 1)
        }
        bar.add(HorizontalScrollView(activity).apply { addView(tabs) }, 0, Ui.WRAP, 1f)
        bar.add(activity.chip("⌫") { onDelete() }, Ui.WRAP, activity.dp(42), margin = 2)
        picker.add(bar)
        keyboard.visibility = View.GONE
        picker.visibility = View.VISIBLE
    }

    private fun closePicker() {
        picker.visibility = View.GONE
        keyboard.visibility = View.VISIBLE
    }

    fun preview(theme: Theme) {
        themeOverride = theme
        apply()
    }

    private fun apply() {
        val languages = prefs.languages()
        if (lang !in languages) lang = languages.first()
        keyboard.language = Languages.of(lang)
        val theme = themeOverride ?: app.repository.theme(prefs[S.theme])
        keyboard.configure(prefs, theme, Backgrounds.load(activity, prefs))
        keyboard.setRows(Layouts.build(page, lang, FieldKind.TEXT, prefs[S.numberRow], languages.size > 1, true, prefs[S.bottomRow]))
        typing.rules = TypingRules(prefs[S.correction].toInt(), prefs[S.doubleSpace], prefs[S.autoCap], prefs[S.fixLayout], prefs[S.fixCaps])
        loadDictionary()
        updateShift()
    }

    private fun loadDictionary() {
        val wanted = lang
        app.scope.launch {
            val dictionary = app.repository.dictionary(wanted)
            val other = app.repository.dictionary(if (wanted == "en") "ru" else "en")
            if (wanted == lang) typing.suggester = Suggester(dictionary, other) { app.repository.userWords }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        app.settings.observe(observer)
        apply()
    }

    override fun onDetachedFromWindow() {
        app.settings.remove(observer)
        feedback.release()
        super.onDetachedFromWindow()
    }

    private fun updateShift() {
        if (keyboard.shift != ShiftState.LOCK) {
            keyboard.shift = if (page == Page.LETTERS && typing.wantsCapital()) ShiftState.ON else ShiftState.OFF
        }
    }

    private fun show() {
        output.text = buffer
        strip.removeAllViews()
        if (!prefs[S.suggestions]) return
        typing.suggester?.suggest(typing.currentWord())?.forEach { word ->
            strip.add(activity.chip(word) { typing.accept(word); show(); updateShift() }, 0, Ui.MATCH, 1f, 2)
        }
    }

    override fun onChar(text: String) {
        if (buffer.length > 2000) buffer.delete(0, 1000)
        typing.type(text)
        if (keyboard.shift == ShiftState.ON) keyboard.shift = ShiftState.OFF
        updateShift()
        show()
        onPress()
    }

    override fun onKey(kind: KeyKind) {
        when (kind) {
            KeyKind.SHIFT -> keyboard.shift = when (keyboard.shift) {
                ShiftState.OFF -> ShiftState.ON
                ShiftState.ON -> ShiftState.LOCK
                ShiftState.LOCK -> ShiftState.OFF
            }
            KeyKind.SPACE -> onChar(" ")
            KeyKind.ENTER -> onChar("\n")
            KeyKind.SYMBOLS -> { page = Page.SYMBOLS; apply() }
            KeyKind.SYMBOLS2 -> { page = Page.SYMBOLS2; apply() }
            KeyKind.LETTERS -> { page = Page.LETTERS; apply() }
            KeyKind.LANG -> onSwitchLanguage()
            KeyKind.EMOJI -> openPicker()
            else -> Unit
        }
        onPress()
    }

    override fun onDelete() {
        if (!typing.undoCorrection() && buffer.isNotEmpty()) buffer.setLength(buffer.offsetByCodePoints(buffer.length, -1))
        updateShift()
        show()
        onPress()
    }

    override fun onSwitchLanguage() {
        val languages = prefs.languages()
        if (languages.size < 2) return
        lang = languages[(languages.indexOf(lang) + 1) % languages.size]
        apply()
    }
}
