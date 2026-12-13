package com.nexkey.keyboard.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

/** Общие цвета и элементы интерфейса приложения. */
object Ui {
    const val BG = 0xFF0E0A1A.toInt()
    const val CARD = 0xFF1B1430.toInt()
    const val CHIP = 0xFF2C2150.toInt()
    const val ACCENT = 0xFFA855F7.toInt()
    const val TEXT = 0xFFF4EFFF.toInt()
    const val MUTED = 0xFFAEA3CC.toInt()
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun shape(context: Context, color: Int, radius: Int = 14, stroke: Int = 0): GradientDrawable = GradientDrawable().apply {
        setColor(color)
        cornerRadius = context.dp(radius).toFloat()
        if (stroke != 0) setStroke(context.dp(1), stroke)
    }

    fun clickable(context: Context, color: Int, radius: Int = 14, stroke: Int = 0): Drawable =
        RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), shape(context, color, radius, stroke), shape(context, -1, radius))

    fun gradient(context: Context, from: Int, to: Int, radius: Int = 14, stroke: Int = 0,
                 orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR): GradientDrawable =
        GradientDrawable(orientation, intArrayOf(from, to)).apply {
            cornerRadius = context.dp(radius).toFloat()
            if (stroke != 0) setStroke(context.dp(1), stroke)
        }

    fun clickableGradient(context: Context, from: Int, to: Int, radius: Int = 14, stroke: Int = 0): Drawable =
        RippleDrawable(ColorStateList.valueOf(0x44FFFFFF), gradient(context, from, to, radius, stroke), shape(context, -1, radius))

    /** Смешивает два цвета: t = 0 даёт a, t = 1 даёт b. */
    fun mix(a: Int, b: Int, t: Float): Int {
        fun part(shift: Int) = (((a ushr shift) and 0xFF) * (1 - t) + ((b ushr shift) and 0xFF) * t).toInt()
        return (0xFF shl 24) or (part(16) shl 16) or (part(8) shl 8) or part(0)
    }

    const val ACCENT_DARK = 0xFF6D28D9.toInt()
}

/** Лёгкое «вдавливание» при касании. */
fun View.pressable(): View {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(.97f).scaleY(.97f).setDuration(80).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }
        false
    }
    return this
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + .5f).toInt()

fun Context.column(padding: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
}

fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

fun Context.label(text: CharSequence, size: Float = 15f, color: Int = Ui.TEXT): TextView = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
    setPadding(dp(4), dp(4), dp(4), dp(4))
}

fun Context.chip(text: CharSequence, selected: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
    this.text = text
    textSize = 14f
    setTextColor(Ui.TEXT)
    gravity = Gravity.CENTER
    minHeight = dp(40)
    minWidth = dp(44)
    setPadding(dp(12), dp(6), dp(12), dp(6))
    background = if (selected) Ui.clickableGradient(context, Ui.ACCENT, Ui.ACCENT_DARK, 12)
    else Ui.clickable(context, Ui.CHIP, 12, 0x22FFFFFF)
    isClickable = true
    isFocusable = true
    setOnClickListener { onClick() }
}

fun LinearLayout.add(view: View, width: Int = Ui.MATCH, height: Int = Ui.WRAP, weight: Float = 0f, margin: Int = 0): View {
    val p = LinearLayout.LayoutParams(width, height, weight)
    val m = context.dp(margin)
    p.setMargins(m, m, m, m)
    addView(view, p)
    return view
}
