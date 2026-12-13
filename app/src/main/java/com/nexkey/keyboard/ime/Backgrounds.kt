package com.nexkey.keyboard.ime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import java.io.File

/** Фоновое изображение: загружается один раз и кэшируется. Размытие — уменьшением и сглаживанием. */
object Backgrounds {
    private var key = ""
    private var cached: Bitmap? = null

    fun load(context: Context, prefs: Prefs): Bitmap? {
        val name = prefs[S.bgImage]
        val blur = prefs[S.bgBlur]
        val wanted = "$name|$blur"
        if (wanted == key) return cached
        key = wanted
        cached = null
        if (name.isEmpty()) return null
        val file = File(context.filesDir, "bg.jpg")
        if (!file.exists()) return null
        val bitmap = BitmapFactory.decodeFile(file.path) ?: return null
        cached = if (blur == 0) bitmap else {
            val factor = 1f + blur / 100f * 23f
            val w = (bitmap.width / factor).toInt().coerceAtLeast(8)
            val h = (bitmap.height / factor).toInt().coerceAtLeast(8)
            val small = Bitmap.createScaledBitmap(bitmap, w, h, true)
            Bitmap.createScaledBitmap(small, (w * factor / 2).toInt().coerceAtLeast(8), (h * factor / 2).toInt().coerceAtLeast(8), true)
        }
        return cached
    }
}
