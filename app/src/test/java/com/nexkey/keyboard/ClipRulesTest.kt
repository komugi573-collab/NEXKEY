package com.nexkey.keyboard

import com.nexkey.keyboard.core.Clip
import com.nexkey.keyboard.core.ClipRules
import com.nexkey.keyboard.core.ClipSort
import org.junit.Assert.assertEquals
import org.junit.Test

class ClipRulesTest {
    private val day = 86_400_000L

    @Test fun categories() {
        assertEquals("Ссылки", ClipRules.category("https://example.com/a"))
        assertEquals("Почта", ClipRules.category("a@example.com"))
        assertEquals("Код", ClipRules.category("fun main() {\n  run()\n}"))
        assertEquals("Текст", ClipRules.category("привет"))
    }

    @Test fun oldEntriesExpireButProtectedStay() {
        val now = 100 * day
        val clips = listOf(
            Clip(1, "a", created = day),
            Clip(2, "b", created = day, favorite = true),
            Clip(3, "c", created = day, pinned = true),
            Clip(4, "d", created = now - day)
        )
        assertEquals(setOf(1L), ClipRules.expired(clips, 1000, 30, now))
    }

    @Test fun limitRemovesOldestUnprotected() {
        val clips = (1L..5L).map { Clip(it, "t$it", created = it) }
        assertEquals(setOf(1L, 2L), ClipRules.expired(clips, 3, 0, 100))
        val withFavorite = clips.map { if (it.id == 1L) it.copy(favorite = true) else it }
        assertEquals(setOf(2L, 3L), ClipRules.expired(withFavorite, 3, 0, 100))
    }

    @Test fun duplicatesKeepNewest() {
        val clips = listOf(Clip(1, "a", created = 1), Clip(2, "a", created = 2), Clip(3, "b", created = 3))
        assertEquals(setOf(1L), ClipRules.duplicates(clips))
    }

    @Test fun trashIsPurgedLater() {
        val now = 100 * day
        val clips = listOf(Clip(1, "a", deletedAt = now - 8 * day), Clip(2, "b", deletedAt = now - day), Clip(3, "c"))
        assertEquals(setOf(1L), ClipRules.purgeable(clips, now))
    }

    @Test fun pinnedFirstAndSearch() {
        val clips = listOf(Clip(1, "яблоко", created = 3), Clip(2, "банан", created = 1, pinned = true), Clip(3, "Яблочный сок", created = 2))
        assertEquals(listOf(2L, 1L, 3L), ClipRules.view(clips, "", ClipSort.DATE_NEW).map { it.id })
        assertEquals(listOf(1L, 3L), ClipRules.view(clips, "ябло", ClipSort.DATE_NEW).map { it.id })
    }
}
