package tech.aryadubey.moneyinbox.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FmtTest {
    @Test fun indianGrouping() {
        assertEquals("₹0", Fmt.inr(0.0))
        assertEquals("₹999", Fmt.inr(999.0))
        assertEquals("₹1,000", Fmt.inr(1000.0))
        assertEquals("₹1,23,456", Fmt.inr(123456.0))
        assertEquals("₹1,00,000", Fmt.inr(100000.0))
        assertEquals("₹12,34,567", Fmt.inr(1234567.0))
        assertEquals("₹1,23,45,678", Fmt.inr(12345678.0))
    }

    @Test fun paiseOnlyWhenNonZero() {
        assertEquals("₹1,250.50", Fmt.inr(1250.5))
        assertEquals("₹40", Fmt.inr(40.00))
        assertEquals("₹0.05", Fmt.inr(0.05))
        assertEquals("₹100", Fmt.inr(99.999))
    }

    @Test fun signs() {
        assertEquals("+₹500", Fmt.inr(500.0, plus = true))
        assertEquals("−₹20", Fmt.inr(-20.0))
        assertEquals("₹0", Fmt.inr(0.0, plus = true))
    }

    @Test fun keypad() {
        var s = ""
        "0012.345".forEach { s = keyPress(s, it) }
        assertEquals("12.34", s)
        assertEquals("1", keyPress("12", '<'))
        assertEquals("0.", keyPress("", '.'))
        assertEquals("1234567", keyPress("1234567", '8'))
        assertEquals("₹12,34,567", typedAmount("1234567"))
        assertEquals("₹1,250.5", typedAmount("1250.5"))
    }

    @Test fun words() {
        assertEquals("in 9 days", Fmt.dueWords(9))
        assertEquals("due today", Fmt.dueWords(0))
        assertEquals("2 days late", Fmt.dueWords(-2))
        assertEquals("covered", Fmt.coveredWords(true))
        assertEquals("not enough in bank", Fmt.coveredWords(false))
        assertEquals(null, Fmt.coveredWords(null))
        assertEquals("2 min ago", Fmt.ago(0, 120_000))
    }

    @Test fun categoryOrder() {
        val o = orderCategories(listOf("food", "travel", "bills", "health"), mapOf("health" to 5, "travel" to 2))
        assertEquals(listOf("health", "travel", "food", "bills"), o)
    }
}
