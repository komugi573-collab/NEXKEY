package com.nexkey.keyboard.ime

import android.app.ActivityManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import com.nexkey.keyboard.core.Effect
import com.nexkey.keyboard.core.Key
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.Language
import com.nexkey.keyboard.core.Languages
import com.nexkey.keyboard.core.Theme
import kotlin.math.abs
import kotlin.math.min

enum class ShiftState { OFF, ON, LOCK }

interface KeyboardListener {
    fun onChar(text: String)
    fun onKey(kind: KeyKind)
    fun onDelete()
    fun onCursor(step: Int) {}
    fun onSelectWords(count: Int) {}
    fun onDeleteSelection() {}
    fun onLangLong() {}
    fun onSwitchLanguage() {}
    /** Кнопки сбоку в режиме для одной руки: «standard» вернуть обычный вид, «left»/«right» — сменить сторону. */
    fun onSetMode(mode: String) {}
}

/** Клавиатура целиком рисуется на Canvas: мультитач, долгое нажатие, жесты, эффекты и TalkBack. */
class KeyboardView(context: Context, private val feedback: Feedback) : View(context) {
    private class Box(val key: Key, val rect: RectF)

    private enum class Mode { NORMAL, POPUP, SPACE_DRAG, DELETE_DRAG, DONE }

    /** Кнопка в свободной зоне режима для одной руки. */
    private class SideButton(val rect: RectF, val label: String, val mode: String)

    private val sideButtons = ArrayList<SideButton>()
    private var sideTouch: Pair<Int, SideButton>? = null

    private class Touch(var box: Box, val x0: Float) {
        var mode = Mode.NORMAL
        var steps = 0
        var choice = 0
        var repeated = false
        var longPress: Runnable? = null
        var repeat: Runnable? = null
    }

    var listener: KeyboardListener? = null
    var shift = ShiftState.OFF
        set(value) { field = value; invalidate() }
    var enterLabel = ""
        set(value) { field = value; invalidate() }
    /** В защищённых полях увеличенная буква не показывается. */
    var secure = false

    private val density = resources.displayMetrics.density
    private val renderer = GlassRenderer(density)
    private val effects = EffectEngine(density)
    private var prefs = Prefs()
    private var rows: List<List<Key>> = emptyList()
    private val boxes = ArrayList<Box>()
    private val touches = HashMap<Int, Touch>()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val tmp = RectF()
    private val popupRect = RectF()
    private var motion = false
    private var effectsAllowed = true
    private var quality = 2

    init {
        isHapticFeedbackEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun dp(v: Float) = v * density

    private var fader: android.animation.ValueAnimator? = null

    /** Плавная смена темы: промежуточные цвета обновляются 12 раз за время перехода, чтобы не нагружать устройство. */
    fun fadeTo(from: Theme, to: Theme, ms: Long = 700L) {
        fader?.cancel()
        var last = -1
        fader = android.animation.ValueAnimator.ofInt(0, 12).apply {
            duration = ms
            addUpdateListener {
                val step = it.animatedValue as Int
                if (step == last) return@addUpdateListener
                last = step
                renderer.setup(if (step >= 12) to else Theme.blend(from, to, step / 12f), width.coerceAtLeast(1), height.coerceAtLeast(1))
                invalidate()
            }
            start()
        }
    }

    fun configure(prefs: Prefs, theme: Theme, background: Bitmap?) {
        fader?.cancel()
        this.prefs = prefs
        val reduced = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        val saving = prefs[S.powerSave]
        quality = if (saving) 0 else when (prefs[S.quality]) {
            "low" -> 0
            "medium" -> 1
            "high" -> 2
            "ultra" -> 3
            else -> {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                if (am.isLowRamDevice) 0 else if (am.memoryClass < 192) 1 else 2
            }
        }
        effectsAllowed = !reduced
        motion = prefs[S.glassMotion] && !reduced && quality >= 2
        effects.configure(prefs, quality)
        effects.clear()
        renderer.background = background
        renderer.dim = prefs[S.bgDim] / 100f
        renderer.simple = quality == 0
        renderer.setup(theme, width.coerceAtLeast(1), height.coerceAtLeast(1))
        text.typeface = if (prefs[S.fontBold]) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        requestLayout()
        place()
        invalidate()
    }

    /** Язык раскладки: от него зависит регистр (например, турецкая «İ»). */
    var language: Language = Languages.of("ru")

    fun setRows(value: List<List<Key>>) {
        cancelAll()
        rows = value
        place()
        invalidate()
    }

    // ── Размеры ──────────────────────────────────────────────────

    fun desiredHeight(): Int {
        val config = resources.configuration
        val tablet = config.smallestScreenWidthDp >= 600
        val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
        var row = if (tablet) 60f else if (landscape) 40f else 52f
        row *= prefs[S.height] / 100f
        if (prefs[S.mode] == "compact") row *= .82f
        val count = if (prefs[S.numberRow]) 4.6f else 4f
        val lift = if (prefs[S.mode] == "float") 44f else 0f
        // Клавиатура не занимает больше 55% высоты экрана, чтобы приложение оставалось видно.
        return min(dp(row * count + 8f + lift).toInt(), (resources.displayMetrics.heightPixels * .55f).toInt())
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), desiredHeight())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        renderer.setup(renderer.theme, w.coerceAtLeast(1), h.coerceAtLeast(1))
        place()
    }

    private fun place() {
        boxes.clear()
        sideButtons.clear()
        sideTouch = null
        if (width == 0 || rows.isEmpty()) return
        val gap = dp(prefs[S.keyGap].toFloat())
        val mode = prefs[S.mode]
        // Ширина из настроек; узкие режимы дополнительно ограничивают её и сдвигают к краю.
        var content = width * prefs[S.kbWidth] / 100f
        var left = (width - content) / 2
        when (mode) {
            "left" -> { content = minOf(content, width * .82f); left = 0f }
            "right" -> { content = minOf(content, width * .82f); left = width - content }
            "float" -> { content = minOf(content, width * .8f); left = (width - content) / 2 }
        }
        // В режимах «слева»/«справа» в свободной зоне — кнопки: сменить сторону и вернуть обычный вид.
        if ((mode == "left" || mode == "right") && width - content >= dp(44f)) {
            val zoneLeft = if (mode == "left") content else 0f
            val zoneRight = if (mode == "left") width.toFloat() else left
            val size = minOf(dp(46f), zoneRight - zoneLeft - dp(8f), (height - dp(16f)) / 2f)
            val cx = (zoneLeft + zoneRight) / 2
            val top = dp(8f)
            sideButtons.add(SideButton(RectF(cx - size / 2, top, cx + size / 2, top + size), "⇄", if (mode == "left") "right" else "left"))
            sideButtons.add(SideButton(RectF(cx - size / 2, top + size + dp(8f), cx + size / 2, top + size * 2 + dp(8f)), "⤢", "standard"))
        }
        val split = if (mode == "split" && width >= dp(520f)) content * .2f else 0f
        val bottom = dp(4f) + if (mode == "float") dp(44f) else 0f
        val rowHeight = (height - dp(4f) - bottom) / rows.size
        rows.forEachIndexed { index, row ->
            val total = row.sumOf { it.weight.toDouble() }.toFloat()
            val unit = (content - split - gap) / total
            var weight = 0f
            val top = dp(4f) + index * rowHeight
            for (key in row) {
                val start = weight
                weight += key.weight
                var x1 = left + gap / 2 + start * unit
                var x2 = left + gap / 2 + weight * unit
                if (split > 0f) {
                    if (start >= total / 2 - .01f) x1 += split
                    if (weight > total / 2 + .01f) x2 += split
                }
                if (key.kind != KeyKind.SPACER) {
                    boxes.add(Box(key, RectF(x1 + gap / 2, top + gap / 2, x2 - gap / 2, top + rowHeight - gap / 2)))
                }
            }
        }
    }

    // ── Отрисовка ────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val theme = renderer.theme
        renderer.drawBackground(canvas, now, motion)
        val corner = dp(theme.radius.toFloat())
        for (box in boxes) {
            val pressed = touches.values.any { it.box === box && it.mode != Mode.DONE }
            val fill = when (box.key.kind) {
                KeyKind.CHAR -> theme.key
                KeyKind.SPACE -> theme.space
                else -> theme.func
            }
            shaped(box, now, pressed)
            renderer.drawKey(canvas, tmp, fill, pressed, effects.neighbourGlow(box.rect, now))
        }
        effects.draw(canvas, corner, now)
        for (box in boxes) drawLabel(canvas, box)
        for (b in sideButtons) {
            val held = sideTouch?.second === b
            renderer.drawKey(canvas, b.rect, theme.func, held, 0f)
            text.color = theme.text
            text.alpha = 255
            center(canvas, b.label, b.rect, min(b.rect.height() * .5f, dp(24f)))
        }
        drawPopup(canvas)
        if (effects.hasActive) postInvalidateOnAnimation()
        else if (motion && isShown) postInvalidateDelayed(if (renderer.animatedOutline) 33L else 50L)
    }

    private fun shaped(box: Box, now: Long, pressed: Boolean) {
        var s = effects.scale(box.rect, now)
        if (pressed) s *= .95f
        tmp.set(box.rect)
        if (s != 1f) tmp.inset(box.rect.width() * (1 - s) / 2, box.rect.height() * (1 - s) / 2)
    }

    private fun display(key: Key): String =
        if (key.kind == KeyKind.CHAR && shift != ShiftState.OFF && key.label.length == 1) language.upper(key.label) else key.label

    private fun drawLabel(c: Canvas, box: Box) {
        val theme = renderer.theme
        val r = box.rect
        val key = box.key
        // Крупный шрифт (до 200%) ограничен высотой клавиши, чтобы буква не выходила за край.
        val base = min(min(r.height() * .46f, dp(26f)) * prefs[S.fontSize] / 100f, r.height() * .78f)
        val isDigit = key.label.length == 1 && key.label[0].isDigit()
        text.color = if (isDigit) theme.digit else theme.text
        when (key.kind) {
            KeyKind.SHIFT, KeyKind.DELETE, KeyKind.LANG -> drawIcon(c, key.kind, r, min(r.height(), r.width()) * .22f, theme.text)
            KeyKind.ENTER ->
                if (enterLabel.isEmpty()) drawIcon(c, key.kind, r, min(r.height(), r.width()) * .22f, theme.text)
                else center(c, enterLabel, r, base * .62f)
            KeyKind.SPACE -> { text.alpha = 160; center(c, key.label, r, base * .6f) }
            KeyKind.CHAR -> {
                center(c, display(key), r, if (key.label.length > 1) base * .7f else base)
                if (prefs[S.hints] && key.alts.isNotEmpty() && r.height() > dp(30f)) {
                    text.textSize = base * .45f
                    text.alpha = 130
                    c.drawText(key.alts[0].take(2), r.right - dp(7f), r.top + base * .52f, text)
                }
            }
            else -> center(c, key.label, r, base * .68f)
        }
    }

    private fun center(c: Canvas, label: String, r: RectF, size: Float) {
        text.textSize = size
        val wide = text.measureText(label)
        if (wide > r.width() * .92f) text.textSize = size * r.width() * .92f / wide
        c.drawText(label, r.centerX(), r.centerY() - (text.descent() + text.ascent()) / 2, text)
    }

    private fun drawIcon(c: Canvas, kind: KeyKind, r: RectF, s: Float, color: Int) {
        val x = r.centerX()
        val y = r.centerY()
        line.color = color
        line.strokeWidth = dp(1.8f)
        line.style = Paint.Style.STROKE
        line.strokeJoin = Paint.Join.ROUND
        line.strokeCap = Paint.Cap.ROUND
        path.rewind()
        when (kind) {
            KeyKind.SHIFT -> {
                path.moveTo(x, y - s); path.lineTo(x + s, y); path.lineTo(x + s * .48f, y)
                path.lineTo(x + s * .48f, y + s * .75f); path.lineTo(x - s * .48f, y + s * .75f)
                path.lineTo(x - s * .48f, y); path.lineTo(x - s, y); path.close()
                if (shift != ShiftState.OFF) line.style = Paint.Style.FILL_AND_STROKE
                c.drawPath(path, line)
                if (shift == ShiftState.LOCK) c.drawLine(x - s * .7f, y + s * 1.2f, x + s * .7f, y + s * 1.2f, line)
            }
            KeyKind.DELETE -> {
                path.moveTo(x - s * 1.3f, y); path.lineTo(x - s * .55f, y - s * .75f); path.lineTo(x + s * 1.2f, y - s * .75f)
                path.lineTo(x + s * 1.2f, y + s * .75f); path.lineTo(x - s * .55f, y + s * .75f); path.close()
                path.moveTo(x - s * .1f, y - s * .32f); path.lineTo(x + s * .6f, y + s * .32f)
                path.moveTo(x + s * .6f, y - s * .32f); path.lineTo(x - s * .1f, y + s * .32f)
                c.drawPath(path, line)
            }
            KeyKind.ENTER -> {
                path.moveTo(x + s, y - s * .7f); path.lineTo(x + s, y + s * .2f); path.lineTo(x - s, y + s * .2f)
                path.moveTo(x - s * .45f, y - s * .35f); path.lineTo(x - s, y + s * .2f); path.lineTo(x - s * .45f, y + s * .75f)
                c.drawPath(path, line)
            }
            else -> {
                c.drawCircle(x, y, s, line)
                tmp.set(x - s * .45f, y - s, x + s * .45f, y + s)
                c.drawOval(tmp, line)
                c.drawLine(x - s, y, x + s, y, line)
            }
        }
    }

    private fun options(box: Box): List<String> =
        if (shift == ShiftState.OFF) box.key.alts else box.key.alts.map { if (it.length == 1) language.upper(it) else it }

    private fun layoutPopup(box: Box, count: Int) {
        val cell = maxOf(box.rect.width().coerceAtMost(dp(48f)), dp(36f)).coerceAtMost(width.toFloat() / count)
        val w = cell * count
        val left = (box.rect.centerX() - cell / 2).coerceIn(0f, (width - w).coerceAtLeast(0f))
        val h = maxOf(box.rect.height(), dp(42f))
        popupRect.set(left, box.rect.top - h - dp(6f), left + w, box.rect.top - dp(6f))
    }

    private fun drawPopup(c: Canvas) {
        for (t in touches.values) {
            val isLetter = t.box.key.kind == KeyKind.CHAR
            val list = if (t.mode == Mode.POPUP) options(t.box)
            else if (t.mode == Mode.NORMAL && isLetter && prefs[S.popup] && !secure) listOf(display(t.box.key))
            else continue
            if (list.isEmpty()) continue
            layoutPopup(t.box, list.size)
            val theme = renderer.theme
            line.style = Paint.Style.FILL
            line.color = theme.bg2 or 0xFF000000.toInt()
            c.drawRoundRect(popupRect, dp(10f), dp(10f), line)
            val cell = popupRect.width() / list.size
            if (t.mode == Mode.POPUP) {
                line.color = (theme.glow and 0x00FFFFFF) or 0x88000000.toInt()
                tmp.set(popupRect.left + t.choice * cell, popupRect.top, popupRect.left + (t.choice + 1) * cell, popupRect.bottom)
                c.drawRoundRect(tmp, dp(8f), dp(8f), line)
            }
            line.style = Paint.Style.STROKE
            line.strokeWidth = dp(1.2f)
            line.color = theme.glow
            c.drawRoundRect(popupRect, dp(10f), dp(10f), line)
            text.color = theme.text
            list.forEachIndexed { i, label ->
                tmp.set(popupRect.left + i * cell, popupRect.top, popupRect.left + (i + 1) * cell, popupRect.bottom)
                center(c, label, tmp, dp(22f))
            }
        }
    }

    // ── Касания ──────────────────────────────────────────────────

    private fun find(x: Float, y: Float): Box? {
        var best: Box? = null
        var distance = Float.MAX_VALUE
        for (b in boxes) {
            val dx = maxOf(b.rect.left - x, 0f, x - b.rect.right)
            val dy = maxOf(b.rect.top - y, 0f, y - b.rect.bottom)
            val d = dx * dx + dy * dy
            if (d < distance) { best = b; distance = d }
        }
        return if (distance <= dp(24f) * dp(24f)) best else null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val index = event.actionIndex
        // Внутри прокручиваемого экрана приложения свайпы принадлежат клавиатуре.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN ->
                down(event.getPointerId(index), event.getX(index), event.getY(index))
            MotionEvent.ACTION_MOVE ->
                for (i in 0 until event.pointerCount) move(event.getPointerId(i), event.getX(i), event.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(event.getPointerId(index))
            MotionEvent.ACTION_CANCEL -> cancelAll()
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        sideButtons.firstOrNull { it.rect.contains(x, y) }?.let {
            sideTouch = id to it
            invalidate()
            return
        }
        // Быстрый набор: предыдущая буква вводится в момент касания следующей, порядок сохраняется.
        for (t in touches.values.toList()) {
            val kind = t.box.key.kind
            if (t.mode == Mode.NORMAL && (kind == KeyKind.CHAR || kind == KeyKind.SPACE)) {
                stopTimers(t)
                t.mode = Mode.DONE
                fire(t)
            }
        }
        val box = find(x, y) ?: return
        val touch = Touch(box, x)
        touches[id] = touch
        pressEffect(box)
        feedback.key(box.key.kind, prefs)
        when (box.key.kind) {
            KeyKind.SHIFT -> { touch.mode = Mode.DONE; listener?.onKey(KeyKind.SHIFT) }
            KeyKind.DELETE -> { if (prefs[S.repeatDelete]) {
                val repeat = object : Runnable {
                    override fun run() {
                        if (touch.mode != Mode.NORMAL) return
                        touch.repeated = true
                        listener?.onDelete()
                        postDelayed(this, 55)
                    }
                }
                touch.repeat = repeat
                postDelayed(repeat, prefs[S.longPressMs].toLong())
            } }
            else -> scheduleLongPress(touch)
        }
        invalidate()
    }

    private fun scheduleLongPress(touch: Touch) {
        val key = touch.box.key
        if (!prefs[S.longPress] || (key.alts.isEmpty() && key.kind != KeyKind.LANG)) return
        val task = Runnable {
            if (touch.mode != Mode.NORMAL) return@Runnable
            if (touch.box.key.kind == KeyKind.LANG) {
                touch.mode = Mode.DONE
                listener?.onLangLong()
            } else {
                touch.mode = Mode.POPUP
                touch.choice = 0
            }
            invalidate()
        }
        touch.longPress = task
        postDelayed(task, prefs[S.longPressMs].toLong())
    }

    private fun move(id: Int, x: Float, y: Float) {
        val t = touches[id] ?: return
        val kind = t.box.key.kind
        val dx = x - t.x0
        val swipe = if (prefs[S.gameMode]) "off" else prefs[S.spaceSwipe]
        if (kind == KeyKind.SPACE && swipe != "off" && (t.mode == Mode.NORMAL || t.mode == Mode.SPACE_DRAG)) {
            if (swipe == "cursor") {
                val steps = (dx / dp(12f)).toInt()
                if (t.mode == Mode.SPACE_DRAG || abs(steps) >= 2) {
                    stopTimers(t)
                    t.mode = Mode.SPACE_DRAG
                    if (steps != t.steps) listener?.onCursor(steps - t.steps)
                    t.steps = steps
                }
            } else if (abs(dx) > dp(44f)) {
                t.mode = Mode.SPACE_DRAG
            }
            return
        }
        if (kind == KeyKind.DELETE && prefs[S.deleteSwipe] && !prefs[S.gameMode] &&
            (t.mode == Mode.DELETE_DRAG || (t.mode == Mode.NORMAL && -dx > dp(30f)))) {
            stopTimers(t)
            t.mode = Mode.DELETE_DRAG
            val words = (-dx / dp(30f)).toInt().coerceAtLeast(0)
            if (words != t.steps) {
                t.steps = words
                listener?.onSelectWords(words)
            }
            return
        }
        if (t.mode == Mode.POPUP) {
            val count = t.box.key.alts.size
            layoutPopup(t.box, count)
            val choice = ((x - popupRect.left) / (popupRect.width() / count)).toInt().coerceIn(0, count - 1)
            if (choice != t.choice) { t.choice = choice; invalidate() }
            return
        }
        // Скольжение на соседнюю букву.
        if (t.mode == Mode.NORMAL && kind == KeyKind.CHAR) {
            val r = t.box.rect
            val slack = dp(10f)
            if (x < r.left - slack || x > r.right + slack || y < r.top - slack || y > r.bottom + slack) {
                val next = find(x, y)
                if (next != null && next.key.kind == KeyKind.CHAR) {
                    stopTimers(t)
                    t.box = next
                    scheduleLongPress(t)
                    invalidate()
                }
            }
        }
    }

    private fun up(id: Int) {
        sideTouch?.let { (touchId, button) ->
            if (touchId == id) {
                sideTouch = null
                invalidate()
                feedback.key(KeyKind.SYMBOLS, prefs)
                listener?.onSetMode(button.mode)
                return
            }
        }
        val t = touches.remove(id) ?: return
        stopTimers(t)
        when (t.mode) {
            Mode.NORMAL -> fire(t)
            Mode.POPUP -> options(t.box).getOrNull(t.choice)?.let { listener?.onChar(it) }
            Mode.SPACE_DRAG -> if (prefs[S.spaceSwipe] == "lang") listener?.onSwitchLanguage()
            Mode.DELETE_DRAG -> if (t.steps > 0) listener?.onDeleteSelection()
            Mode.DONE -> Unit
        }
        invalidate()
    }

    private fun fire(t: Touch) {
        when (t.box.key.kind) {
            KeyKind.CHAR -> listener?.onChar(display(t.box.key))
            KeyKind.DELETE -> { if (!t.repeated) listener?.onDelete() }
            else -> listener?.onKey(t.box.key.kind)
        }
    }

    private fun stopTimers(t: Touch) {
        t.longPress?.let { removeCallbacks(it) }
        t.repeat?.let { removeCallbacks(it) }
    }

    private fun cancelAll() {
        sideTouch = null
        for (t in touches.values) {
            stopTimers(t)
            if (t.mode == Mode.DELETE_DRAG) listener?.onSelectWords(0)
        }
        touches.clear()
        invalidate()
    }

    override fun onDetachedFromWindow() {
        cancelAll()
        effects.clear()
        super.onDetachedFromWindow()
    }

    // ── Эффекты ──────────────────────────────────────────────────

    private fun effectFor(key: Key): Effect {
        val group = when {
            key.kind == KeyKind.SPACE -> prefs[S.effectSpace]
            key.kind != KeyKind.CHAR -> prefs[S.effectFunc]
            key.label.all { it.isDigit() } -> prefs[S.effectDigits]
            !key.label.all { it.isLetter() } -> prefs[S.effectSymbols]
            else -> ""
        }
        return Effect.of(group.ifEmpty { prefs[S.effect] }) ?: renderer.theme.effect
    }

    private fun pressEffect(box: Box) {
        if (!effectsAllowed) return
        val now = SystemClock.uptimeMillis()
        val color = prefs[S.fxColor].takeIf { it != 0 } ?: renderer.theme.glow
        val main = effectFor(box.key)
        effects.start(main, box.rect, color, now)
        val extra = Effect.of(prefs[S.effect2])
        if (main != Effect.DISABLED && extra != null && extra != main && quality > 0) effects.start(extra, box.rect, color, now)
    }

    // ── TalkBack ─────────────────────────────────────────────────

    private var hovered = -1

    private fun spoken(key: Key): String = when (key.kind) {
        KeyKind.SHIFT -> when (shift) { ShiftState.OFF -> "Shift"; ShiftState.ON -> "Shift включён"; ShiftState.LOCK -> "Caps Lock" }
        KeyKind.DELETE -> "Удалить"
        KeyKind.SPACE -> "Пробел"
        KeyKind.ENTER -> enterLabel.ifEmpty { "Ввод" }
        KeyKind.SYMBOLS, KeyKind.SYMBOLS2 -> "Символы"
        KeyKind.LETTERS -> "Буквы"
        KeyKind.LANG -> "Сменить язык"
        KeyKind.EMOJI -> "Эмодзи"
        else -> display(key)
    }

    private fun announce(id: Int, type: Int) {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        val box = boxes.getOrNull(id) ?: return
        if (!manager.isEnabled) return
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(type)
        event.setSource(this, id)
        event.packageName = context.packageName
        event.className = "android.widget.Button"
        event.contentDescription = spoken(box.key)
        parent?.requestSendAccessibilityEvent(this, event)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        val box = find(event.x, event.y)
        val id = if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT || box == null) -1 else boxes.indexOf(box)
        if (id != hovered) {
            if (hovered >= 0) announce(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
            if (id >= 0) announce(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
            hovered = id
        }
        return true
    }

    private val provider = object : AccessibilityNodeProvider() {
        @Suppress("DEPRECATION")
        override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? {
            if (virtualViewId == HOST_VIEW_ID) {
                val info = AccessibilityNodeInfo.obtain(this@KeyboardView)
                onInitializeAccessibilityNodeInfo(info)
                for (i in boxes.indices) info.addChild(this@KeyboardView, i)
                return info
            }
            val box = boxes.getOrNull(virtualViewId) ?: return null
            val info = AccessibilityNodeInfo.obtain(this@KeyboardView, virtualViewId)
            info.packageName = context.packageName
            info.className = "android.widget.Button"
            info.setParent(this@KeyboardView)
            info.contentDescription = spoken(box.key)
            val rect = Rect()
            box.rect.roundOut(rect)
            info.setBoundsInParent(rect)
            val where = IntArray(2)
            getLocationOnScreen(where)
            rect.offset(where[0], where[1])
            info.setBoundsInScreen(rect)
            info.isEnabled = true
            info.isClickable = true
            info.isFocusable = true
            info.isVisibleToUser = true
            info.addAction(AccessibilityNodeInfo.ACTION_CLICK)
            info.addAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
            return info
        }

        override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            val box = boxes.getOrNull(virtualViewId) ?: return false
            return when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> {
                    feedback.key(box.key.kind, prefs)
                    if (box.key.kind == KeyKind.SHIFT) listener?.onKey(KeyKind.SHIFT) else fire(Touch(box, 0f))
                    announce(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
                    true
                }
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                    announce(virtualViewId, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                    true
                }
                else -> false
            }
        }
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = provider
}
