package com.nexkey.keyboard.ime

import android.R as AndroidR
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.nexkey.keyboard.core.Calculator
import com.nexkey.keyboard.core.CaseFix
import com.nexkey.keyboard.core.NumberWords
import com.nexkey.keyboard.core.TemplateVars
import com.nexkey.keyboard.core.Translit
import com.nexkey.keyboard.core.Units
import com.nexkey.keyboard.core.Clip
import com.nexkey.keyboard.core.ClipRules
import com.nexkey.keyboard.core.ClipSort
import com.nexkey.keyboard.core.EmojiCatalog
import com.nexkey.keyboard.core.EmojiItem
import com.nexkey.keyboard.core.Lines
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Str
import com.nexkey.keyboard.core.SymbolCatalog
import com.nexkey.keyboard.core.TextTools
import com.nexkey.keyboard.core.Theme
import com.nexkey.keyboard.ui.Ui
import com.nexkey.keyboard.ui.add
import com.nexkey.keyboard.ui.chip
import com.nexkey.keyboard.ui.column
import com.nexkey.keyboard.ui.dp
import com.nexkey.keyboard.ui.label
import com.nexkey.keyboard.ui.row
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

/** Панели, занимающие место клавиатуры. */
class Panels(private val ime: NexKeyService) {
    private val context: Context = ime
    private val settings get() = ime.app.settings
    private val prefs get() = settings.current
    private var emoji: List<EmojiItem>? = null
    private var counter: TextView? = null
    private var expression = ""
    private var emojiTab = "recent"
    private var symbolTab = "recent"
    private var selecting = false
    private val glyphPaint = android.graphics.Paint()

    private fun emojiItems(): List<EmojiItem> = emoji ?: run {
        val list = EmojiCatalog.parse(context.assets.open("emoji.tsv").bufferedReader().use { it.readLines() })
        // Показываются только эмодзи, которые умеет рисовать это устройство.
        val paint = android.graphics.Paint()
        list.filter { paint.hasGlyph(it.emoji) }.also { emoji = it }
    }

    fun build(id: String): View {
        counter = null
        return when (id) {
            "emoji" -> emojiPanel()
            "symbols" -> symbolPanel()
            "clipboard" -> clipboardPanel()
            "themes" -> themePanel()
            "calc" -> calculatorPanel()
            "edit" -> editPanel()
            "templates" -> templatePanel()
            else -> sizePanel()
        }
    }

    private fun frame(title: String, vararg actions: Pair<String, () -> Unit>, backspace: Boolean = true, body: View): View {
        val theme = ime.theme()
        val root = context.column()
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(theme.bg1 or OPAQUE, theme.bg2 or OPAQUE))
        val head = context.row()
        head.add(context.chip("АБВ", true) { ime.closePanel() }, Ui.WRAP, context.dp(38), margin = 2)
        head.add(context.label(title, 14f, theme.text), 0, Ui.WRAP, 1f)
        actions.forEach { (name, action) -> head.add(context.chip(name) { action() }, Ui.WRAP, context.dp(38), margin = 2) }
        if (backspace) head.add(context.chip("⌫") { ime.onDelete() }, Ui.WRAP, context.dp(38), margin = 2)
        root.add(head)
        root.add(body, Ui.MATCH, 0, 1f)
        return root
    }

    private fun cells(items: List<String>, columnDp: Int, textSize: Float, click: (String) -> Unit, longClick: (String) -> Unit): View {
        if (items.isEmpty()) return context.label("Пока пусто. Долгое нажатие добавляет в избранное.", 14f, ime.theme().text)
        val color = ime.theme().text
        return GridView(context).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = context.dp(columnDp)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            adapter = object : BaseAdapter() {
                override fun getCount() = items.size
                override fun getItem(position: Int) = items[position]
                override fun getItemId(position: Int) = position.toLong()
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val view = convertView as? TextView ?: TextView(context).apply {
                        gravity = Gravity.CENTER
                        minHeight = context.dp(44)
                        maxLines = 1
                        setTextColor(color)
                        this.textSize = textSize
                    }
                    view.text = items[position]
                    return view
                }
            }
            setOnItemClickListener { _, _, position, _ -> click(items[position]) }
            setOnItemLongClickListener { _, _, position, _ -> longClick(items[position]); true }
        }
    }

    private fun tabs(list: List<Pair<String, String>>, selected: String, pick: (String) -> Unit): View {
        val line = context.row()
        list.forEach { (id, title) -> line.add(context.chip(title, id == selected) { pick(id) }, Ui.WRAP, context.dp(38), margin = 1) }
        return HorizontalScrollView(context).apply { addView(line) }
    }

    private fun remember(opt: Str, value: String) {
        if (!prefs[S.incognito] && !ime.privateField) settings.set(opt, Lines.push(prefs[opt], value, 48), quiet = true)
    }

    private fun toggleFavorite(opt: Str, value: String) {
        settings.set(opt, Lines.toggle(prefs[opt], value), quiet = true)
        val added = value in Lines.parse(prefs[opt])
        android.widget.Toast.makeText(context, if (added) "$value — в избранном" else "$value убрано из избранного", android.widget.Toast.LENGTH_SHORT).show()
    }

    // ── Эмодзи ───────────────────────────────────────────────────

    private fun pickEmoji(value: String) {
        ime.insert(value)
        remember(S.emojiRecent, value)
    }

    private val groupTitles = mapOf(
        "recent" to "Недавние", "fav" to "Избранное (долгое нажатие добавляет)", "faces" to "Смайлы", "people" to "Люди",
        "animals" to "Животные", "nature" to "Природа", "food" to "Еда", "sport" to "Спорт",
        "transport" to "Транспорт", "objects" to "Предметы", "symbols" to "Символы", "flags" to "Флаги"
    )

    /** Как в привычных клавиатурах: сетка сверху, категории и «АБВ» внизу. */
    private fun emojiPanel(): View {
        val theme = ime.theme()
        val tone = prefs[S.skinTone]
        val shown = when (emojiTab) {
            "recent" -> Lines.parse(prefs[S.emojiRecent])
            "fav" -> Lines.parse(prefs[S.emojiFav])
            else -> emojiItems().filter { it.group == emojiTab }.map { it.withTone(tone) }
        }
        val root = context.column()
        root.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(theme.bg1 or OPAQUE, theme.bg2 or OPAQUE))
        root.add(context.label(groupTitles[emojiTab] ?: "", 12f, theme.text).apply { alpha = .7f })
        val grid: View = if (shown.isEmpty()) {
            context.label(if (emojiTab == "recent") "Здесь появятся недавно использованные эмодзи" else "Пока пусто", 14f, theme.text)
        } else cells(shown, 44, 26f, { pickEmoji(it) }, { toggleFavorite(S.emojiFav, it) })
        root.add(grid, Ui.MATCH, 0, 1f)

        val bar = context.row()
        bar.add(context.chip("АБВ", true) { ime.closePanel() }, Ui.WRAP, context.dp(42), margin = 2)
        bar.add(tabs(listOf("recent" to "🕘", "fav" to "⭐") + EmojiCatalog.groups, emojiTab) { emojiTab = it; ime.openPanel("emoji") },
            0, Ui.WRAP, 1f)
        val sample = if (tone == 0) "✋" else "✋" + String(Character.toChars(0x1F3FA + tone))
        bar.add(context.chip(sample) { settings.set(S.skinTone, (tone + 1) % 6, quiet = true); ime.openPanel("emoji") }
            .apply { contentDescription = "Оттенок кожи" }, Ui.WRAP, context.dp(42), margin = 2)
        bar.add(context.chip("🔍") {
            val items = emojiItems()
            ime.startSearch { q -> EmojiCatalog.search(items, q, 30).map { e -> val v = e.withTone(prefs[S.skinTone]); Hit(v) { pickEmoji(v) } } }
        }.apply { contentDescription = "Поиск эмодзи" }, Ui.WRAP, context.dp(42), margin = 2)
        bar.add(context.chip("⌫") { ime.onDelete() }.apply { contentDescription = "Удалить" }, Ui.WRAP, context.dp(42), margin = 2)
        root.add(bar)
        return root
    }

    // ── Символы ──────────────────────────────────────────────────

    private fun pickSymbol(value: String) {
        ime.insert(value)
        remember(S.symbolRecent, value)
    }

    private fun symbolPanel(): View {
        val shown = when (symbolTab) {
            "recent" -> Lines.parse(prefs[S.symbolRecent])
            "fav" -> Lines.parse(prefs[S.symbolFav])
            // Знаки, которых нет в шрифте устройства, не показываются, чтобы не было пустых квадратиков.
            "Каомодзи" -> SymbolCatalog.categories.firstOrNull { it.first == symbolTab }?.second ?: emptyList()
            else -> SymbolCatalog.categories.firstOrNull { it.first == symbolTab }?.second.orEmpty().filter { glyphPaint.hasGlyph(it) }
        }
        val wide = symbolTab == "Каомодзи" || shown.any { it.length > 4 }
        val body = context.column()
        body.add(tabs(listOf("recent" to "🕘", "fav" to "⭐") + SymbolCatalog.categories.map { it.first to it.first }, symbolTab) {
            symbolTab = it
            ime.openPanel("symbols")
        })
        body.add(cells(shown, if (wide) 130 else 46, if (wide) 14f else 22f, { pickSymbol(it) }, { toggleFavorite(S.symbolFav, it) }), Ui.MATCH, 0, 1f)
        return frame("Символы", "🔍" to {
            ime.startSearch { q -> SymbolCatalog.search(q, 30).map { s -> Hit(s) { pickSymbol(s) } } }
        }, body = body)
    }

    // ── Буфер обмена ─────────────────────────────────────────────

    private fun clipboardPanel(): View {
        val holder = context.column()
        var favorites = false
        var pinnedOnly = false
        fun reload() {
            ime.scope.launch {
                val clips = ClipRules.view(ime.app.repository.clips(), "", ClipSort.DATE_NEW, favorites).filter { !pinnedOnly || it.pinned }
                holder.removeAllViews()
                if (!prefs[S.clipHistory]) {
                    holder.add(context.label("История выключена. Включить её можно только вручную в разделе «Буфер».", 13f, ime.theme().text))
                }
                if (clips.isEmpty()) holder.add(context.label(if (pinnedOnly) "Закреплённых нет. Нажмите 📍 у записи, чтобы закрепить." else "Записей нет", 14f, ime.theme().text))
                else holder.add(clipList(clips) { reload() }, Ui.MATCH, 0, 1f)
            }
        }
        reload()
        return frame("Буфер",
            "⭐" to { favorites = !favorites; reload() },
            "📌" to { pinnedOnly = !pinnedOnly; reload() },
            "🔍" to {
                ime.scope.launch {
                    val all = ime.app.repository.clips()
                    ime.startSearch { q ->
                        ClipRules.view(all, q, ClipSort.DATE_NEW).take(10).map { c -> Hit(preview(c).take(24)) { ime.insert(c.text) } }
                    }
                }
            },
            "Все" to { ime.openApp("clipboard") },
            body = holder)
    }

    private fun preview(c: Clip) = c.title.ifEmpty { c.text }.replace('\n', ' ').take(120)

    private fun clipList(clips: List<Clip>, changed: () -> Unit): View {
        val color = ime.theme().text
        val format = SimpleDateFormat("d MMM HH:mm", Locale("ru"))
        fun update(c: Clip) = ime.scope.launch { ime.app.repository.updateClip(c); changed() }
        return ListView(context).apply {
            adapter = object : BaseAdapter() {
                override fun getCount() = clips.size
                override fun getItem(position: Int) = clips[position]
                override fun getItemId(position: Int) = clips[position].id
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val c = clips[position]
                    val line = context.row()
                    val texts = context.column()
                    texts.add(context.label(preview(c), 15f, color).apply { maxLines = 2 })
                    texts.add(context.label("${format.format(Date(c.created))} · ${c.text.length} симв.", 11f, color).apply { alpha = .6f })
                    texts.isClickable = true
                    texts.setOnClickListener { ime.insert(c.text) }
                    line.add(texts, 0, Ui.WRAP, 1f)
                    line.add(context.chip(if (c.favorite) "★" else "☆") { update(c.copy(favorite = !c.favorite)) }.apply { contentDescription = "Избранное" }, Ui.WRAP, Ui.WRAP, margin = 1)
                    line.add(context.chip(if (c.pinned) "📌" else "📍") { update(c.copy(pinned = !c.pinned)) }.apply { contentDescription = "Закрепить" }, Ui.WRAP, Ui.WRAP, margin = 1)
                    line.add(context.chip("🗑") { ime.scope.launch { ime.app.repository.trash(listOf(c.id)); changed() } }.apply { contentDescription = "Удалить" }, Ui.WRAP, Ui.WRAP, margin = 1)
                    return line
                }
            }
        }
    }

    // ── Темы ─────────────────────────────────────────────────────

    private fun themePanel(): View {
        val list = context.column(4)
        (ime.app.repository.customThemes + Theme.presets).chunked(2).forEach { pair ->
            val line = context.row()
            pair.forEach { t ->
                val view = context.chip(t.name) { settings.set(S.theme, t.id) }
                view.setTextColor(t.text)
                view.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(t.bg1 or OPAQUE, t.key or OPAQUE)).apply {
                    cornerRadius = context.dp(12).toFloat()
                    setStroke(context.dp(if (t.id == prefs[S.theme]) 3 else 1), t.glow)
                }
                line.add(view, 0, context.dp(48), 1f, 3)
            }
            if (pair.size == 1) line.add(View(context), 0, 1, 1f, 3)
            list.add(line)
        }
        return frame("Темы", "Редактор" to { ime.openApp("themes") }, body = ScrollView(context).apply { addView(list) })
    }

    // ── Калькулятор ──────────────────────────────────────────────

    private var scientific = false
    private var degrees = true
    private var fresh = false
    private var lastAnswer: String? = null
    private var showHistory = false
    // История живёт только в памяти, не сохраняется и не пишется в скрытых полях.
    private val calcHistory = ArrayList<Pair<String, String>>()

    private var showUnits = false
    private var unitGroup = 0
    private var unitFrom = 0

    private fun calcResult(): String? = Calculator.evaluate(expression, degrees, lastAnswer)

    private fun calcInsertBoth() {
        val result = calcResult() ?: return
        ime.insert("$expression = $result")
    }

    private fun calculatorPanel(): View {
        if (showHistory) return calculatorHistory()
        if (showUnits) return unitsPanel()
        val theme = ime.theme()
        val line = context.label("", 15f, theme.text).apply { gravity = Gravity.END; maxLines = 2; alpha = .7f }
        val answer = context.label("", 26f, theme.text).apply { gravity = Gravity.END; maxLines = 1; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        fun show() {
            val result = calcResult()
            line.text = if (expression.isEmpty()) " " else expression
            answer.text = when {
                expression.isEmpty() -> "0"
                result != null -> result
                else -> " "
            }
            answer.alpha = if (result != null && !fresh) .85f else 1f
        }
        fun put(text: String, startsNew: Boolean) {
            if (fresh && startsNew) expression = ""
            fresh = false
            if (expression.length < 120) expression += text
            show()
        }
        fun press(k: String) {
            when (k) {
                "C" -> { expression = ""; fresh = false; show() }
                "⌫" -> { expression = Calculator.backspace(expression); fresh = false; show() }
                "=" -> {
                    val result = calcResult()
                    if (result != null && expression.isNotEmpty()) {
                        if (!ime.privateField && (calcHistory.isEmpty() || calcHistory[0] != expression to result)) {
                            calcHistory.add(0, expression to result)
                            if (calcHistory.size > 50) calcHistory.removeAt(calcHistory.size - 1)
                        }
                        lastAnswer = result
                        expression = result
                        fresh = true
                    }
                    show()
                }
                "DEG", "RAD" -> { degrees = !degrees; ime.openPanel("calc") }
                "f(x)", "123" -> { scientific = !scientific; ime.openPanel("calc") }
                "x²" -> put("^2", false)
                "x³" -> put("^3", false)
                "n!" -> put("!", false)
                "1/x" -> {
                    expression = if (expression.isEmpty()) "1/(" else "1/($expression)"
                    fresh = false
                    show()
                }
                "sin", "cos", "tan", "asin", "acos", "atan", "ln", "log", "abs", "exp", "√", "∛" -> put("$k(", true)
                "π", "e", "Ans" -> put(k, true)
                "+", "−", "×", "÷", "^", "%", ")", "," -> put(k, false)
                else -> put(k, true)
            }
        }
        fun key(label: String, weight: Float = 1f): View {
            val accent = label == "=" || (label == "DEG" || label == "RAD")
            return context.chip(label, label == "=") { press(label) }.apply {
                minHeight = 0
                minWidth = 0
                setPadding(context.dp(2), context.dp(2), context.dp(2), context.dp(2))
                textSize = if (label.length > 2) 14f else 18f
                if (accent && label != "=") setTextColor(theme.glow or OPAQUE)
                if (label == "⌫") setOnLongClickListener { press("C"); true }
            }
        }
        val body = context.column(4)
        body.add(line)
        body.add(answer)
        answer.setOnLongClickListener { calcInsertBoth(); true }
        val pages = if (scientific) listOf(
            "sin cos tan ${if (degrees) "DEG" else "RAD"} ⌫",
            "asin acos atan ln log",
            "x² x³ 1/x n! ∛",
            "abs exp √ π e",
            "123 ( ) Ans C"
        ) else listOf(
            "C ( ) % ⌫",
            "7 8 9 ÷ √",
            "4 5 6 × ^",
            "1 2 3 − π",
            "0 , + = f(x)"
        )
        pages.forEach { keys ->
            val r = context.row()
            keys.split(' ').forEach { k -> r.add(key(k), 0, Ui.MATCH, 1f, 2) }
            body.add(r, Ui.MATCH, 0, 1f)
        }
        show()
        return frame(
            "Калькулятор",
            "История" to { showHistory = true; ime.openPanel("calc") },
            "Единицы" to { showUnits = true; ime.openPanel("calc") },
            "Вставить" to { val r = calcResult(); if (r != null) ime.insert(r) },
            backspace = false,
            body = body
        )
    }

    /** Конвертер единиц: берёт результат калькулятора (или 1) и показывает его во всех единицах группы. */
    private fun unitsPanel(): View {
        val theme = ime.theme()
        val group = Units.groups[unitGroup.coerceIn(0, Units.groups.lastIndex)]
        val from = group.units[unitFrom.coerceIn(0, group.units.lastIndex)]
        val value = calcResult()?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 1.0
        val body = context.column(4)
        body.add(context.label("${Calculator.format(value)} ${from.symbol} — ${from.title}", 15f, theme.text), margin = 2)
        val groups = context.row()
        Units.groups.forEachIndexed { i, g ->
            groups.add(context.chip(g.title, i == unitGroup) { unitGroup = i; unitFrom = 0; ime.openPanel("calc") },
                Ui.WRAP, context.dp(38), margin = 2)
        }
        body.add(HorizontalScrollView(context).apply { addView(groups) })
        val froms = context.row()
        group.units.forEachIndexed { i, u ->
            froms.add(context.chip(u.symbol, i == unitFrom) { unitFrom = i; ime.openPanel("calc") },
                Ui.WRAP, context.dp(38), margin = 2)
        }
        body.add(HorizontalScrollView(context).apply { addView(froms) })
        val list = context.column(3)
        group.units.filter { it !== from }.forEach { to ->
            val text = Calculator.format(Units.convert(value, from, to))
            list.add(context.chip("$text ${to.symbol}  ·  ${to.title}") { ime.insert(text) }.apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                setOnLongClickListener { ime.insert("$text ${to.symbol}"); true }
            }, margin = 2)
        }
        list.add(context.label("Нажатие вставляет число, долгое — число с единицей.", 12f, theme.text), margin = 2)
        body.add(ScrollView(context).apply { addView(list) }, Ui.MATCH, 0, 1f)
        return frame("Единицы", "Назад" to { showUnits = false; ime.openPanel("calc") }, backspace = false, body = body)
    }

    private fun calculatorHistory(): View {
        val theme = ime.theme()
        val list = context.column(4)
        if (calcHistory.isEmpty()) list.add(context.label("Пока пусто. Вычисления появятся после нажатия «=».", 14f, theme.text))
        calcHistory.forEach { (expr, result) ->
            val item = context.chip("$expr = $result") {
                expression = expr
                fresh = false
                showHistory = false
                ime.openPanel("calc")
            }.apply {
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                textSize = 16f
                setOnLongClickListener { ime.insert("$expr = $result"); true }
            }
            list.add(item, margin = 2)
        }
        if (calcHistory.isNotEmpty()) list.add(context.label("Нажатие возвращает выражение, долгое — вставляет «выражение = результат» в текст.", 12f, theme.text), margin = 2)
        return frame(
            "История",
            "Очистить" to { calcHistory.clear(); ime.openPanel("calc") },
            "Назад" to { showHistory = false; ime.openPanel("calc") },
            backspace = false,
            body = ScrollView(context).apply { addView(list) }
        )
    }

    // ── Редактирование ───────────────────────────────────────────

    fun refreshCounter() {
        val c = ime.connection() ?: return
        val selected = c.getSelectedText(0)?.length ?: 0
        val before = c.getTextBeforeCursor(100_000, 0)?.length ?: 0
        val after = c.getTextAfterCursor(100_000, 0)?.length ?: 0
        counter?.text = "Символов: ${before + after + selected}" + if (selected > 0) " · выделено: $selected" else ""
    }

    private fun editPanel(): View {
        val body = context.column(4)
        val info = context.label("", 13f, ime.theme().text)
        counter = info
        body.add(info)
        fun line(vararg keys: Pair<String, () -> Unit>) {
            val r = context.row()
            keys.forEach { (name, action) -> r.add(context.chip(name) { action() }, 0, context.dp(42), 1f, 2) }
            body.add(r)
        }
        fun menu(id: Int) { ime.connection()?.performContextMenuAction(id) }
        fun move(code: Int) = ime.sendKey(code, selecting)
        line("←" to { move(KeyEvent.KEYCODE_DPAD_LEFT) }, "↑" to { move(KeyEvent.KEYCODE_DPAD_UP) },
            "↓" to { move(KeyEvent.KEYCODE_DPAD_DOWN) }, "→" to { move(KeyEvent.KEYCODE_DPAD_RIGHT) })
        line("⇤ Начало" to { move(KeyEvent.KEYCODE_MOVE_HOME) }, (if (selecting) "✓ Выделение" else "Выделять") to { selecting = !selecting; ime.openPanel("edit") },
            "Конец ⇥" to { move(KeyEvent.KEYCODE_MOVE_END) })
        line("Всё" to { menu(AndroidR.id.selectAll) }, "Копир." to { menu(AndroidR.id.copy) },
            "Вырез." to { menu(AndroidR.id.cut) }, "Вставить" to { menu(AndroidR.id.paste) })
        line("↶ Отмена" to { menu(AndroidR.id.undo) }, "↷ Повтор" to { menu(AndroidR.id.redo) })
        val styles = context.row()
        TextTools.styles.forEach { (name, transform) ->
            styles.add(context.chip(name) {
                val c = ime.connection() ?: return@chip
                val selected = c.getSelectedText(0)?.toString()
                if (selected.isNullOrEmpty()) {
                    info.text = "Сначала выделите текст"
                } else {
                    c.commitText(transform(selected), 1)
                }
            }, Ui.WRAP, context.dp(40), margin = 2)
        }
        body.add(HorizontalScrollView(context).apply { addView(styles) })
        // Быстрые инструменты: работают с выделенным текстом, «Исправить регистр» — ещё и с последним словом.
        val quick = context.row()
        fun selectedOrNull(): String? = ime.connection()?.getSelectedText(0)?.toString()?.takeIf { it.isNotEmpty() }
        quick.add(context.chip("Aa Исправить регистр") {
            val c = ime.connection() ?: return@chip
            val selected = selectedOrNull()
            if (selected != null) {
                val fixed = CaseFix.fixText(selected)
                if (fixed == selected) info.text = "Регистр уже в порядке" else c.commitText(fixed, 1)
            } else {
                val before = c.getTextBeforeCursor(64, 0)?.toString().orEmpty()
                val word = before.takeLastWhile { it.isLetter() || it == '\'' || it == '-' }
                val fixed = CaseFix.fixWord(word)
                if (word.isEmpty() || fixed == word) info.text = "Нечего исправлять"
                else { c.deleteSurroundingText(word.length, 0); c.commitText(fixed, 1) }
            }
        }, Ui.WRAP, context.dp(40), margin = 2)
        quick.add(context.chip("Транслит") {
            val selected = selectedOrNull()
            if (selected == null) info.text = "Сначала выделите текст"
            else ime.connection()?.commitText(Translit.convert(selected), 1)
        }, Ui.WRAP, context.dp(40), margin = 2)
        quick.add(context.chip("Сумма прописью") {
            val selected = selectedOrNull()
            val words = selected?.let { NumberWords.rubles(it.trim()) }
            if (words == null) info.text = "Выделите сумму, например 1234,56"
            else ime.connection()?.commitText("$selected ($words)", 1)
        }, Ui.WRAP, context.dp(40), margin = 2)
        body.add(HorizontalScrollView(context).apply { addView(quick) })
        refreshCounter()
        return frame("Редактирование", body = ScrollView(context).apply { addView(body) })
    }

    // ── Шаблоны ──────────────────────────────────────────────────

    /** Подставляет {дата}, {время} и т. п.; буфер читается только при необходимости и не в закрытых полях. */
    private fun expandTemplate(phrase: String): String {
        if (!TemplateVars.has(phrase)) return phrase
        val clip = if (phrase.contains("{буфер}") && !ime.privateField && !prefs[S.incognito]) {
            runCatching {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
            }.getOrDefault("")
        } else ""
        return TemplateVars.expand(phrase, java.time.LocalDateTime.now(), clip)
    }

    private fun templatePanel(): View {
        val list = context.column(4)
        Lines.parse(prefs[S.templates]).forEach { phrase ->
            list.add(context.chip(phrase) { ime.insert(expandTemplate(phrase)) }.apply { gravity = Gravity.START }, margin = 3)
        }
        return frame("Шаблоны и быстрые ответы",
            "＋" to {
                // Новый шаблон берётся из выделенного текста или из буфера обмена.
                val clip: ClipData? = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                val text = (ime.connection()?.getSelectedText(0)?.toString()?.takeIf { it.isNotBlank() }
                    ?: clip?.getItemAt(0)?.text?.toString())?.replace('\n', ' ')?.trim()?.take(500)
                if (!text.isNullOrEmpty() && !ime.privateField) {
                    settings.set(S.templates, Lines.push(prefs[S.templates], text, 100), quiet = true)
                    ime.openPanel("templates")
                }
            },
            "Изменить" to { ime.openApp("tools") },
            body = ScrollView(context).apply { addView(list) })
    }

    // ── Размер и режимы ──────────────────────────────────────────

    private fun sizePanel(): View {
        val body = context.column(4)
        val size = context.row()
        size.add(context.chip("− Ниже") { settings.set(S.height, (prefs[S.height] - 5).coerceAtLeast(S.height.min)) }, 0, context.dp(44), 1f, 2)
        size.add(context.label("${prefs[S.height]}%", 16f, ime.theme().text).apply { gravity = Gravity.CENTER }, 0, Ui.WRAP, 1f)
        size.add(context.chip("+ Выше") { settings.set(S.height, (prefs[S.height] + 5).coerceAtMost(S.height.max)) }, 0, context.dp(44), 1f, 2)
        body.add(size)
        val letters = context.row()
        letters.add(context.chip("− Буквы") { settings.set(S.fontSize, (prefs[S.fontSize] - 10).coerceAtLeast(S.fontSize.min)) }, 0, context.dp(44), 1f, 2)
        letters.add(context.label("${prefs[S.fontSize]}%", 16f, ime.theme().text).apply { gravity = Gravity.CENTER }, 0, Ui.WRAP, 1f)
        letters.add(context.chip("+ Буквы") { settings.set(S.fontSize, (prefs[S.fontSize] + 10).coerceAtMost(S.fontSize.max)) }, 0, context.dp(44), 1f, 2)
        body.add(letters)
        val width = context.row()
        width.add(context.chip("− Уже") { settings.set(S.kbWidth, (prefs[S.kbWidth] - 5).coerceAtLeast(S.kbWidth.min)) }, 0, context.dp(44), 1f, 2)
        width.add(context.label("Ширина ${prefs[S.kbWidth]}%", 16f, ime.theme().text).apply { gravity = Gravity.CENTER }, 0, Ui.WRAP, 1f)
        width.add(context.chip("+ Шире") { settings.set(S.kbWidth, (prefs[S.kbWidth] + 5).coerceAtMost(S.kbWidth.max)) }, 0, context.dp(44), 1f, 2)
        body.add(width)
        S.mode.choices.chunked(2).forEach { pair ->
            val line = context.row()
            pair.forEach { (id, name) -> line.add(context.chip(name, prefs[S.mode] == id) { settings.set(S.mode, id) }, 0, context.dp(44), 1f, 2) }
            body.add(line)
        }
        listOf(S.incognito, S.powerSave, S.gameMode).forEach { t ->
            body.add(context.chip((if (prefs[t]) "✓ " else "") + t.label, prefs[t]) { settings.set(t, !prefs[t]) }, margin = 2)
        }
        return frame("Размер и режимы", body = ScrollView(context).apply { addView(body) })
    }

    private companion object {
        const val OPAQUE = 0xFF000000.toInt()
    }
}
