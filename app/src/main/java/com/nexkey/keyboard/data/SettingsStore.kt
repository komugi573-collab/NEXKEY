package com.nexkey.keyboard.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nexkey.keyboard.core.Opt
import com.nexkey.keyboard.core.Prefs
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private val Context.dataStore by preferencesDataStore(name = "nexkey_settings")

/** Настройки в DataStore с мгновенной копией в памяти. Изменять только из главного потока. */
class SettingsStore(private val context: Context, private val scope: CoroutineScope) {
    var current: Prefs = runCatching { runBlocking { toPrefs(context.dataStore.data.first()) } }.getOrDefault(Prefs())
        private set

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun observe(listener: () -> Unit) { listeners.add(listener) }
    fun remove(listener: () -> Unit) { listeners.remove(listener) }

    private fun toPrefs(p: Preferences) = Prefs(p.asMap().entries.associate { it.key.name to it.value })

    private fun write(p: MutablePreferences, key: String, value: Any) {
        when (value) {
            is Boolean -> p[booleanPreferencesKey(key)] = value
            is Int -> p[intPreferencesKey(key)] = value
            is String -> p[stringPreferencesKey(key)] = value
        }
    }

    /** quiet — не перестраивать клавиатуру (история эмодзи и т. п.). */
    fun <T : Any> set(opt: Opt<T>, value: T, quiet: Boolean = false) {
        current = current.with(opt, value)
        scope.launch { context.dataStore.edit { write(it, opt.key, value) } }
        if (!quiet) listeners.forEach { it() }
    }

    private fun <T : Any> setAny(opt: Opt<T>, value: Any, quiet: Boolean) = set(opt, opt.sanitize(value), quiet)

    /** Записывает значения по ключам, неизвестные ключи и неверные типы отбрасываются. */
    fun apply(options: List<Opt<*>>, values: Map<String, Any>) {
        options.forEach { opt -> values[opt.key]?.let { setAny(opt, it, true) } }
        listeners.forEach { it() }
    }

    fun reset(options: List<Opt<*>>) {
        options.forEach { resetOne(it) }
        listeners.forEach { it() }
    }

    private fun <T : Any> resetOne(opt: Opt<T>) {
        current = current.with(opt, opt.def)
        scope.launch { context.dataStore.edit { write(it, opt.key, opt.def) } }
    }

    suspend fun wipe() {
        context.dataStore.edit { it.clear() }
        current = Prefs()
        listeners.forEach { it() }
    }
}
