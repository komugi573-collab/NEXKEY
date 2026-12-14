package com.nexkey.keyboard.core

/** Описание настройки: ключ, подпись и значение по умолчанию. Экран настроек строится из этих описаний. */
sealed class Opt<T : Any>(val key: String, val label: String, val def: T) {
    open fun sanitize(value: Any?): T = @Suppress("UNCHECKED_CAST") (if (value != null && value::class == def::class) value as T else def)
}

class Toggle(key: String, label: String, def: Boolean) : Opt<Boolean>(key, label, def)

class Range(key: String, label: String, def: Int, val min: Int, val max: Int, val unit: String = "") : Opt<Int>(key, label, def) {
    override fun sanitize(value: Any?): Int = ((value as? Int) ?: def).coerceIn(min, max)
}

class Pick(key: String, label: String, def: String, val choices: List<Pair<String, String>>) : Opt<String>(key, label, def) {
    override fun sanitize(value: Any?): String = (value as? String)?.takeIf { v -> choices.any { it.first == v } } ?: def
}

class Str(key: String, def: String) : Opt<String>(key, "", def)

/** ARGB-цвет; 0 означает «из темы». */
class Tint(key: String, label: String) : Opt<Int>(key, label, 0)

/** Неизменяемый снимок настроек. */
class Prefs(private val values: Map<String, Any> = emptyMap()) {
    operator fun <T : Any> get(opt: Opt<T>): T = opt.sanitize(values[opt.key])
    fun <T : Any> with(opt: Opt<T>, value: T): Prefs = Prefs(values + (opt.key to (value as Any)))
    /** Значение настройки без привязки к типу: для сохранения наборов настроек. */
    fun raw(opt: Opt<*>): Any = opt.sanitize(values[opt.key])
}
