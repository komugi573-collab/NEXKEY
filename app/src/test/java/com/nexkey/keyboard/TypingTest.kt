package com.nexkey.keyboard

import com.nexkey.keyboard.core.Dictionary
import com.nexkey.keyboard.core.Editor
import com.nexkey.keyboard.core.Suggester
import com.nexkey.keyboard.core.Typing
import com.nexkey.keyboard.core.TypingRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TypingTest {
    private class Field : Editor {
        val text = StringBuilder()
        override fun textBefore(n: Int) = text.takeLast(n).toString()
        override fun commit(text: String) { this.text.append(text) }
        override fun deleteBefore(chars: Int) { text.setLength(text.length - chars) }
    }

    private val dictionary = Dictionary(listOf("привет", "как", "дела", "приветствие", "мир"), "ru")
    private val suggester = Suggester(dictionary) { emptySet() }
    private val field = Field()
    private val typing = Typing(field).also {
        it.suggester = suggester
        it.rules = TypingRules(correctionLevel = 2, doubleSpacePeriod = true, autoCap = true)
    }

    private fun write(s: String) = s.forEach { typing.type(it.toString()) }

    @Test fun completionsFollowFrequency() {
        assertEquals(listOf("привет", "приветствие"), dictionary.completions("при", 3))
    }

    @Test fun correction() {
        assertEquals("привет", suggester.correct("превет", 2, true))
        assertEquals("Привет", suggester.correct("Превет", 2, true))
        assertNull(suggester.correct("Превет", 2, false))
        assertNull(suggester.correct("превет", 1, true))
        assertNull(suggester.correct("превет", 0, true))
        assertNull(suggester.correct("привет", 2, true))
        assertEquals("привет", suggester.correct("првиет", 1, true))
    }

    @Test fun neighbouringKeysAreCheaper() {
        assertEquals(0.75f, Dictionary(emptyList(), "en").distance("cat", "cst"), 0.001f)
    }

    @Test fun autocorrectCanBeUndone() {
        write("превет ")
        assertEquals("привет ", field.text.toString())
        assertTrue(typing.undoCorrection())
        assertEquals("превет ", field.text.toString())
    }

    @Test fun doubleSpaceMakesPeriod() {
        write("как  ")
        assertEquals("как. ", field.text.toString())
    }

    @Test fun addressPartsAreNotCorrected() {
        write("mail@превет ")
        assertEquals("mail@превет ", field.text.toString())
    }

    @Test fun suggestionReplacesWord() {
        write("пр")
        typing.accept("привет")
        assertEquals("привет ", field.text.toString())
    }

    @Test fun sentenceStart() {
        assertTrue(Typing.isSentenceStart(""))
        assertTrue(Typing.isSentenceStart("Да. "))
        assertTrue(Typing.isSentenceStart("строка\n"))
        assertTrue(!Typing.isSentenceStart("да "))
        assertTrue(!Typing.isSentenceStart("да."))
    }

    private val en = Dictionary(listOf("hello", "the", "don't", "dont", "world", "hell", "help"), "en")

    @Test fun wrongLayoutIsFixedBothWays() {
        val ru = Suggester(dictionary, en) { emptySet() }
        assertEquals("привет", ru.correct("ghbdtn", 2, false))
        val eng = Suggester(en, dictionary) { emptySet() }
        assertEquals("hello", eng.correct("руддщ", 2, false))
        assertNull(ru.correct("ghbdtn", 2, false, fixLayout = false))
        assertEquals("привет", ru.suggest("ghbdtn").first())
    }

    @Test fun englishContractionsAndI() {
        val s = Suggester(en) { emptySet() }
        assertEquals("don't", s.correct("dont", 2, false))
        assertEquals("Don't", s.correct("Dont", 2, true))
        assertEquals("I'm", s.correct("im", 2, false))
        assertEquals("I", s.correct("i", 2, false))
    }

    @Test fun elongationAndKnownWordsAreLeftAlone() {
        assertNull(suggester.correct("приветттт", 3, true))
        assertNull(suggester.correct("мир", 3, true))
    }
}
