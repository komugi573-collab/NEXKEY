package com.nexkey.keyboard.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class Pose(val description: String) {
    HELLO("Робот NEXKEY машет рукой"), IDLE("Робот NEXKEY"), POINT("Робот NEXKEY показывает на кнопку"),
    TYPE("Робот NEXKEY печатает"), JOY("Робот NEXKEY радуется")
}

/** Маскот: дружелюбный фиолетовый стеклянный робот, нарисованный векторами. */
class MascotView(context: Context, private val animationsEnabled: Boolean) : View(context) {
    var pose = Pose.HELLO
        set(value) {
            field = value
            contentDescription = value.description
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var reactedAt = 0L
    private val moving = animationsEnabled &&
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f

    init {
        contentDescription = pose.description
    }

    /** Короткий подскок в ответ на нажатие. */
    fun react() {
        reactedAt = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = if (moving) SystemClock.uptimeMillis() else 0L
        val t = (now % 100_000L) / 1000f
        val unit = minOf(width / 140f, height / 130f)
        val since = now - reactedAt
        val bounce = if (moving && since < 300) -sin(since / 300f * PI.toFloat()) * 8f else 0f
        val float = if (!moving) 0f else if (pose == Pose.JOY) -abs(sin(t * 5f)) * 9f else sin(t * 2f) * 2.5f
        c.save()
        c.translate(width / 2f - 70f * unit, (height - 130f * unit) / 2f)
        c.scale(unit, unit)
        // Свечение.
        paint.style = Paint.Style.FILL
        for (i in 3 downTo 1) {
            paint.color = 0x14A855F7
            c.drawCircle(70f, 62f, 34f + i * 9f, paint)
        }
        c.translate(0f, float + bounce)
        // Антенна.
        line(c, 70f, 30f, 70f, 18f, 0xFF8B5CF6.toInt(), 4f)
        paint.color = if (moving && sin(t * 3f) > 0) 0xFFF0ABFC.toInt() else 0xFFC084FC.toInt()
        c.drawCircle(70f, 15f, 6f, paint)
        // Руки.
        val wave = if (moving) sin(t * 8f) * 7f else 0f
        val tap = if (moving) abs(sin(t * 10f)) * 8f else 0f
        val arm = 0xFF7C3AED.toInt()
        when (pose) {
            Pose.HELLO -> { line(c, 40f, 90f, 27f, 104f, arm, 9f); line(c, 100f, 90f, 120f + wave * .5f, 62f - abs(wave) * .5f, arm, 9f) }
            Pose.POINT -> { line(c, 40f, 90f, 27f, 104f, arm, 9f); line(c, 100f, 92f, 126f + wave * .4f, 112f, arm, 9f) }
            Pose.TYPE -> { line(c, 42f, 92f, 52f, 112f - tap, arm, 9f); line(c, 98f, 92f, 88f, 104f + tap, arm, 9f) }
            Pose.JOY -> { line(c, 40f, 90f, 18f, 62f, arm, 9f); line(c, 100f, 90f, 122f, 62f, arm, 9f) }
            Pose.IDLE -> { line(c, 40f, 90f, 28f, 106f, arm, 9f); line(c, 100f, 90f, 112f, 106f, arm, 9f) }
        }
        // Корпус и голова из «стекла».
        glass(c, 46f, 84f, 94f, 116f, 12f)
        glass(c, 30f, 30f, 110f, 82f, 22f)
        paint.style = Paint.Style.FILL
        paint.color = 0xFF160D2E.toInt()
        box.set(40f, 42f, 100f, 70f)
        c.drawRoundRect(box, 13f, 13f, paint)
        // Глаза: моргание раз в несколько секунд.
        val blink = moving && now % 3400L < 130L
        paint.color = 0xFF7DD3FC.toInt()
        for (x in floatArrayOf(56f, 84f)) {
            if (pose == Pose.JOY) {
                stroke(0xFF7DD3FC.toInt(), 3.5f)
                box.set(x - 6f, 52f, x + 6f, 64f)
                c.drawArc(box, 200f, 140f, false, paint)
                paint.style = Paint.Style.FILL
            } else {
                box.set(x - 5f, if (blink) 55f else 49f, x + 5f, if (blink) 57f else 63f)
                c.drawOval(box, paint)
            }
        }
        if (pose == Pose.TYPE) {
            paint.color = 0xFF2C2150.toInt()
            box.set(44f, 112f, 96f, 124f)
            c.drawRoundRect(box, 4f, 4f, paint)
            paint.color = 0xFFC084FC.toInt()
            for (i in 0..5) c.drawCircle(50f + i * 8f, 118f, 2.2f, paint)
        }
        c.restore()
        if (moving && isShown) postInvalidateDelayed(33)
    }

    private fun stroke(color: Int, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = width
        paint.color = color
    }

    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        stroke(color, width)
        c.drawLine(x1, y1, x2, y2, paint)
        paint.style = Paint.Style.FILL
    }

    private fun glass(c: Canvas, l: Float, t: Float, r: Float, b: Float, corner: Float) {
        box.set(l, t, r, b)
        paint.style = Paint.Style.FILL
        paint.color = 0xE67C3AED.toInt()
        c.drawRoundRect(box, corner, corner, paint)
        stroke(0xFFD8B4FE.toInt(), 2f)
        c.drawRoundRect(box, corner, corner, paint)
        stroke(0x66FFFFFF, 3f)
        c.drawLine(l + corner * .6f, t + 5f, l + (r - l) * .55f, t + 5f, paint)
        paint.style = Paint.Style.FILL
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) invalidate()
    }
}
