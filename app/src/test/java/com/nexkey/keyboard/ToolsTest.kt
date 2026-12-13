package com.nexkey.keyboard

import com.nexkey.keyboard.core.Calculator
import com.nexkey.keyboard.core.FieldKind
import com.nexkey.keyboard.core.Privacy
import com.nexkey.keyboard.core.TextTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsTest {
    @Test fun calculator() {
        assertEquals("6", Calculator.evaluate("2+2*2"))
        assertEquals("20", Calculator.evaluate("(2+3)×4"))
        assertEquals("2.5", Calculator.evaluate("10÷4"))
        assertEquals("0.3", Calculator.evaluate("0,1+0,2"))
        assertEquals("220", Calculator.evaluate("200+10%"))
        assertEquals("0.5", Calculator.evaluate("50%"))
        assertEquals("1024", Calculator.evaluate("2^10"))
        assertEquals("-2", Calculator.evaluate("-5+3"))
        assertNull(Calculator.evaluate("1/0"))
        assertNull(Calculator.evaluate("2+"))
        assertNull(Calculator.evaluate("abc"))
    }

    @Test fun scientificCalculator() {
        assertEquals("0.5", Calculator.evaluate("sin(30)"))
        assertEquals("1", Calculator.evaluate("cos(0)"))
        assertEquals("0", Calculator.evaluate("sin(180)"))
        assertEquals("0.5", Calculator.evaluate("sin(30)", degrees = true))
        assertEquals("0", Calculator.evaluate("sin(π)", degrees = false))
        assertNull(Calculator.evaluate("tan(90)"))
        assertEquals("45", Calculator.evaluate("atan(1)"))
        assertEquals("120", Calculator.evaluate("5!"))
        assertNull(Calculator.evaluate("2.5!"))
        assertEquals("4", Calculator.evaluate("√16"))
        assertEquals("3", Calculator.evaluate("∛27"))
        assertEquals("5", Calculator.evaluate("√(9+16)"))
        assertEquals("3.14159265359", Calculator.evaluate("π"))
        assertEquals("6.28318530718", Calculator.evaluate("2π"))
        assertEquals("14", Calculator.evaluate("2(3+4)"))
        assertEquals("21", Calculator.evaluate("(1+2)(3+4)"))
        assertEquals("-4", Calculator.evaluate("-2^2"))
        assertEquals("512", Calculator.evaluate("2^3^2"))
        assertEquals("0.5", Calculator.evaluate("2^-1"))
        assertEquals("2", Calculator.evaluate("ln(e^2)"))
        assertEquals("3", Calculator.evaluate("log(1000)"))
        assertEquals("1", Calculator.evaluate("(1+"+"0"+")")) // скобка закрывается сама
        assertEquals("7", Calculator.evaluate("(3+4"))
        assertEquals("30", Calculator.evaluate("ans*3", ans = "10"))
        assertNull(Calculator.evaluate("ans*3"))
        assertEquals("4.85", Calculator.evaluate("5-3%"))
        assertNull(Calculator.evaluate("sqrt(-1)"))
        assertNull(Calculator.evaluate("foo(2)"))
    }

    @Test fun calculatorBackspaceRemovesWholeToken() {
        assertEquals("2+", Calculator.backspace("2+sin("))
        assertEquals("2+", Calculator.backspace("2+ans"))
        assertEquals("12", Calculator.backspace("123"))
        assertEquals("2", Calculator.backspace("2√"))
    }

    @Test fun textCase() {
        assertEquals("Привет. Как дела?", TextTools.sentenceCase("привет. как дела?"))
        assertEquals("Hello World", TextTools.titleCase("hello world"))
    }

    @Test fun passwordFieldsArePrivate() {
        assertTrue(Privacy.isPassword(0x81))
        assertTrue(Privacy.isPassword(0x91))
        assertTrue(Privacy.isPassword(0xe1))
        assertTrue(Privacy.isPassword(0x12))
        assertFalse(Privacy.isPassword(0x1))
        assertTrue(Privacy.isPrivate(0x1, Privacy.NO_PERSONALIZED_LEARNING))
        assertFalse(Privacy.allowsSuggestions(0x81, 0))
        assertTrue(Privacy.allowsSuggestions(0x1, 0))
    }

    @Test fun fieldKinds() {
        assertEquals(FieldKind.EMAIL, Privacy.fieldKind(0x21))
        assertEquals(FieldKind.URL, Privacy.fieldKind(0x11))
        assertEquals(FieldKind.NUMBER, Privacy.fieldKind(0x2))
        assertEquals(FieldKind.PHONE, Privacy.fieldKind(0x3))
    }

    @Test fun cardNumbersAndCodesAreSecret() {
        assertTrue(Privacy.looksSecret("4111 1111 1111 1111"))
        assertTrue(Privacy.looksSecret("123456"))
        assertFalse(Privacy.looksSecret("4111 1111 1111 1112"))
        assertFalse(Privacy.looksSecret("привет"))
    }
}
