package com.nexkey.keyboard.ime

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nexkey.keyboard.NexKeyApp
import com.nexkey.keyboard.R
import com.nexkey.keyboard.core.languages
import com.nexkey.keyboard.core.Languages
import com.nexkey.keyboard.core.Dictionary
import com.nexkey.keyboard.core.Editor
import com.nexkey.keyboard.core.FieldKind
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Layouts
import com.nexkey.keyboard.core.Lines
import com.nexkey.keyboard.core.Page
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.Privacy
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Suggester
import com.nexkey.keyboard.core.Theme
import com.nexkey.keyboard.core.Typing
import com.nexkey.keyboard.core.TypingRules
import com.nexkey.keyboard.ui.MainActivity
import com.nexkey.keyboard.ui.Ui
import com.nexkey.keyboard.ui.add
import com.nexkey.keyboard.ui.chip
import com.nexkey.keyboard.ui.dp
import com.nexkey.keyboard.ui.row
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext

/** Результат поиска или быстрый ответ в верхней строке. */
class Hit(val label: String, val onPick: () -> Unit)

class NexKeyService : InputMethodService(), KeyboardListener {
    val app: NexKeyApp get() = application as NexKeyApp
    val prefs: Prefs get() = app.settings.current
    val scope = MainScope() + CoroutineExceptionHandler { _, e -> android.util.Log.w("NEXKEY", e.javaClass.simpleName) }

    private lateinit var feedback: Feedback
    private var keyboard: KeyboardView? = null
    private var topRow: LinearLayout? = null
    private var panelHolder: FrameLayout? = null
    private var panels: Panels? = null

    private var page = Page.LETTERS
    private var field = FieldKind.TEXT
    private var inputType = 0
    private var imeOptions = 0
    var privateField = false
        private set
    private var panelId: String? = null

    private var query: StringBuilder? = null
    private var searcher: ((String) -> List<Hit>)? = null
    private var hits: List<Hit> = emptyList()

    private var words: List<String> = emptyList()
    private var showTools = false
    private var suggestJob: Job? = null
    private var dictionary: Dictionary? = null
    private var dictionaryLang = ""
    private val seenWords = HashMap<String, Int>()
    private var lastShiftTap = 0L
    private var selectionAnchor = -1

    private val editor = object : Editor {
        override fun textBefore(n: Int): String = currentInputConnection?.getTextBeforeCursor(n, 0)?.toString() ?: ""
        override fun commit(text: String) { currentInputConnection?.commitText(text, 1) }
        override fun deleteBefore(chars: Int) { currentInputConnection?.deleteSurroundingText(chars, 0) }
    }
    private val typing = Typing(editor)

    private val settingsListener: () -> Unit = { apply() }
    private var shownTheme: Theme? = null
    private var scheduleJob: kotlinx.coroutines.Job? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener { captureClip() }
    private val clipboard: ClipboardManager get() = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    override fun onCreate() {
        super.onCreate()
        feedback = Feedback(this)
        typing.onUnknownWord = { learn(it) }
        app.settings.observe(settingsListener)
        clipboard.addPrimaryClipChangedListener(clipListener)
    }

    override fun onDestroy() {
        app.settings.remove(settingsListener)
        clipboard.removePrimaryClipChangedListener(clipListener)
        feedback.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
        }
        val top = row()
        root.add(top, Ui.MATCH, dp(44))
        val content = FrameLayout(this).apply { clipChildren = false }
        val view = KeyboardView(this, feedback).also { it.listener = this }
        content.addView(view, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        val holder = FrameLayout(this).apply { visibility = View.GONE }
        content.addView(holder, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        root.add(content)
        keyboard = view
        topRow = top
        panelHolder = holder
        panels = Panels(this)
        // Android 15 рисует окно клавиатуры под навигационной панелью — отступаем от неё.
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, 0, 0, insets.getInsets(WindowInsets.Type.navigationBars()).bottom)
                insets
            }
        }
        apply()
        return root
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        inputType = info.inputType
        imeOptions = info.imeOptions
        field = Privacy.fieldKind(inputType)
        privateField = Privacy.isPrivate(inputType, imeOptions)
        page = when (field) {
            FieldKind.NUMBER -> Page.NUMBER
            FieldKind.PHONE -> Page.PHONE
            else -> Page.LETTERS
        }
        typing.reset()
        words = emptyList()
        showTools = false
        endSearch()
        closePanel()
        captureClip()
        // Тема по расписанию: проверяем при показе и затем раз в минуту, пока клавиатура на экране.
        com.nexkey.keyboard.data.ThemeAuto.sync(app.settings, this)
        scheduleJob?.cancel()
        scheduleJob = scope.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                com.nexkey.keyboard.data.ThemeAuto.sync(app.settings, this@NexKeyService)
            }
        }
        apply()
        updateShift()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        suggestJob?.cancel()
        scheduleJob?.cancel()
        endSearch()
        closePanel()
        typing.reset()
        words = emptyList()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        // Системная тёмная тема могла смениться — для режима «как в системе».
        com.nexkey.keyboard.data.ThemeAuto.sync(app.settings, this)
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        if (selectionAnchor >= 0) return
        updateShift()
        updateSuggestions()
        if (panelId == "edit") panels?.refreshCounter()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && isInputViewShown && (panelId != null || query != null)) {
            endSearch()
            closePanel()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    // ── Применение настроек ──────────────────────────────────────

    private fun languages(): List<String> = prefs.languages()

    private fun language(): String = prefs[S.lang].takeIf { it in languages() } ?: languages().first()

    fun theme(): Theme = app.repository.theme(prefs[S.theme])

    private fun apply() {
        val view = keyboard ?: return
        val p = prefs
        val current = theme()
        val before = shownTheme
        shownTheme = current
        if (p[S.themeFade] && before != null && before.id != current.id && view.isShown) {
            // Плавная смена: сначала настройки со старой темой, затем 0,7-секундный переход к новой.
            view.configure(p, before, Backgrounds.load(this, p))
            view.fadeTo(before, current)
        } else {
            view.configure(p, current, Backgrounds.load(this, p))
        }
        (view.parent?.parent as? View)?.setBackgroundColor(current.bg2 or 0xFF000000.toInt())
        view.secure = privateField
        view.language = Languages.of(language())
        view.setRows(Layouts.build(page, language(), field, p[S.numberRow], languages().size > 1, query == null, p[S.bottomRow]))
        view.enterLabel = enterLabel()

        val smart = Privacy.allowsSuggestions(inputType, imeOptions)
        typing.rules = TypingRules(
            correctionLevel = if (smart && !p[S.gameMode]) p[S.correction].toInt() else 0,
            doubleSpacePeriod = p[S.doubleSpace] && field == FieldKind.TEXT && !privateField,
            autoCap = p[S.autoCap] && field == FieldKind.TEXT && !privateField,
            fixLayout = p[S.fixLayout],
            fixCaps = p[S.fixCaps] && !privateField
        )
        loadDictionary()
        panelId?.let { openPanel(it) }
        renderTop()
        updateShift()
    }

    private fun loadDictionary() {
        val lang = language()
        if (lang == dictionaryLang) return
        dictionaryLang = lang
        dictionary = null
        typing.suggester = null
        scope.launch {
            val loaded = app.repository.dictionary(lang)
            val other = app.repository.dictionary(if (lang == "en") "ru" else "en")
            if (lang == dictionaryLang) {
                dictionary = loaded
                typing.suggester = Suggester(loaded, other) { app.repository.userWords }
            }
        }
    }

    private fun enterAction(): Int =
        if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) EditorInfo.IME_ACTION_NONE
        else imeOptions and EditorInfo.IME_MASK_ACTION

    private fun enterLabel(): String = when (enterAction()) {
        EditorInfo.IME_ACTION_GO -> "Перейти"
        EditorInfo.IME_ACTION_SEARCH -> "Найти"
        EditorInfo.IME_ACTION_SEND -> "Отпр."
        EditorInfo.IME_ACTION_NEXT -> "Далее"
        EditorInfo.IME_ACTION_DONE -> "Готово"
        else -> ""
    }

    // ── Верхняя строка ───────────────────────────────────────────

    private fun toolIcon(id: String): Pair<Int, String>? = when (id) {
        "settings" -> R.drawable.ic_settings to "Настройки"
        "clipboard" -> R.drawable.ic_clipboard to "Буфер обмена"
        "emoji" -> R.drawable.ic_emoji to "Эмодзи"
        "symbols" -> R.drawable.ic_symbols to "Символы"
        "themes" -> R.drawable.ic_themes to "Темы"
        "calc" -> R.drawable.ic_calc to "Калькулятор"
        "edit" -> R.drawable.ic_edit to "Редактирование"
        "templates" -> R.drawable.ic_templates to "Шаблоны"
        "size" -> R.drawable.ic_size to "Размер и режимы"
        else -> null
    }

    private fun renderTop() {
        val top = topRow ?: return
        top.removeAllViews()
        val theme = theme()
        top.setBackgroundColor(theme.bg1 or 0xFF000000.toInt())
        fun scroller(content: LinearLayout) {
            top.add(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(content)
            }, 0, Ui.MATCH, 1f)
        }
        fun word(label: String, weight: Float, action: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 16f
            maxLines = 1
            gravity = android.view.Gravity.CENTER
            setTextColor(theme.text)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
            top.add(this, 0, Ui.MATCH, weight)
        }
        val q = query
        if (q != null) {
            top.add(chip("✕ ${q.ifEmpty { "поиск…" }}", true) { endSearch() }, Ui.WRAP, dp(38), margin = 2)
            val list = row()
            hits.forEach { hit -> list.add(chip(hit.label) { hit.onPick() }, Ui.WRAP, dp(38), margin = 2) }
            scroller(list)
        } else if (words.isNotEmpty() && !showTools && panelId == null) {
            // Три равных ячейки: слева слово «как набрано», в центре лучшая подсказка, справа следующая.
            val typed = typing.currentWord()
            val unknown = typed.length > 1 && typing.suggester?.isKnown(typed) == false
            val best = words.filter { it != typed }
            val slots: List<Triple<String, Boolean, () -> Unit>> = ArrayList<Triple<String, Boolean, () -> Unit>>().apply {
                val pick = { w: String -> typing.accept(w); updateShift(); updateSuggestions() }
                if (unknown) {
                    add(Triple("«$typed»", false, { pick(typed) }))
                    best.take(2).forEachIndexed { i, w -> add(Triple(w, i == 0, { pick(w) })) }
                } else if (best.size >= 3) {
                    add(Triple(best[1], false, { pick(best[1]) }))
                    add(Triple(best[0], true, { pick(best[0]) }))
                    add(Triple(best[2], false, { pick(best[2]) }))
                } else {
                    best.forEachIndexed { i, w -> add(Triple(w, i == 0, { pick(w) })) }
                }
            }
            slots.forEachIndexed { i, (label, main, action) ->
                if (i > 0) top.add(View(this).apply { setBackgroundColor((theme.text and 0x00FFFFFF) or 0x33000000) }, dp(1), dp(24))
                val view = word(label, 1f, action)
                view.typeface = if (main) android.graphics.Typeface.DEFAULT_BOLD else android.graphics.Typeface.DEFAULT
                view.ellipsize = android.text.TextUtils.TruncateAt.END
                // Долгое нажатие на слово «как набрано» добавляет его в словарь.
                if (unknown && i == 0 && !privateField && !prefs[S.incognito]) {
                    view.contentDescription = "Слово $typed. Долгое нажатие добавляет в словарь"
                    view.setOnLongClickListener {
                        scope.launch {
                            app.repository.addWord(typed)
                            android.widget.Toast.makeText(this@NexKeyService, "«$typed» добавлено в словарь", android.widget.Toast.LENGTH_SHORT).show()
                            updateSuggestions()
                        }
                        true
                    }
                }
            }
            val more = word("⋯", .22f) { showTools = true; renderTop() }
            more.contentDescription = "Инструменты"
        } else {
            val tools = row()
            if (privateField || prefs[S.incognito]) {
                tools.add(TextView(this).apply {
                    text = "🔒"
                    contentDescription = "Приватный ввод: история и обучение отключены"
                    gravity = android.view.Gravity.CENTER
                }, dp(36), dp(44))
            }
            if (words.isNotEmpty() && panelId == null) {
                tools.add(chip("›") { showTools = false; renderTop() }, dp(44), dp(38), margin = 2)
            }
            Lines.parse(prefs[S.toolbar].replace(',', '\n')).forEach { id ->
                val (icon, title) = toolIcon(id) ?: return@forEach
                tools.add(ImageView(this).apply {
                    setImageResource(icon)
                    setColorFilter(theme.text)
                    contentDescription = title
                    scaleType = ImageView.ScaleType.CENTER
                    background = Ui.clickable(context, if (panelId == id) theme.func else 0, 10)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { if (panelId == id) closePanel() else openPanel(id) }
                }, dp(44), dp(40), margin = 1)
            }
            scroller(tools)
        }
    }

    private fun updateSuggestions() {
        suggestJob?.cancel()
        val suggester = typing.suggester
        val enabled = suggester != null && prefs[S.suggestions] && !prefs[S.gameMode] &&
            Privacy.allowsSuggestions(inputType, imeOptions)
        val typed = if (enabled) typing.currentWord() else ""
        if (typed.isEmpty() || suggester == null) {
            showTools = false
            if (words.isNotEmpty()) { words = emptyList(); renderTop() }
            return
        }
        suggestJob = scope.launch {
            val list = withContext(Dispatchers.Default) { suggester.suggest(typed) }
            words = list.ifEmpty { listOf(typed) }
            renderTop()
        }
    }

    private fun learn(word: String) {
        if (!prefs[S.learn] || prefs[S.incognito] || privateField || !Privacy.allowsSuggestions(inputType, imeOptions)) return
        if (word.length !in 3..24 || !word.all { it.isLetter() }) return
        val key = word.lowercase()
        val count = (seenWords[key] ?: 0) + 1
        seenWords[key] = count
        // Слово запоминается после трёх использований, чтобы не учить опечатки.
        if (count >= 3) scope.launch { app.repository.addWord(key) }
    }

    // ── Панели и поиск ───────────────────────────────────────────

    fun openPanel(id: String) {
        if (id == "settings") {
            openApp("settings")
            return
        }
        val holder = panelHolder ?: return
        val view = keyboard ?: return
        query = null
        searcher = null
        panelId = id
        holder.removeAllViews()
        holder.addView(panels?.build(id) ?: return, FrameLayout.LayoutParams(Ui.MATCH, (view.desiredHeight() * (if (id == "calc") 1.3f else 1f)).toInt()))
        holder.visibility = View.VISIBLE
        view.visibility = View.GONE
        renderTop()
    }

    fun closePanel() {
        panelId = null
        panelHolder?.removeAllViews()
        panelHolder?.visibility = View.GONE
        keyboard?.visibility = View.VISIBLE
        renderTop()
    }

    /** Режим поиска: клавиши печатают запрос, а не текст в приложении. */
    fun startSearch(search: (String) -> List<Hit>) {
        closePanel()
        page = Page.LETTERS
        query = StringBuilder()
        searcher = search
        hits = search("")
        apply()
    }

    private fun endSearch() {
        if (query == null) return
        query = null
        searcher = null
        hits = emptyList()
        renderTop()
    }

    private fun refreshSearch() {
        hits = searcher?.invoke(query.toString()) ?: emptyList()
        renderTop()
    }

    fun openApp(screen: String?) {
        requestHideSelf(0)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_SCREEN, screen))
    }

    fun insert(text: String) {
        typing.reset()
        currentInputConnection?.commitText(text, 1)
    }

    fun connection(): InputConnection? = currentInputConnection

    fun sendKey(code: Int, shift: Boolean = false) {
        val c = currentInputConnection ?: return
        val now = android.os.SystemClock.uptimeMillis()
        val meta = if (shift) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        c.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
        c.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
    }

    // ── Клавиши ──────────────────────────────────────────────────

    override fun onChar(text: String) {
        val q = query
        if (q != null) {
            if (q.length < 40) q.append(text.lowercase())
            refreshSearch()
            return
        }
        typing.type(text)
        if (keyboard?.shift == ShiftState.ON) keyboard?.shift = ShiftState.OFF
        showTools = false
        updateShift()
    }

    override fun onKey(kind: KeyKind) {
        when (kind) {
            KeyKind.SHIFT -> {
                val view = keyboard ?: return
                val now = android.os.SystemClock.uptimeMillis()
                view.shift = when {
                    view.shift == ShiftState.LOCK -> ShiftState.OFF
                    now - lastShiftTap < 350 -> ShiftState.LOCK
                    view.shift == ShiftState.OFF -> ShiftState.ON
                    else -> ShiftState.OFF
                }
                lastShiftTap = now
            }
            KeyKind.SPACE -> onChar(" ")
            KeyKind.ENTER -> {
                if (query != null) {
                    val first = hits.firstOrNull()
                    endSearch()
                    first?.onPick?.invoke()
                } else {
                    val action = enterAction()
                    if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                        currentInputConnection?.performEditorAction(action)
                    } else onChar("\n")
                }
            }
            KeyKind.SYMBOLS -> switchPage(Page.SYMBOLS)
            KeyKind.SYMBOLS2 -> switchPage(Page.SYMBOLS2)
            KeyKind.LETTERS -> switchPage(Page.LETTERS)
            KeyKind.LANG -> onSwitchLanguage()
            KeyKind.EMOJI -> openPanel("emoji")
            else -> Unit
        }
    }

    private fun switchPage(next: Page) {
        page = next
        keyboard?.setRows(Layouts.build(page, language(), field, prefs[S.numberRow], languages().size > 1, query == null, prefs[S.bottomRow]))
    }

    override fun onDelete() {
        val q = query
        if (q != null) {
            if (q.isNotEmpty()) q.setLength(q.offsetByCodePoints(q.length, -1))
            refreshSearch()
            return
        }
        val c = currentInputConnection ?: return
        if (!c.getSelectedText(0).isNullOrEmpty()) {
            c.commitText("", 1)
        } else if (!typing.undoCorrection()) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        showTools = false
    }

    private fun cursorPosition(): Int {
        val e = currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0) ?: return -1
        return if (e.selectionStart < 0) -1 else e.startOffset + e.selectionEnd
    }

    override fun onCursor(step: Int) {
        if (query != null) return
        typing.reset()
        val c = currentInputConnection ?: return
        // Позиция ограничивается длиной текста, чтобы стрелки не уводили фокус из поля.
        val room = if (step < 0) c.getTextBeforeCursor(-step * 2, 0)?.length ?: 0 else c.getTextAfterCursor(step * 2, 0)?.length ?: 0
        repeat(minOf(kotlin.math.abs(step), room)) {
            sendDownUpKeyEvents(if (step < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT)
        }
    }

    override fun onSelectWords(count: Int) {
        if (query != null) return
        val c = currentInputConnection ?: return
        if (selectionAnchor < 0) selectionAnchor = cursorPosition()
        val anchor = selectionAnchor
        if (anchor < 0) return
        if (count == 0) {
            c.setSelection(anchor, anchor)
            selectionAnchor = -1
            return
        }
        // Читается текст перед началом выделения, поэтому сначала возвращаем курсор.
        c.setSelection(anchor, anchor)
        val before = c.getTextBeforeCursor(600, 0) ?: return
        var i = before.length
        repeat(count) {
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
        }
        c.setSelection((anchor - (before.length - i)).coerceAtLeast(0), anchor)
    }

    override fun onDeleteSelection() {
        val c = currentInputConnection
        if (selectionAnchor >= 0 && c != null && !c.getSelectedText(0).isNullOrEmpty()) c.commitText("", 1)
        selectionAnchor = -1
        typing.reset()
    }

    override fun onLangLong() {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
    }

    override fun onSetMode(mode: String) {
        app.settings.set(S.mode, mode)
    }

    override fun onSwitchLanguage() {
        val list = languages()
        if (list.size < 2) return
        typing.reset()
        app.settings.set(S.lang, list[(list.indexOf(language()) + 1) % list.size])
    }

    private fun updateShift() {
        val view = keyboard ?: return
        if (view.shift == ShiftState.LOCK || query != null) return
        view.shift = if (page == Page.LETTERS && typing.wantsCapital()) ShiftState.ON else ShiftState.OFF
    }

    // ── Буфер обмена ─────────────────────────────────────────────

    private fun captureClip() {
        val state = getSharedPreferences("nexkey_state", Context.MODE_PRIVATE)
        val description = runCatching { clipboard.primaryClipDescription }.getOrNull() ?: return
        val stamp = description.timestamp
        if (stamp == state.getLong("clipStamp", -1L)) return
        // Отметка «просмотрено» ставится и в приватном режиме: такая запись не попадёт в историю позже.
        state.edit().putLong("clipStamp", stamp).apply()
        val p = prefs
        if (!p[S.clipHistory] || p[S.incognito] || privateField) return
        if (description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return
        val item = runCatching { clipboard.primaryClip?.getItemAt(0) }.getOrNull() ?: return
        val text = item.text?.toString() ?: return
        if (p[S.clipSkipCards] && Privacy.looksSecret(text)) return
        scope.launch { app.repository.addClip(text, p) }
    }
}
