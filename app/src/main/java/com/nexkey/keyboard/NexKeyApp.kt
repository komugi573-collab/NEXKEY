package com.nexkey.keyboard

import android.app.Application
import com.nexkey.keyboard.data.Repository
import com.nexkey.keyboard.data.SettingsStore
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

fun trace(e: Throwable): String = buildString {
    var t: Throwable? = e
    var depth = 0
    while (t != null && depth < 4) {
        append(t.javaClass.name).append('\n')
        t.stackTrace.take(8).forEach { append("  ").append(it.toString()).append('\n') }
        t = t.cause
        depth++
    }
}

class NexKeyApp : Application() {
    // Сбой хранилища не должен ронять клавиатуру. Тексты ошибок не журналируются.
    val scope = MainScope() + CoroutineExceptionHandler { _, e -> android.util.Log.w("NEXKEY", e.javaClass.simpleName) }
    lateinit var settings: SettingsStore
        private set
    lateinit var repository: Repository
        private set

    override fun onCreate() {
        super.onCreate()
        // След сбоя (только имена классов и строк, без текста сообщений) хранится на устройстве и показывается на главной.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { getSharedPreferences("nexkey_state", MODE_PRIVATE).edit().putString("crash", trace(e)).commit() }
            previous?.uncaughtException(thread, e)
        }
        settings = SettingsStore(this, scope)
        repository = Repository(this)
        settings.observe { com.nexkey.keyboard.data.ThemeAuto.onSettingsChanged(settings) }
        scope.launch {
            repository.load()
            repository.cleanup(settings.current)
            settings.reset(emptyList())
        }
    }
}
