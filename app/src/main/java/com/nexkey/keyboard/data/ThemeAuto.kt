package com.nexkey.keyboard.data

import android.content.Context
import android.content.res.Configuration
import com.nexkey.keyboard.core.FxPresets
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.ThemeSchedule
import java.time.LocalTime

/** Автоматика тем: смена дневной и ночной темы по расписанию и привязанные к теме наборы эффектов. */
object ThemeAuto {
    private var lastTheme: String? = null

    /** Какая тема нужна сейчас по расписанию; null — расписание выключено. */
    fun wanted(prefs: Prefs, context: Context, now: LocalTime = LocalTime.now()): String? {
        val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val night = ThemeSchedule.pick(prefs[S.scheduleMode], now.hour * 60 + now.minute, prefs[S.nightFrom], prefs[S.nightTo], dark)
            ?: return null
        return if (night) prefs[S.nightTheme] else prefs[S.dayTheme]
    }

    /** Переключает тему, если расписание этого требует. Возвращает true, если тема сменилась. */
    fun sync(settings: SettingsStore, context: Context): Boolean {
        val id = wanted(settings.current, context) ?: return false
        if (id == settings.current[S.theme]) return false
        settings.set(S.theme, id)
        return true
    }

    /** При смене темы применяет набор эффектов, привязанный к ней (если такой есть). */
    fun onSettingsChanged(settings: SettingsStore) {
        val prefs = settings.current
        val theme = prefs[S.theme]
        val previous = lastTheme
        lastTheme = theme
        if (previous == null || previous == theme) return
        val name = FxPresets.parseBindings(prefs[S.fxBindings])[theme] ?: return
        val preset = FxPresets.parse(prefs[S.fxPresets]).firstOrNull { it.name == name } ?: return
        settings.apply(S.effectOptions, preset.values)
    }
}
