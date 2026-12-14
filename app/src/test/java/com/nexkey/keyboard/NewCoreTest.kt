package com.nexkey.keyboard

import com.nexkey.keyboard.core.CaseFix
import com.nexkey.keyboard.core.FieldKind
import com.nexkey.keyboard.core.FxPresets
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Languages
import com.nexkey.keyboard.core.Layouts
import com.nexkey.keyboard.core.NumberWords
import com.nexkey.keyboard.core.Page
import com.nexkey.keyboard.core.TemplateVars
import com.nexkey.keyboard.core.Theme
import com.nexkey.keyboard.core.ThemeSchedule
import com.nexkey.keyboard.core.Translit
import com.nexkey.keyboard.core.Units
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewCoreTest {
    private fun unit(group: String, symbol: String) = Units.groups.first { it.id == group }.units.first { it.symbol == symbol }

    @Test fun unitsConvert() {
        assertEquals(1000.0, Units.convert(1.0, unit("length", "км"), unit("length", "м")), 1e-9)
        assertEquals(212.0, Units.convert(100.0, unit("temperature", "°C"), unit("temperature", "°F")), 1e-9)
        assertEquals(0.0, Units.convert(32.0, unit("temperature", "°F"), unit("temperature", "°C")), 1e-9)
        assertEquals(0.0, Units.convert(273.15, unit("temperature", "K"), unit("temperature", "°C")), 1e-9)
    }

    @Test fun rublesInWords() {
        assertEquals("Двадцать один рубль 00 копеек", NumberWords.rubles("21"))
        assertEquals("Одна тысяча двести тридцать четыре рубля 56 копеек", NumberWords.rubles("1234,56"))
        assertEquals("Ноль рублей 00 копеек", NumberWords.rubles("0"))
        assertEquals("Две тысячи рублей 00 копеек", NumberWords.rubles("2 000"))
        assertNull(NumberWords.rubles("abc"))
        assertNull(NumberWords.rubles("-5"))
    }

    @Test fun translit() {
        assertEquals("Privet", Translit.convert("Привет"))
        assertEquals("Shchuka", Translit.convert("Щука"))
        assertEquals("привет", Translit.convert("privet"))
        assertEquals("щука", Translit.convert("shchuka"))
    }

    @Test fun caseFix() {
        assertEquals("Привет", CaseFix.fixWord("пРИВЕТ"))
        assertEquals("iOS", CaseFix.fixWord("iOS", 3))
        assertEquals("Привет", CaseFix.fixWord("Привет"))
        assertEquals("Привет мир", CaseFix.fixText("пРИВЕТ мир"))
    }

    @Test fun templateVariables() {
        val now = LocalDateTime.of(2026, 12, 14, 8, 5)
        assertEquals("14.12.2026 08:05", TemplateVars.expand("{дата} {время}", now))
        assertEquals("a b", TemplateVars.expand("a {буфер}", now, "b"))
        assertEquals("{неизвестно}", TemplateVars.expand("{неизвестно}", now))
        assertTrue(TemplateVars.has("x {дата}"))
    }

    @Test fun nightSchedule() {
        assertTrue(ThemeSchedule.isNight(22 * 60, 21, 7))
        assertTrue(ThemeSchedule.isNight(3 * 60, 21, 7))
        assertTrue(!ThemeSchedule.isNight(12 * 60, 21, 7))
        assertTrue(!ThemeSchedule.isNight(7 * 60, 21, 7))
        assertNull(ThemeSchedule.pick("off", 0, 21, 7, true))
        assertEquals(true, ThemeSchedule.pick("system", 12 * 60, 21, 7, true))
        assertEquals(false, ThemeSchedule.pick("time", 12 * 60, 21, 7, true))
    }

    @Test fun themeBlend() {
        val a = Theme.presets[0]
        val b = Theme.presets.first { it.id != a.id }
        assertEquals(a.bg1, Theme.blend(a, b, 0f).bg1)
        assertEquals(b.bg1, Theme.blend(a, b, 1f).bg1)
        Theme.blend(a, b, .5f)
    }

    @Test fun presetsRoundTrip() {
        val p = FxPresets.Preset("Мой", mapOf("a" to true, "b" to 5, "c" to "x"))
        val back = FxPresets.parse(FxPresets.toJson(listOf(p)))
        assertEquals(1, back.size)
        assertEquals("Мой", back[0].name)
        assertEquals(true, back[0].values["a"])
        assertEquals("x", back[0].values["c"])
        assertEquals(mapOf("t" to "Мой"), FxPresets.parseBindings(FxPresets.bindingsJson(mapOf("t" to "Мой"))))
        assertTrue(FxPresets.parse("не json").isEmpty())
    }

    @Test fun bottomRow() {
        val def = Layouts.build(Page.LETTERS, "ru", FieldKind.TEXT, false, true, true, Layouts.BOTTOM_DEFAULT).last()
        assertEquals(listOf(KeyKind.SYMBOLS, KeyKind.CHAR, KeyKind.EMOJI, KeyKind.LANG, KeyKind.SPACE, KeyKind.CHAR, KeyKind.ENTER), def.map { it.kind })
        assertEquals(9.8f, def.sumOf { it.weight.toDouble() }.toFloat(), 0.01f)
        val custom = Layouts.build(Page.LETTERS, "ru", FieldKind.TEXT, false, true, true, "period,space,at").last()
        assertTrue(custom.any { it.kind == KeyKind.SPACE })
        assertEquals(9.8f, custom.sumOf { it.weight.toDouble() }.toFloat(), 0.01f)
        assertTrue(Layouts.parseBottom("").contains("space"))
        assertTrue(Layouts.parseBottom("xx,comma,comma").count { it == "comma" } == 1)
    }

    @Test fun everyLanguageBuilds() {
        Languages.all.forEach { l ->
            val rows = Layouts.build(Page.LETTERS, l.code, FieldKind.TEXT, false, true, true, Layouts.BOTTOM_DEFAULT)
            val letters = rows.flatten().filter { it.kind == KeyKind.CHAR }.map { it.label }
            assertTrue(l.code, rows.size >= 4)
            assertTrue(l.code, letters.size >= 28)
        }
        assertEquals("İ", Languages.of("tr").upper("i"))
        assertEquals("I", Languages.of("tr").upper("ı"))
    }
}
