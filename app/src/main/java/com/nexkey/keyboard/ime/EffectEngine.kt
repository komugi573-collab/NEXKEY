package com.nexkey.keyboard.ime

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.nexkey.keyboard.core.Effect
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Рисует эффекты нажатий. Объекты берутся из фиксированного пула, а частицы
 * вычисляются по номеру и зерну, поэтому во время анимации память не выделяется.
 */
class EffectEngine(private val density: Float) {
    class Fx {
        var type = Effect.DISABLED
        val rect = RectF()
        var x = 0f
        var y = 0f
        var start = 0L
        var color = 0
        var seed = 0
        var active = false
    }

    private val pool = Array(24) { Fx() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val box = RectF()
    private val hsv = floatArrayOf(0f, .85f, 1f)
    private var counter = 0
    private var px = 0f
    private var py = 0f

    private var duration = 450f
    private var speed = 1f
    private var particles = 12
    private var radius = 1f
    private var size = 1f
    private var intensity = 1f
    private var alpha = .8f
    private var brightness = .9f
    private var glow = .6f
    private var random = false
    private var variety = true
    private val hsvIn = FloatArray(3)
    private var layers = 3

    var neighbours = true
        private set
    var hasActive = false
        private set

    fun configure(p: Prefs, quality: Int) {
        duration = p[S.fxDuration].toFloat()
        speed = p[S.fxSpeed] / 100f
        radius = p[S.fxRadius] / 100f
        size = p[S.fxSize] / 100f
        intensity = p[S.fxIntensity] / 100f
        alpha = p[S.fxAlpha] / 100f
        brightness = p[S.fxBrightness] / 100f
        glow = p[S.fxGlow] / 100f
        random = p[S.fxRandom]
        variety = p[S.fxVariety]
        neighbours = p[S.fxNeighbors] && quality > 0
        particles = min(p[S.fxParticles], intArrayOf(4, 10, 24, 40)[quality])
        layers = intArrayOf(1, 2, 3, 4)[quality]
    }

    fun clear() {
        pool.forEach { it.active = false }
        hasActive = false
    }

    fun start(type: Effect, rect: RectF, color: Int, now: Long) {
        if (type == Effect.DISABLED) return
        // Свободный слот, а если все заняты — самый старый.
        val fx = pool.firstOrNull { !it.active } ?: pool.minByOrNull { it.start } ?: return
        counter++
        fx.type = type
        fx.rect.set(rect)
        fx.x = rect.centerX()
        fx.y = rect.centerY()
        fx.start = now
        fx.seed = counter * 7919
        fx.color = if (random) hue((counter * 67f) % 360f) else if (variety) vary(color, fx.seed) else color
        fx.active = true
        hasActive = true
    }

    /** Масштаб нажатой клавиши для мягкого импульса. */
    fun scale(rect: RectF, now: Long): Float {
        for (fx in pool) {
            if (!fx.active || fx.type != Effect.SOFT_PULSE) continue
            if (fx.x == rect.centerX() && fx.y == rect.centerY()) {
                val t = progress(fx, now)
                return 1f + .12f * intensity * sin(t * PI).toFloat()
            }
        }
        return 1f
    }

    /** Подсветка соседней клавиши 0..1. */
    fun neighbourGlow(rect: RectF, now: Long): Float {
        if (!neighbours) return 0f
        var out = 0f
        for (fx in pool) {
            if (!fx.active || fx.type == Effect.MINIMAL) continue
            val dx = rect.centerX() - fx.x
            val dy = rect.centerY() - fx.y
            val reach = max(fx.rect.height(), fx.rect.width().coerceAtMost(fx.rect.height())) * 1.4f
            val d2 = dx * dx + dy * dy
            if (d2 > 1f && d2 < reach * reach) out = max(out, (1f - progress(fx, now)) * .6f)
        }
        return out
    }

    private fun progress(fx: Fx, now: Long): Float = ((now - fx.start) / duration).coerceIn(0f, 1f)

    private fun hue(h: Float): Int {
        hsv[0] = (h % 360f + 360f) % 360f
        return Color.HSVToColor(hsv)
    }

    /** Цвет темы со сдвигом оттенка в пределах ±15°: каждое нажатие выглядит чуть иначе, но остаётся в гамме темы. */
    private fun vary(color: Int, seed: Int): Int {
        Color.colorToHSV(color, hsvIn)
        if (hsvIn[1] < .12f) return color
        hsvIn[0] = ((hsvIn[0] + (rnd(seed, 3) - .5f) * 30f) % 360f + 360f) % 360f
        return Color.HSVToColor(Color.alpha(color), hsvIn)
    }

    private fun rnd(seed: Int, i: Int): Float {
        var h = seed + i * 374761393
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
    }

    private fun ink(color: Int, fade: Float, style: Paint.Style = Paint.Style.FILL, width: Float = 0f) {
        paint.style = style
        paint.strokeWidth = width * density
        val r = (Color.red(color) * brightness).toInt()
        val g = (Color.green(color) * brightness).toInt()
        val b = (Color.blue(color) * brightness).toInt()
        paint.color = Color.argb((255 * alpha * fade.coerceIn(0f, 1f)).toInt(), r, g, b)
    }

    fun draw(canvas: Canvas, corner: Float, now: Long) {
        var any = false
        for (fx in pool) {
            if (!fx.active) continue
            val t = (now - fx.start) / duration
            if (t >= 1f) {
                fx.active = false
                continue
            }
            any = true
            drawOne(canvas, fx, t.coerceAtLeast(0f), corner)
        }
        hasActive = any
    }

    /** Мягкое свечение: вложенные круги. */
    private fun halo(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        val g = .25f + glow * 1.1f
        for (i in 0 until 4) {
            ink(color, a * .11f * (i + 1) * g)
            c.drawCircle(x, y, r * (1f - i * .2f), paint)
        }
    }

    /** Точка на периметре прямоугольника, p от 0 до 1; результат в px, py. */
    private fun onEdge(r: RectF, p: Float) {
        val w = r.width()
        val h = r.height()
        val d = (p - floor(p)) * 2f * (w + h)
        when {
            d < w -> { px = r.left + d; py = r.top }
            d < w + h -> { px = r.right; py = r.top + (d - w) }
            d < 2 * w + h -> { px = r.right - (d - w - h); py = r.bottom }
            else -> { px = r.left; py = r.bottom - (d - 2 * w - h) }
        }
    }

    private fun drawOne(c: Canvas, f: Fx, t: Float, corner: Float) {
        val u = min(f.rect.height(), 64 * density)
        val s = min(t * speed, 1f)
        val e = 1f - (1f - s) * (1f - s)
        val out = 1f - t
        val reach = u * radius * 1.5f
        val dot = 2.6f * density * size
        when (f.type) {
            Effect.LIQUID_RIPPLE -> {
                halo(c, f.x, f.y, reach * .9f * e + u * .3f, f.color, out * intensity)
                for (k in 0 until layers) {
                    val p = e - k * .16f
                    if (p <= 0f) continue
                    ink(f.color, out * (1f - k * .2f) * intensity, Paint.Style.STROKE, 3.8f - k * .6f)
                    box.set(f.x - reach * p * 1.3f, f.y - reach * p * .85f, f.x + reach * p * 1.3f, f.y + reach * p * .85f)
                    c.drawOval(box, paint)
                }
                ink(f.color, out * .22f * intensity)
                c.drawCircle(f.x, f.y, reach * e * .6f, paint)
                // Капли, разлетающиеся от волны.
                ink(f.color, out * intensity)
                for (i in 0 until 6) {
                    val a = rnd(f.seed, i) * 2 * PI.toFloat()
                    val d = reach * e * (.75f + rnd(f.seed, i + 9) * .6f)
                    c.drawCircle(f.x + cos(a) * d * 1.2f, f.y + sin(a) * d * .8f, dot * (1.3f - s) * (.6f + rnd(f.seed, i + 3)), paint)
                }
            }
            Effect.NEON_GLOW -> {
                for (k in layers downTo 0) {
                    val grow = (k + 1) * 2.4f * density * (.4f + glow) * radius * (.5f + .5f * e)
                    box.set(f.rect.left - grow, f.rect.top - grow, f.rect.right + grow, f.rect.bottom + grow)
                    ink(f.color, out * intensity / (k + 1.3f), Paint.Style.STROKE, 2.6f)
                    c.drawRoundRect(box, corner + grow, corner + grow, paint)
                }
                ink(f.color, out * .3f * intensity)
                c.drawRoundRect(f.rect, corner, corner, paint)
                // Светящаяся «комета» бежит по контуру клавиши.
                val start = (f.seed % 100) / 100f
                for (j in 0 until 7) {
                    onEdge(f.rect, start + s * 1.6f - j * .035f)
                    ink(Color.WHITE, out * (1f - j / 7f) * intensity)
                    c.drawCircle(px, py, dot * (1.7f - j * .18f), paint)
                }
            }
            Effect.GLASS_PULSE -> {
                val grow = reach * .5f * e
                box.set(f.rect.left - grow, f.rect.top - grow, f.rect.right + grow, f.rect.bottom + grow)
                ink(Color.WHITE, out * .18f * intensity)
                c.drawRoundRect(box, corner + grow, corner + grow, paint)
                ink(f.color, out * intensity, Paint.Style.STROKE, 2.2f)
                c.drawRoundRect(box, corner + grow, corner + grow, paint)
                ink(Color.WHITE, out * .8f * intensity, Paint.Style.STROKE, 1.5f)
                c.drawLine(box.left + corner + grow * .3f, box.top + 3 * density, box.right - corner - grow * .3f, box.top + 3 * density, paint)
                val inner = grow * .45f
                box.set(f.rect.left - inner, f.rect.top - inner, f.rect.right + inner, f.rect.bottom + inner)
                ink(f.color, out * .5f * intensity, Paint.Style.STROKE, 1.2f)
                c.drawRoundRect(box, corner + inner, corner + inner, paint)
            }
            Effect.PARTICLES -> {
                halo(c, f.x, f.y, reach * .5f, f.color, out * intensity * .7f)
                val back = max(s - .08f, 0f)
                for (i in 0 until particles) {
                    val a = rnd(f.seed, i) * 2 * PI.toFloat()
                    val v = .6f + rnd(f.seed, i + 99) * .9f
                    val d = reach * 1.3f * e * v
                    val x = f.x + cos(a) * d
                    val y = f.y + sin(a) * d + reach * .5f * s * s
                    val db = reach * 1.3f * (1f - (1f - back) * (1f - back)) * v
                    ink(f.color, out * .55f * intensity, Paint.Style.STROKE, 1.3f)
                    c.drawLine(f.x + cos(a) * db, f.y + sin(a) * db + reach * .5f * back * back, x, y, paint)
                    ink(if (i % 4 == 0) Color.WHITE else f.color, out * intensity)
                    c.drawCircle(x, y, dot * out * (.7f + rnd(f.seed, i + 7) * .9f), paint)
                }
            }
            Effect.ELECTRIC -> {
                // Узор меняется не чаще 12 раз в секунду, чтобы не было резких мельканий.
                val frame = (t * duration / 85f).toInt()
                if (frame < 2) {
                    ink(f.color, .22f * intensity)
                    c.drawRoundRect(f.rect, corner, corner, paint)
                }
                for (i in 0 until min(particles / 2 + 2, 9)) {
                    val a = rnd(f.seed, i) * 2 * PI.toFloat()
                    path.rewind()
                    path.moveTo(f.x, f.y)
                    var bx = f.x
                    var by = f.y
                    for (k in 1..5) {
                        val d = reach * 1.3f * e * k / 5f
                        val jitter = (rnd(f.seed + frame, i * 7 + k) - .5f) * .7f
                        val x = f.x + cos(a + jitter) * d
                        val y = f.y + sin(a + jitter) * d
                        path.lineTo(x, y)
                        if (k == 3) { bx = x; by = y }
                    }
                    ink(f.color, out * .3f * intensity, Paint.Style.STROKE, 4.5f * size)
                    c.drawPath(path, paint)
                    ink(Color.WHITE, out * intensity, Paint.Style.STROKE, 1.5f * size)
                    c.drawPath(path, paint)
                    // Ответвление.
                    val side = a + (if (i % 2 == 0) .8f else -.8f)
                    c.drawLine(bx, by, bx + cos(side) * reach * .35f * e, by + sin(side) * reach * .35f * e, paint)
                }
            }
            Effect.RGB_WAVE -> {
                val r = reach * 1.35f * e
                box.set(f.x - r, f.y - r, f.x + r, f.y + r)
                for (i in 0 until 18) {
                    ink(hue(i * 20f + t * 240f), out * intensity, Paint.Style.STROKE, 4.5f)
                    c.drawArc(box, i * 20f, 21f, false, paint)
                }
                box.set(f.x - r * .6f, f.y - r * .6f, f.x + r * .6f, f.y + r * .6f)
                for (i in 0 until 12) {
                    ink(hue(i * 30f - t * 200f), out * .7f * intensity, Paint.Style.STROKE, 3f)
                    c.drawArc(box, -i * 30f, 31f, false, paint)
                }
                ink(hue(t * 360f), out * intensity, Paint.Style.STROKE, 2f)
                c.drawRoundRect(f.rect, corner, corner, paint)
            }
            Effect.WATER_DROP -> {
                val fall = min(s / .3f, 1f)
                if (fall < 1f) {
                    ink(f.color, intensity, Paint.Style.STROKE, 2f)
                    c.drawLine(f.x, f.y - u * 1.4f * (1f - fall), f.x, f.y - u * (1f - fall), paint)
                    ink(f.color, intensity)
                    c.drawCircle(f.x, f.y - u * (1f - fall), dot * 1.8f, paint)
                } else {
                    val p = min((s - .3f) / .7f, 1f)
                    ink(f.color, out * .2f * intensity)
                    box.set(f.x - reach * p, f.y - reach * p * .5f, f.x + reach * p, f.y + reach * p * .5f)
                    c.drawOval(box, paint)
                    ink(f.color, out * intensity, Paint.Style.STROKE, 2.4f)
                    c.drawOval(box, paint)
                    val q = p * .65f
                    box.set(f.x - reach * q, f.y - reach * q * .5f, f.x + reach * q, f.y + reach * q * .5f)
                    ink(f.color, out * .7f * intensity, Paint.Style.STROKE, 1.6f)
                    c.drawOval(box, paint)
                    ink(f.color, out * intensity)
                    for (i in 0 until min(particles, 10)) {
                        val a = PI.toFloat() * (1.05f + rnd(f.seed, i) * .9f)
                        val d = reach * (.4f + rnd(f.seed, i + 5) * .5f) * p
                        c.drawCircle(f.x + cos(a) * d * 1.3f, f.y + sin(a) * d + u * p * p * .6f, dot * out * 1.2f, paint)
                    }
                }
            }
            Effect.FIRE_SPARKS -> {
                halo(c, f.x, f.rect.bottom, f.rect.width() * .7f * radius, hue(18f), out * intensity)
                for (i in 0 until particles + 4) {
                    val x = f.x + (rnd(f.seed, i) - .5f) * f.rect.width() * 1.4f * radius + sin(t * 10f + i) * 3 * density
                    val rise = reach * 1.5f * e * (.4f + rnd(f.seed, i + 50) * 1.1f)
                    val y = f.rect.centerY() + u * .25f - rise
                    val r = dot * 1.5f * (1f - s) * (.6f + rnd(f.seed, i + 3))
                    ink(hue(6f + rnd(f.seed, i + 3) * 40f), out * intensity)
                    c.drawCircle(x, y, r, paint)
                    ink(hue(52f), out * .8f * intensity)
                    c.drawCircle(x, y, r * .45f, paint)
                }
            }
            Effect.SNOW -> {
                halo(c, f.x, f.y, reach * .55f, Color.WHITE, out * intensity * .6f)
                ink(Color.WHITE, out * intensity, Paint.Style.STROKE, 1.4f)
                for (i in 0 until min(particles + 4, 24)) {
                    val x = f.x + (rnd(f.seed, i) - .5f) * reach * 2.4f + sin(t * 6f + i) * 5 * density
                    val y = f.y - u * .6f + reach * 1.5f * e * (.3f + rnd(f.seed, i + 31))
                    val r = dot * 1.8f * (.5f + rnd(f.seed, i + 5))
                    c.drawLine(x - r, y, x + r, y, paint)
                    c.drawLine(x - r * .5f, y - r * .87f, x + r * .5f, y + r * .87f, paint)
                    c.drawLine(x + r * .5f, y - r * .87f, x - r * .5f, y + r * .87f, paint)
                }
            }
            Effect.GALAXY -> {
                halo(c, f.x, f.y, reach * 1.0f * e + u * .3f, f.color, out * intensity * .8f)
                for (i in 0 until particles) {
                    val a = rnd(f.seed, i) * 2 * PI.toFloat() + s * 3f
                    val d = reach * (.3f + rnd(f.seed, i + 11) * 1.0f) * (.3f + e * .8f)
                    val x = f.x + cos(a) * d
                    val y = f.y + sin(a) * d * .75f
                    val r = dot * 2f * out * (.4f + rnd(f.seed, i + 23))
                    ink(if (i % 3 == 0) Color.WHITE else f.color, out * intensity)
                    path.rewind()
                    path.moveTo(x, y - r * 2)
                    path.quadTo(x, y, x + r * 2, y)
                    path.quadTo(x, y, x, y + r * 2)
                    path.quadTo(x, y, x - r * 2, y)
                    path.quadTo(x, y, x, y - r * 2)
                    c.drawPath(path, paint)
                }
            }
            Effect.SHOCKWAVE -> {
                ink(f.color, out * .12f * intensity)
                c.drawCircle(f.x, f.y, reach * 2.1f * e, paint)
                ink(f.color, out * intensity, Paint.Style.STROKE, 2f + 8f * out)
                c.drawCircle(f.x, f.y, reach * 2.1f * e, paint)
                ink(Color.WHITE, out * .65f * intensity, Paint.Style.STROKE, 2f)
                c.drawCircle(f.x, f.y, reach * 1.65f * e, paint)
                ink(f.color, out * .4f * intensity, Paint.Style.STROKE, 3f)
                c.drawCircle(f.x, f.y, reach * 1.15f * e, paint)
            }
            Effect.PIXEL_BURST -> {
                val px2 = dot * 1.6f
                for (i in 0 until particles + 4) {
                    val dx = ((rnd(f.seed, i) - .5f) * 10).toInt() * px2 * (.4f + e) * radius * 1.4f
                    val dy = ((rnd(f.seed, i + 77) - .5f) * 10).toInt() * px2 * (.4f + e) * radius * 1.4f
                    ink(if (i % 4 == 0) Color.WHITE else f.color, out * intensity * (.5f + rnd(f.seed, i + 5) * .5f))
                    c.drawRect(f.x + dx - px2 / 2, f.y + dy - px2 / 2, f.x + dx + px2 / 2, f.y + dy + px2 / 2, paint)
                }
                ink(f.color, out * intensity, Paint.Style.STROKE, 2f)
                c.drawRect(f.rect, paint)
            }
            Effect.SOFT_PULSE -> {
                halo(c, f.x, f.y, reach * .6f, f.color, out * intensity)
                ink(f.color, out * .4f * intensity)
                c.drawRoundRect(f.rect, corner, corner, paint)
                val grow = reach * .3f * e
                box.set(f.rect.left - grow, f.rect.top - grow, f.rect.right + grow, f.rect.bottom + grow)
                ink(f.color, out * intensity, Paint.Style.STROKE, 2f)
                c.drawRoundRect(box, corner + grow, corner + grow, paint)
            }
            Effect.RAINBOW -> {
                val base = f.seed % 360 + t * 300f
                halo(c, f.x, f.y, reach * .6f, hue(base), out * intensity * .7f)
                ink(hue(base), out * .55f * intensity)
                c.drawRoundRect(f.rect, corner, corner, paint)
                for (k in 0 until layers + 1) {
                    val grow = (k + 1) * 3.2f * density * radius * e
                    box.set(f.rect.left - grow, f.rect.top - grow, f.rect.right + grow, f.rect.bottom + grow)
                    ink(hue(base + (k + 1) * 55f), out * intensity, Paint.Style.STROKE, 2.2f)
                    c.drawRoundRect(box, corner + grow, corner + grow, paint)
                }
            }
            Effect.MINIMAL -> {
                ink(f.color, out * .45f * intensity)
                c.drawRoundRect(f.rect, corner, corner, paint)
            }
            Effect.DISABLED -> Unit
        }
    }
}
