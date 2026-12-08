package tech.aryadubey.moneyinbox.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.aryadubey.moneyinbox.sms.SmsFilter.Verdict

/** All messages are made up: fake names, amounts and last-4 digits. */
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
    }

    @Test fun anyBankHeaderNowAccepted() {
        // No allow-list any more: a bank we never listed still gets through.
        assertEquals(Verdict.ACCEPT, SmsFilter.check("JX-NEWBNK-T", "INR 499.00 spent on card XX1234 at SHOP on 02-12-26"))
    }

    @Test fun otpDropped() {
        assertEquals(Verdict.OTP, SmsFilter.check("VM-KOTAKB", "123456 is your OTP for txn of Rs.500 at Shop. Do not share."))
        assertEquals(Verdict.OTP, SmsFilter.check("JD-SBIUPI", "Your verification code is 4321 for Rs 10 transaction"))
        assertEquals(Verdict.OTP, SmsFilter.check("VM-AXISBK", "Never share your PIN. Rs.99 debited"))
        assertEquals(Verdict.OTP, SmsFilter.check("VM-ONECRD", "Use one-time password 1111 to pay bill of Rs.2,000"))
    }

    @Test fun phoneNumberSenderNeverRead() {
        assertEquals(Verdict.NOT_BUSINESS, SmsFilter.check("+919999999999", upiCredit))
        assertEquals(Verdict.NOT_BUSINESS, SmsFilter.check("98765 43210", "paid Rs.500 for dinner"))
        assertEquals(Verdict.NOT_BUSINESS, SmsFilter.check("+1 (555) 010-0000", upiDebit))
        assertTrue(SmsFilter.isPhoneNumber("+91-99999-99999"))
        assertFalse(SmsFilter.isPhoneNumber("AX-KOTAKB"))
    }

    @Test fun promotionalDropped() {
        assertEquals(Verdict.PROMO, SmsFilter.check("AX-KOTAKB-P", "Pre-approved limit of Rs.5,00,000 is waiting. Apply now!"))
        assertEquals(Verdict.PROMO, SmsFilter.check("vm-offers-p", "Get Rs.100 cashback on your next bill"))
        assertEquals(Verdict.ACCEPT, SmsFilter.check("AX-KOTAKB-S", "Your credit card bill of Rs.5,000 is due on 05-12-26"))
    }

    @Test fun blockedSendersDropped() {
        assertEquals(Verdict.BLOCKED, SmsFilter.check("VM-AMAZON-S", "Refund of Rs.299 initiated", listOf("amazon")))
        assertEquals(Verdict.ACCEPT, SmsFilter.check("VM-AMAZON-S", "Refund of Rs.299 initiated", emptyList()))
    }

    @Test fun billWordsAccepted() {
        val bills = listOf(
            "Your credit card statement: total due Rs.4,210.00, min due Rs.211 by 12-12-26",
            "EMI of Rs.1,500 for loan XX1234 will be presented on 10-12-26",
            "Policy premium of Rs.2,345 is overdue",
            "Your salary of INR 25,000 has been processed",
            "Available balance in A/c XX1234 is Rs.12,345.67",
            "Autopay mandate of ₹199 set up for a subscription",
            "Recharge of Rs.299 is expiring tomorrow. Renew now",
        )
        bills.forEach { assertEquals(it, Verdict.ACCEPT, SmsFilter.check("VM-SOMEBK-S", it)) }
    }

    @Test fun noAmountOrNoWordIgnored() {
        assertEquals(Verdict.NOT_MONEY, SmsFilter.check("VM-KOTAKB", "Your statement is ready. Login to net banking."))
        assertEquals(Verdict.NOT_MONEY, SmsFilter.check("VM-KOTAKB", "Payment received, thank you."))
        assertEquals(Verdict.NOT_MONEY, SmsFilter.check("VM-SHOPPY", "Big sale! Rs.99 only, hurry"))
    }

    @Test fun prefixAndSuffixStripped() {
        assertEquals("KOTAKB", SmsFilter.normalizeSender("VM-KOTAKB-S"))
        assertEquals("SBIUPI", SmsFilter.normalizeSender("jd-sbiupi-t"))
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
