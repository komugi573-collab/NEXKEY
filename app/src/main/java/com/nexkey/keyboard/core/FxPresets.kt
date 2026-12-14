package com.nexkey.keyboard.core

import org.json.JSONArray
import org.json.JSONObject

/** Свои наборы настроек эффектов и их привязка к темам. Всё хранится в настройках как JSON. */
object FxPresets {
    class Preset(val name: String, val values: Map<String, Any>)

    const val MAX_PRESETS = 30
    const val MAX_NAME = 30

    fun parse(json: String): List<Preset> {
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Preset>()
        for (i in 0 until minOf(array.length(), MAX_PRESETS)) {
            val o = array.optJSONObject(i) ?: continue
            val name = o.optString("name").filter { !it.isISOControl() }.trim().take(MAX_NAME)
            val v = o.optJSONObject("values") ?: continue
            if (name.isEmpty()) continue
            val map = HashMap<String, Any>()
            v.keys().forEach { k ->
                when (val x = v.get(k)) {
                    is Boolean, is Int, is String -> map[k] = x
                    is Number -> map[k] = x.toInt()
                }
            }
            out += Preset(name, map)
        }
        return out
    }

    fun toJson(list: List<Preset>): String = JSONArray().apply {
        list.take(MAX_PRESETS).forEach { p ->
            put(JSONObject().put("name", p.name).put("values", JSONObject().apply { p.values.forEach { (k, v) -> put(k, v) } }))
        }
    }.toString()

    /** Снимок текущих значений настроек из [options]. */
    fun capture(prefs: Prefs, options: List<Opt<*>>): Map<String, Any> = options.associate { it.key to prefs.raw(it) }

    /** Добавляет или заменяет набор с тем же названием. */
    fun with(list: List<Preset>, preset: Preset): List<Preset> =
        (list.filter { !it.name.equals(preset.name, true) } + preset).takeLast(MAX_PRESETS)

    fun parseBindings(json: String): Map<String, String> {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return emptyMap()
        return o.keys().asSequence().associateWith { o.optString(it) }.filterValues { it.isNotEmpty() }
    }

    fun bindingsJson(map: Map<String, String>): String = JSONObject().apply { map.forEach { (k, v) -> put(k, v) } }.toString()
}
