package tech.aryadubey.moneyinbox.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.aryadubey.moneyinbox.sms.SmsFilter.Verdict

class SmsFilterTest {
    private val upiDebit = "Sent Rs.250.00 from Kotak Bank AC X1234 to someone@okaxis on 01-12-26.UPI Ref 000000000000."
    private val upiCredit = "Received Rs.1000.00 in your Kotak Bank AC X1234 from friend@ybl on 01-12-26."

    @Test fun upiDebitAccepted() {
        assertEquals(Verdict.ACCEPT, SmsFilter.check("VM-KOTAKB", upiDebit))
        assertEquals("debit", SmsFilter.direction(upiDebit))
        assertEquals(250.0, SmsFilter.amount(upiDebit)!!, 0.001)
    }

    @Test fun upiCreditAccepted() {
        assertEquals(Verdict.ACCEPT, SmsFilter.check("AD-KOTAKB-S", upiCredit))
        assertEquals("credit", SmsFilter.direction(upiCredit))
        assertEquals(1000.0, SmsFilter.amount(upiCredit)!!, 0.001)
    }

    @Test fun otpDropped() {
        assertEquals(Verdict.OTP, SmsFilter.check("VM-KOTAKB", "123456 is your OTP for txn of Rs.500 at Shop. Do not share."))
        assertEquals(Verdict.OTP, SmsFilter.check("JD-SBIUPI", "Your verification code is 4321 for Rs 10 transaction"))
        assertEquals(Verdict.OTP, SmsFilter.check("VM-AXISBK", "Never share your PIN. Rs.99 debited"))
    }

    @Test fun nonBankIgnored() {
        assertEquals(Verdict.NOT_BANK, SmsFilter.check("VM-SWIGGY", upiDebit))
        assertEquals(Verdict.NOT_BANK, SmsFilter.check("+919999999999", upiCredit))
    }

    @Test fun noMoneyIgnored() {
        assertEquals(Verdict.NOT_MONEY, SmsFilter.check("VM-KOTAKB", "Your statement is ready. Login to net banking."))
        assertEquals(Verdict.NOT_MONEY, SmsFilter.check("VM-KOTAKB", "Payment received, thank you."))
    }

    @Test fun prefixAndSuffixStripped() {
        assertEquals("KOTAKB", SmsFilter.normalizeSender("VM-KOTAKB-S"))
        assertEquals("SBIUPI", SmsFilter.normalizeSender("jd-sbiupi-t"))
        assertTrue(SmsFilter.isAllowed("AX-FEDBNK-P", SmsFilter.DEFAULT_SENDERS))
        assertFalse(SmsFilter.isAllowed("VM-AMAZON", SmsFilter.DEFAULT_SENDERS))
    }

    @Test fun amountFormats() {
        assertEquals(1250.5, SmsFilter.amount("INR 1,250.50 spent on card XX1234")!!, 0.001)
        assertEquals(75.0, SmsFilter.amount("₹75 debited")!!, 0.001)
    }

    @Test fun idIsStableSha256() {
        val a = SmsFilter.id("VM-KOTAKB", upiDebit, 1L)
        assertEquals(a, SmsFilter.id("VM-KOTAKB", upiDebit, 1L))
        assertEquals(64, a.length)
    }
}
