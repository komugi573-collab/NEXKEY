package com.nexkey.keyboard.core

import org.json.JSONObject

/** Тема оформления. Цвета в формате ARGB. */
data class Theme(
    val id: String,
    val name: String,
    val bg1: Int,
    val bg2: Int,
    val key: Int,
    val func: Int,
    val space: Int,
    val text: Int,
    val digit: Int,
    val glow: Int,
    val keyAlpha: Int = 70,
    val radius: Int = 12,
    val gloss: Int = 55,
    val border: Int = 45,
    val shadow: Int = 40,
    val effect: Effect = Effect.LIQUID_RIPPLE,
    val pattern: String = "none",
    /** Объём клавиш: вертикальный градиент, 0 — плоские. */
    val keyGradient: Int = 40,
    /** Контур: static, pulse (пульсация) или rgb (радужный бег). */
    val outline: String = "static"
) {
    fun toJson(): String = JSONObject().apply {
        put("format", FORMAT); put("name", name)
        put("bg1", hex(bg1)); put("bg2", hex(bg2)); put("key", hex(key)); put("func", hex(func))
        put("space", hex(space)); put("text", hex(text)); put("digit", hex(digit)); put("glow", hex(glow))
        put("keyAlpha", keyAlpha); put("radius", radius); put("gloss", gloss); put("border", border)
        put("shadow", shadow); put("effect", effect.name); put("pattern", pattern)
        put("keyGradient", keyGradient); put("outline", outline)
    }.toString(2)

    companion object {
        /** Плавный переход между темами: t = 0 — тема a, t = 1 — тема b. Узор и эффект берутся от ближней темы. */
        fun blend(a: Theme, b: Theme, t: Float): Theme {
            val k = t.coerceIn(0f, 1f)
            fun ch(x: Int, y: Int) = (x + (y - x) * k).toInt()
            fun col(x: Int, y: Int) = (ch(x ushr 24, y ushr 24) shl 24) or (ch((x shr 16) and 255, (y shr 16) and 255) shl 16) or
                (ch((x shr 8) and 255, (y shr 8) and 255) shl 8) or ch(x and 255, y and 255)
            val near = if (k < .5f) a else b
            return Theme(b.id, b.name, col(a.bg1, b.bg1), col(a.bg2, b.bg2), col(a.key, b.key), col(a.func, b.func),
                col(a.space, b.space), col(a.text, b.text), col(a.digit, b.digit), col(a.glow, b.glow),
                ch(a.keyAlpha, b.keyAlpha), ch(a.radius, b.radius), ch(a.gloss, b.gloss), ch(a.border, b.border),
                ch(a.shadow, b.shadow), near.effect, near.pattern, ch(a.keyGradient, b.keyGradient), near.outline)
        }

        const val FORMAT = "nexkey-theme-1"
        const val MAX_IMPORT_CHARS = 20_000
        val PATTERNS = listOf(
            "none" to "Нет", "stars" to "Звёзды", "snow" to "Снег", "rain" to "Матрица", "aurora" to "Сияние",
            "orbs" to "Световые шары", "grid" to "Неоновая сетка", "bubbles" to "Пузырьки", "embers" to "Искры вверх",
            "waves" to "Волны", "dots" to "Точки", "shimmer" to "Блеск", "sun" to "Закат"
        )
        val OUTLINES = listOf("static" to "Обычный", "pulse" to "Пульсирующий", "rgb" to "Радужный бег")

        fun hex(c: Int): String = "#" + Integer.toHexString(c).padStart(8, '0').uppercase()

        fun parseColor(s: String): Int? {
            val h = s.trim().removePrefix("#")
            if ((h.length != 6 && h.length != 8) || h.any { Character.digit(it, 16) < 0 }) return null
            val v = h.toLong(16)
            return (if (h.length == 6) v or 0xFF000000L else v).toInt()
        }

        /** Строгий разбор импортируемой темы: неверные данные — исключение с понятным текстом. */
        fun fromJson(text: String, id: String): Theme {
            require(text.length <= MAX_IMPORT_CHARS) { "Файл темы слишком большой" }
            val o = runCatching { JSONObject(text) }.getOrNull() ?: throw IllegalArgumentException("Это не файл темы NEXKEY")
            require(o.optString("format") == FORMAT) { "Неизвестный формат темы" }
            val name = o.optString("name").filter { !it.isISOControl() }.trim().take(40)
            require(name.isNotEmpty()) { "У темы нет названия" }
            fun color(k: String): Int = requireNotNull(parseColor(o.optString(k))) { "Неверный цвет: $k" }
            fun num(k: String, d: Int, min: Int, max: Int) = o.optInt(k, d).coerceIn(min, max)
            val pattern = o.optString("pattern", "none").takeIf { p -> PATTERNS.any { it.first == p } } ?: "none"
            val outline = o.optString("outline", "static").takeIf { p -> OUTLINES.any { it.first == p } } ?: "static"
            return Theme(
                id, name, color("bg1"), color("bg2"), color("key"), color("func"), color("space"),
                color("text"), color("digit"), color("glow"),
                num("keyAlpha", 70, 0, 100), num("radius", 12, 0, 30), num("gloss", 55, 0, 100),
                num("border", 45, 0, 100), num("shadow", 40, 0, 100),
                Effect.of(o.optString("effect")) ?: Effect.LIQUID_RIPPLE, pattern,
                num("keyGradient", 40, 0, 100), outline
            )
        }

        private fun c(v: Long): Int = (v or 0xFF000000L).toInt()
        private fun t(id: String, name: String, bg1: Long, bg2: Long, key: Long, func: Long, text: Long, glow: Long,
                      effect: Effect, keyAlpha: Int = 70, radius: Int = 12, gloss: Int = 55, border: Int = 45,
                      shadow: Int = 40, pattern: String = "none", gradient: Int = 40, outline: String = "static") =
            Theme(id, name, c(bg1), c(bg2), c(key), c(func), c(key), c(text), c(text), c(glow),
                keyAlpha, radius, gloss, border, shadow, effect, pattern, gradient, outline)

        val presets: List<Theme> = listOf(
            t("purple_neon", "Purple Neon", 0x1A1030, 0x0B0718, 0x3A2A66, 0x251A44, 0xF4EFFF, 0xA855F7, Effect.NEON_GLOW, 80, 12, 55, 45, 40, "none", 0, "static"),
            t("liquid_glass", "Liquid Glass", 0x24344F, 0x101828, 0xB8D4FF, 0x6F8FC0, 0xFFFFFF, 0x7DD3FC, Effect.LIQUID_RIPPLE, 24, 16, 90, 70, 40, "none", 0, "static"),
            t("midnight", "Midnight", 0x0F172A, 0x020617, 0x1E293B, 0x111C30, 0xE2E8F0, 0x3B82F6, Effect.SOFT_PULSE, 95, 10, 25, 35, 40, "stars", 30),
            t("amoled", "AMOLED Black", 0x000000, 0x000000, 0x141414, 0x0A0A0A, 0xEDEDED, 0x8B5CF6, Effect.MINIMAL, 100, 10, 0, 25, 0, "none", 20),
            t("cyberpunk", "Cyberpunk", 0x1B0033, 0x050014, 0x2B1055, 0x4A0D4F, 0x00F0FF, 0xFF2BD6, Effect.ELECTRIC, 85, 4, 35, 90, 50, "grid", 55, "pulse"),
            t("ocean", "Ocean", 0x0A4D68, 0x041C32, 0x0E7490, 0x155E75, 0xECFEFF, 0x22D3EE, Effect.WATER_DROP, 60, 16, 70, 60, 40, "bubbles", 55),
            t("aurora", "Aurora", 0x0B1F2A, 0x120B2E, 0x1F4D52, 0x2B2D5C, 0xF0FFF8, 0x34D399, Effect.RGB_WAVE, 60, 16, 60, 55, 40, "aurora", 50),
            t("galaxy", "Galaxy", 0x170F3D, 0x04030F, 0x312E81, 0x1E1B4B, 0xEEF0FF, 0x818CF8, Effect.GALAXY, 55, 14, 45, 60, 40, "stars", 50),
            t("frost", "Frost", 0xCFE8F7, 0x9FC4DE, 0xFFFFFF, 0xD7EAF6, 0x0F2A3F, 0x38BDF8, Effect.LIQUID_RIPPLE, 65, 14, 80, 70, 25, "snow", 55),
            t("crimson", "Crimson", 0x3B0A14, 0x14040A, 0x7F1D2D, 0x4C0F1D, 0xFFF1F2, 0xFB3B5C, Effect.SHOCKWAVE, 75, 12, 50, 65, 45, "embers", 50, "pulse"),
            t("matrix", "Matrix", 0x00140A, 0x000000, 0x06311A, 0x042010, 0x4ADE80, 0x22C55E, Effect.PIXEL_BURST, 75, 3, 10, 70, 30, "rain", 25),
            t("sunset", "Sunset", 0xB4445C, 0x3B1C54, 0xF59E6C, 0x8A3B68, 0xFFF7ED, 0xFDBA74, Effect.FIRE_SPARKS, 40, 16, 60, 55, 35, "sun", 55),
            t("pastel", "Pastel", 0xF5D9EC, 0xD5E4FA, 0xFFFFFF, 0xE7DBF7, 0x4A3B63, 0xC084FC, Effect.PARTICLES, 80, 20, 50, 30, 20, "dots", 35),
            t("minimal_white", "Minimal White", 0xF4F4F5, 0xE4E4E7, 0xFFFFFF, 0xD4D4D8, 0x18181B, 0x71717A, Effect.MINIMAL, 100, 8, 0, 10, 15, "none", 15),
            t("gold", "Gold Premium", 0x1F1A0E, 0x0A0805, 0x3D3116, 0x2A2210, 0xFDE9A8, 0xF5C542, Effect.GLASS_PULSE, 80, 12, 70, 80, 45, "shimmer", 60, "pulse"),
            t("rgb_gaming", "RGB Gaming", 0x111111, 0x050505, 0x1F1F23, 0x17171A, 0xFFFFFF, 0x22D3EE, Effect.RAINBOW, 90, 8, 25, 90, 50, "none", 40, "rgb"),
            t("transparent_glass", "Transparent Glass", 0x3B4252, 0x232834, 0xFFFFFF, 0xC7D2E5, 0xFFFFFF, 0xE0E7FF, Effect.GLASS_PULSE, 12, 16, 85, 80, 20, "orbs", 60),
            t("dark_violet", "Dark Violet", 0x17092B, 0x090312, 0x2E1257, 0x1F0C3B, 0xEDE4FF, 0x7C3AED, Effect.LIQUID_RIPPLE, 85, 14, 45, 55, 45, "waves", 45),
            t("classic", "Classic", 0x2B2D31, 0x2B2D31, 0x4A4D55, 0x383A41, 0xFFFFFF, 0x5B8DEF, Effect.MINIMAL, 100, 6, 0, 0, 25, "none", 25),
            t("snowfall", "Snowfall", 0x1E3A5F, 0x0B1626, 0x38628F, 0x234466, 0xF8FCFF, 0xBAE6FD, Effect.SNOW, 55, 14, 65, 60, 40, "snow", 45),
            t("rose_gold", "Rose Gold", 0x3A1F2B, 0x160A12, 0x7A4A5A, 0x4F2C3A, 0xFFEDEF, 0xF4B6C2, Effect.SOFT_PULSE, 80, 18, 65, 70, 40, "shimmer", 50, "pulse"),
            t("emerald", "Emerald", 0x062B22, 0x020F0B, 0x0F5A45, 0x0A3D2F, 0xE6FFF5, 0x2EE6A6, Effect.WATER_DROP, 75, 16, 60, 60, 40, "aurora", 50),
            t("synthwave", "Synthwave", 0x2B0A4A, 0x0A0420, 0x4B1D7A, 0x2E1250, 0xFFE6FA, 0xFF4DDB, Effect.NEON_GLOW, 85, 6, 40, 80, 50, "sun", 55, "pulse"),
            t("lavender", "Lavender Mist", 0xE9E1FA, 0xC9D8F5, 0xFFFFFF, 0xDCD3F2, 0x372B57, 0x8B7BEF, Effect.SOFT_PULSE, 75, 18, 70, 40, 20, "orbs", 45),
            t("contrast", "Высокий контраст", 0x000000, 0x000000, 0x000000, 0x1A1A1A, 0xFFFF00, 0xFFFFFF, Effect.MINIMAL, 100, 8, 0, 100, 0, "none", 0)
        )

        fun preset(id: String): Theme = presets.firstOrNull { it.id == id } ?: presets[0]
    }
}
