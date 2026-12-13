package com.nexkey.keyboard

import com.nexkey.keyboard.core.EmojiCatalog
import com.nexkey.keyboard.core.FieldKind
import com.nexkey.keyboard.core.KeyKind
import com.nexkey.keyboard.core.Layouts
import com.nexkey.keyboard.core.Lines
import com.nexkey.keyboard.core.Page
import com.nexkey.keyboard.core.Prefs
import com.nexkey.keyboard.core.S
import com.nexkey.keyboard.core.SymbolCatalog
import com.nexkey.keyboard.core.Theme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTest {
    private fun letters(lang: String, numberRow: Boolean) =
        Layouts.build(Page.LETTERS, lang, FieldKind.TEXT, numberRow, true).flatten()
            .flatMap { listOf(it.label) + it.alts }.joinToString(" ")

    @Test fun layoutsContainWholeAlphabet() {
        for (numberRow in listOf(true, false)) {
            val ru = letters("ru", numberRow)
            "абвгдеёжзийклмнопрстуфхцчшщъыьэюя".forEach { assertTrue("$it", ru.contains(it)) }
            val en = letters("en", numberRow)
            ('a'..'z').forEach { assertTrue("$it", en.contains(it)) }
        }
    }

    @Test fun emojiKeyOnlyInPlainText() {
        fun hasEmoji(field: FieldKind, emoji: Boolean) =
            Layouts.build(Page.LETTERS, "ru", field, true, true, emoji).flatten().any { it.kind == KeyKind.EMOJI }
        assertTrue(hasEmoji(FieldKind.TEXT, true))
        assertTrue(!hasEmoji(FieldKind.TEXT, false))
        assertTrue(!hasEmoji(FieldKind.EMAIL, true))
        // Ширина нижнего ряда не меняется от наличия клавиши.
        fun total(emoji: Boolean) = Layouts.build(Page.LETTERS, "ru", FieldKind.TEXT, true, true, emoji).last().sumOf { it.weight.toDouble() }
        assertEquals(total(true), total(false), 0.001)
    }

    @Test fun everyThemeHasValidStyle() {
        Theme.presets.forEach {
            assertTrue(it.id, Theme.PATTERNS.any { p -> p.first == it.pattern })
            assertTrue(it.id, Theme.OUTLINES.any { o -> o.first == it.outline })
        }
        val old = org.json.JSONObject(Theme.presets[0].toJson()).apply { remove("keyGradient"); remove("outline") }.toString()
        // Файлы тем старого формата без новых полей по-прежнему читаются.
        assertEquals("static", Theme.fromJson(old, "x").outline)
    }

    @Test fun everyPageHasWayBack() {
        Page.values().filter { it != Page.PHONE }.forEach { page ->
            val keys = Layouts.build(page, "ru", FieldKind.TEXT, true, true).flatten()
            assertTrue(page.name, keys.any { it.kind == KeyKind.SYMBOLS || it.kind == KeyKind.LETTERS })
        }
    }

    @Test fun themesSurviveExport() {
        assertTrue(Theme.presets.size >= 20)
        assertEquals(Theme.presets.size, Theme.presets.map { it.id }.toSet().size)
        Theme.presets.forEach { assertEquals(it, Theme.fromJson(it.toJson(), it.id)) }
    }

    @Test fun badThemesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { Theme.fromJson("abc", "x") }
        assertThrows(IllegalArgumentException::class.java) { Theme.fromJson("{}", "x") }
        assertThrows(IllegalArgumentException::class.java) { Theme.fromJson(" ".repeat(30_000), "x") }
        val broken = Theme.presets[0].toJson().replace("\"bg1\": \"#", "\"bg1\": \"?")
        assertThrows(IllegalArgumentException::class.java) { Theme.fromJson(broken, "x") }
        assertNull(Theme.parseColor("zzzzzz"))
        assertEquals(0xFFFF0000.toInt(), Theme.parseColor("#FF0000"))
    }

    @Test fun settingsAreSanitized() {
        assertEquals(100, Prefs()[S.height])
        assertEquals(220, Prefs(mapOf("height" to 500))[S.height])
        assertEquals(100, Prefs(mapOf("height" to "x"))[S.height])
        assertEquals("light", Prefs(mapOf("vibration" to "nope"))[S.vibration])
        assertEquals(false, Prefs().with(S.numberRow, false)[S.numberRow])
        assertEquals("b\na", Lines.push("a\nb", "b", 10))
        assertEquals("a", Lines.toggle("a\nb", "b"))
    }

    @Test fun emojiAssetAndSearch() {
        val items = EmojiCatalog.parse(File("src/main/assets/emoji.tsv").readLines())
        assertTrue(items.size > 1500)
        assertTrue(EmojiCatalog.search(items, "кот").any { it.emoji == "🐈" })
        assertTrue(EmojiCatalog.search(items, "pizza").any { it.emoji == "🍕" })
        val thumb = items.first { it.emoji == "👍" }
        assertEquals("👍🏿", thumb.withTone(5))
    }

    @Test fun symbolSearch() {
        assertTrue("₽" in SymbolCatalog.search("рубль"))
        assertTrue("→" in SymbolCatalog.search("стрелк"))
    }

    @Test fun symbolCategoriesAreRich() {
        val categories = SymbolCatalog.categories
        assertEquals("Каомодзи", categories.last().first)
        assertTrue(categories.size >= 30)
        assertTrue(categories.sumOf { it.second.size } > 1900)
        assertEquals(categories.size, categories.map { it.first }.distinct().size)
        categories.forEach { (title, list) -> assertTrue(title, list.isNotEmpty() && list.all { it.isNotBlank() }) }
        assertTrue("Ⅻ" in categories.first { it.first == "Римские цифры" }.second)
        assertTrue("⌘" in SymbolCatalog.search("клавиатура"))
    }

    @Test fun dictionariesAreBundled() {
        assertTrue("привет" in File("src/main/assets/dict_ru.txt").readLines())
        assertTrue("hello" in File("src/main/assets/dict_en.txt").readLines())
    }
}
