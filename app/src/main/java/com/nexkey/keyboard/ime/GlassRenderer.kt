package com.nexkey.keyboard.ime

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.nexkey.keyboard.core.Theme
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.cos

/** Имитация Liquid Glass: прозрачность, преломление фона темы, блики, светящиеся грани и толщина стекла. */
class GlassRenderer(private val density: Float) {
    var theme: Theme = Theme.presets[0]
        private set
    var background: Bitmap? = null
    var dim = .35f
    var simple = false

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val refract = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()
    private val src = Rect()
    private val matrix = Matrix()
    private val path = Path()
    private var refractShader: BitmapShader? = null
    private var backShader: Shader? = null
    private var glossShader: Shader? = null
    private var bodyShader: Shader? = null
    private val hsv = floatArrayOf(0f, .85f, 1f)
    private var time = 0L
    private var sweepShader: Shader? = null
    private var width = 0f
    private var height = 0f

    fun setup(theme: Theme, w: Int, h: Int) {
        this.theme = theme
        width = w.toFloat()
        height = h.toFloat()
        backShader = LinearGradient(0f, 0f, width * .4f, height, theme.bg1, theme.bg2, Shader.TileMode.CLAMP)
        glossShader = LinearGradient(0f, 0f, 0f, 1f,
            intArrayOf(Color.WHITE, 0x33FFFFFF, 0x00FFFFFF, 0x22FFFFFF), floatArrayOf(0f, .42f, .62f, 1f), Shader.TileMode.CLAMP)
        bodyShader = LinearGradient(0f, 0f, 0f, 1f,
            intArrayOf(0x66FFFFFF, 0x00FFFFFF, 0x00000000, 0x55000000), floatArrayOf(0f, .35f, .55f, 1f), Shader.TileMode.CLAMP)
        sweepShader = LinearGradient(0f, 0f, width * .35f, 0f, intArrayOf(0, 0x24FFFFFF, 0), null, Shader.TileMode.CLAMP)
        refractShader = background?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    }

    private fun alpha(color: Int, a: Float): Int =
        Color.argb((a * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /** Центрирует изображение с обрезкой. */
    private fun cover(bitmap: Bitmap) {
        val scale = max(width / bitmap.width, height / bitmap.height)
        val sw = (width / scale).toInt()
        val sh = (height / scale).toInt()
        src.set((bitmap.width - sw) / 2, (bitmap.height - sh) / 2, (bitmap.width + sw) / 2, (bitmap.height + sh) / 2)
    }

    fun drawBackground(c: Canvas, now: Long, motion: Boolean) {
        val time = if (motion) now else 0L
        this.time = time
        val bitmap = background
        paint.style = Paint.Style.FILL
        if (bitmap != null) {
            cover(bitmap)
            box.set(0f, 0f, width, height)
            c.drawBitmap(bitmap, src, box, image)
            paint.shader = null
            paint.color = alpha(Color.BLACK, dim)
            c.drawRect(box, paint)
        } else {
            paint.color = Color.BLACK
            paint.shader = backShader
            c.drawRect(0f, 0f, width, height, paint)
            paint.shader = null
        }
        if (!simple) {
            // Мягкие пятна света, преломляющиеся сквозь стекло.
            val drift = if (motion) sin(time / 2600.0).toFloat() * width * .06f else 0f
            paint.color = alpha(theme.glow, .10f)
            c.drawCircle(width * .18f + drift, height * .25f, height * .55f, paint)
            paint.color = alpha(theme.glow, .07f)
            c.drawCircle(width * .84f - drift, height * .85f, height * .65f, paint)
            drawPattern(c, if (motion) time else 0L)
        }
        if (motion && !simple) {
            val x = ((time % 7000L) / 7000f) * width * 1.8f - width * .4f
            c.save()
            c.translate(x, 0f)
            paint.color = Color.BLACK
            paint.shader = sweepShader
            c.drawRect(0f, 0f, width * .35f, height, paint)
            paint.shader = null
            c.restore()
        }
    }

    /** Мягкое пятно света: несколько вложенных кругов с растущей прозрачностью. */
    private fun soft(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        paint.style = Paint.Style.FILL
        for (i in 0 until 5) {
            paint.color = alpha(color, a * .22f)
            c.drawCircle(x, y, r * (1f - i * .18f), paint)
        }
    }

    private fun drawPattern(c: Canvas, time: Long) {
        when (theme.pattern) {
            "stars", "snow" -> {
                val snow = theme.pattern == "snow"
                paint.color = alpha(Color.WHITE, .4f)
                for (i in 0 until 40) {
                    val x = ((i * 97 + 13) % 101) / 101f * width
                    var y = ((i * 57 + 7) % 89) / 89f * height
                    if (snow) y = (y + (time / (24f + i % 5 * 7))) % height
                    else paint.color = alpha(Color.WHITE, .2f + .3f * (.5f + .5f * sin(time / 700f + i)))
                    c.drawCircle(x, y, (1 + i % 3) * .6f * density, paint)
                }
            }
            "rain" -> {
                for (i in 0 until 26) {
                    val x = (i + .5f) * width / 26
                    val y = (((i * 53) % 97) / 97f * height + time / (8f + i % 4 * 3)) % (height * 1.3f)
                    for (k in 0 until 5) {
                        paint.color = alpha(theme.glow, .30f - k * .05f)
                        c.drawRect(x, y - k * height * .05f - height * .05f, x + 1.6f * density, y - k * height * .05f, paint)
                    }
                    paint.color = alpha(Color.WHITE, .5f)
                    c.drawRect(x, y, x + 1.6f * density, y + 3 * density, paint)
                }
            }
            "aurora" -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = height * .13f
                for (k in 0..2) {
                    paint.color = alpha(if (k == 1) 0xFF8B5CF6.toInt() else theme.glow, .10f)
                    val phase = time / 3000f + k * 2f
                    path.rewind()
                    path.moveTo(0f, height * (.2f + k * .27f))
                    path.cubicTo(width * .3f, height * (.05f + k * .3f + .1f * sin(phase)),
                        width * .7f, height * (.45f + k * .2f - .1f * sin(phase)), width, height * (.15f + k * .3f))
                    c.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
            }
            "orbs" -> {
                val d = time / 4000f
                soft(c, width * (.2f + .1f * sin(d)), height * .3f, height * .95f, theme.glow, .55f)
                soft(c, width * (.75f + .1f * cos(d * 1.3f)), height * .75f, height * 1.05f, 0xFFA78BFA.toInt(), .5f)
                soft(c, width * (.5f + .15f * sin(d * .7f + 2f)), height * .15f, height * .75f, 0xFF34D399.toInt(), .35f)
            }
            "grid" -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = density
                paint.color = alpha(theme.glow, .28f)
                val top = height * .22f
                for (j in -7..7) c.drawLine(width / 2f + j * width * .02f, top, width / 2f + j * width * .12f, height, paint)
                val shift = (time % 2400L) / 2400f
                for (i in 0 until 6) {
                    val p = (i + shift) / 6f
                    val y = top + (height - top) * p * p
                    paint.color = alpha(theme.glow, .12f + .25f * p)
                    c.drawLine(0f, y, width, y, paint)
                }
                paint.style = Paint.Style.FILL
            }
            "bubbles" -> {
                for (i in 0 until 16) {
                    val x = ((i * 73 + 11) % 97) / 97f * width + sin(time / 900f + i) * 6 * density
                    val y = height + 20 - ((time / (12f + i % 5 * 4) + i * 53) % (height + 40))
                    val r = (2f + i % 4 * 1.6f) * density
                    paint.style = Paint.Style.FILL
                    paint.color = alpha(Color.WHITE, .06f)
                    c.drawCircle(x, y, r, paint)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = density
                    paint.color = alpha(Color.WHITE, .3f)
                    c.drawCircle(x, y, r, paint)
                }
                paint.style = Paint.Style.FILL
            }
            "embers" -> {
                for (i in 0 until 22) {
                    val x = ((i * 61 + 5) % 89) / 89f * width + sin(time / 700f + i * 2f) * 8 * density
                    val p = ((time / (18f + i % 4 * 6) + i * 41) % (height + 30)) / (height + 30)
                    paint.color = alpha(if (i % 3 == 0) 0xFFFFC857.toInt() else theme.glow, .75f * (1f - p))
                    c.drawCircle(x, height - p * (height + 10), (1f + i % 3) * density * (1f - p * .5f), paint)
                }
            }
            "waves" -> {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f * density
                for (k in 0..2) {
                    paint.color = alpha(if (k == 1) 0xFFC084FC.toInt() else theme.glow, .16f)
                    path.rewind()
                    for (i in 0..16) {
                        val x = width * i / 16f
                        val y = height * (.35f + k * .22f) + sin(i * .7f + time / 900f + k * 1.7f) * height * .07f
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    c.drawPath(path, paint)
                }
                paint.style = Paint.Style.FILL
            }
            "dots" -> {
                paint.color = alpha(theme.glow, .16f)
                val step = 18 * density
                var y = step / 2
                var row = 0
                while (y < height) {
                    var x = if (row % 2 == 0) step / 2 else step
                    while (x < width) { c.drawCircle(x, y, 1.6f * density, paint); x += step }
                    y += step; row++
                }
            }
            "shimmer" -> {
                val x = ((time % 4500L) / 4500f) * width * 1.6f - width * .3f
                val w = width * .14f
                val skew = height * .5f
                path.rewind()
                path.moveTo(x, 0f); path.lineTo(x + w, 0f); path.lineTo(x + w - skew, height); path.lineTo(x - skew, height); path.close()
                paint.color = alpha(0xFFFFE9A8.toInt(), .13f)
                c.drawPath(path, paint)
                soft(c, width * .5f, height * 1.1f, height * 1.1f, theme.glow, .3f)
            }
            "sun" -> {
                soft(c, width * .5f, height * 1.05f, height * 1.0f, 0xFFFFB86B.toInt(), .7f)
                soft(c, width * .5f, height * 1.05f, height * .55f, 0xFFFFE8B5.toInt(), .6f)
            }
        }
    }

    /** Цвет контура: обычный, пульсирующий или радужный бег. */
    private fun rimColor(r: RectF, a: Float): Int = when {
        simple -> alpha(theme.glow, a)
        theme.outline == "rgb" -> {
            hsv[0] = (r.centerX() / width * 360f + time / 12f) % 360f
            alpha(Color.HSVToColor(hsv), max(a, .75f))
        }
        theme.outline == "pulse" -> alpha(theme.glow, a * (.55f + .45f * sin(time / 450f + r.centerX() / width * 6f)))
        else -> alpha(theme.glow, a)
    }

    val animatedOutline: Boolean get() = !simple && theme.outline != "static"

    /** Тело клавиши без подписи. pressed 0..1. */
    fun drawKey(c: Canvas, r: RectF, fill: Int, pressed: Boolean, extraGlow: Float) {
        val t = theme
        val corner = t.radius * density
        val a = t.keyAlpha / 100f
        paint.shader = null
        paint.style = Paint.Style.FILL
        // Тень и толщина стекла.
        if (t.shadow > 0 && !pressed) {
            paint.color = alpha(Color.BLACK, t.shadow / 100f * .55f)
            box.set(r.left, r.top + 2.5f * density, r.right, r.bottom + 2.5f * density)
            c.drawRoundRect(box, corner, corner, paint)
        }
        paint.color = alpha(fill, if (pressed) (a + .22f).coerceAtMost(1f) else a)
        c.drawRoundRect(r, corner, corner, paint)

        val bitmap = background
        val shader = refractShader
        if (!simple && bitmap != null && shader != null && a < .95f) {
            // Преломление: под стеклом фон чуть увеличен и смещён.
            cover(bitmap)
            val scale = width / src.width()
            matrix.setScale(scale, scale)
            matrix.preTranslate(-src.left.toFloat(), -src.top.toFloat())
            matrix.postScale(1.08f, 1.08f, r.centerX(), r.centerY())
            shader.setLocalMatrix(matrix)
            refract.shader = shader
            refract.alpha = ((1f - a) * 120).toInt()
            c.drawRoundRect(r, corner, corner, refract)
        }

        if (!simple && t.keyGradient > 0) {
            // Объём: свет сверху, тень снизу.
            matrix.setScale(1f, r.height())
            matrix.postTranslate(0f, r.top)
            bodyShader?.setLocalMatrix(matrix)
            paint.shader = bodyShader
            paint.color = Color.BLACK
            paint.alpha = (t.keyGradient * 2.55f * (if (pressed) .5f else 1f)).toInt().coerceIn(0, 255)
            c.drawRoundRect(r, corner, corner, paint)
            paint.shader = null
        }

        if (!simple && t.gloss > 0) {
            // Блик сдвигается при нажатии — «деформация» стекла.
            matrix.setScale(1f, r.height() * if (pressed) .72f else 1f)
            matrix.postTranslate(0f, r.top + if (pressed) r.height() * .24f else 0f)
            glossShader?.setLocalMatrix(matrix)
            paint.shader = glossShader
            paint.color = Color.BLACK
            paint.alpha = (t.gloss * .85f).toInt()
            c.drawRoundRect(r, corner, corner, paint)
            paint.shader = null
        }

        val rim = t.border / 100f
        val shine = max(extraGlow, if (pressed) 1f else 0f)
        if (rim > 0f || shine > 0f) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (1f + shine) * density
            paint.color = rimColor(r, (rim * .6f + shine * .7f).coerceAtMost(1f))
            c.drawRoundRect(r, corner, corner, paint)
            if (!simple && rim > 0f) {
                paint.strokeWidth = density
                paint.color = alpha(Color.WHITE, rim * .5f)
                c.drawLine(r.left + corner, r.top + density, r.right - corner, r.top + density, paint)
            }
            paint.style = Paint.Style.FILL
        }
    }
}
