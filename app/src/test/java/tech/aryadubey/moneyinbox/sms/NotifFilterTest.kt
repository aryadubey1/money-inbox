package tech.aryadubey.moneyinbox.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.aryadubey.moneyinbox.sms.NotifFilter.Input
import tech.aryadubey.moneyinbox.sms.NotifFilter.Verdict
import java.time.ZoneId

class NotifFilterTest {
    private val messages = "com.example.messages"
    private val banks = NotifFilter.DEFAULT_BANKS
    private val bankApp = "com.example.cardapp"
    private fun check(i: Input, picked: Set<String> = emptySet()) = NotifFilter.check(i, messages, banks, picked)

    @Test fun friendInMessagesDropped() {
        assertEquals(Verdict.NOT_BANK, check(Input(messages, "Rahul", "paid Rs.500 for dinner, send me your share")))
        assertEquals(Verdict.NOT_BANK, check(Input(messages, "Mom", "Rs.2000 sent to your account")))
    }

    @Test fun bankChatInMessagesKept() {
        assertEquals(Verdict.ACCEPT, check(Input(messages, "Kotak Mahindra Bank", "Rs.250.00 debited from a/c XX1234 to someone@okaxis")))
        assertEquals(Verdict.ACCEPT, check(Input(messages, "AX-KOTAKB-S", "Sent Rs.40 to tea stall")))
        assertEquals(Verdict.ACCEPT, check(Input(messages, "SBI Card", "Your bill of Rs.3,210 is due on 05-12")))
        assertEquals(Verdict.ACCEPT, check(Input(messages, "KreditBee", "EMI of Rs.1,500 due tomorrow")))
    }

    @Test fun bankNameMatchesWholeWordOrPrefixOnly() {
        assertTrue(NotifFilter.titleIsBank("OneCard", banks))
        assertTrue(NotifFilter.titleIsBank("axis bank", banks))
        assertFalse(NotifFilter.titleIsBank("Taxis Lucknow", banks)) // "axis" inside a word
        assertFalse(NotifFilter.titleIsBank("Priya", banks))
    }

    @Test fun otpInBankChatDropped() {
        assertEquals(Verdict.OTP, check(Input(messages, "Kotak Bank", "123456 is your OTP for Rs.500. Do not share")))
        assertEquals(Verdict.OTP, check(Input(bankApp, "OTP", "Rs.500 payment"), setOf(bankApp)))
    }

    @Test fun otherAppsOnlyWhenPicked() {
        val i = Input(bankApp, "Card alert", "Rs.799 spent at SHOP on card XX1234")
        assertEquals(Verdict.APP_NOT_PICKED, check(i))
        assertEquals(Verdict.ACCEPT, check(i, setOf(bankApp)))
    }

    @Test fun summariesAndGroupsSkipped() {
        assertEquals(Verdict.SUMMARY, check(Input(messages, "Kotak Bank", "Rs.1 debited", isGroupSummary = true)))
        assertEquals(Verdict.GROUP_CHAT, check(Input(messages, "Kotak Bank", "Rs.1 debited", isGroupChat = true)))
    }

    @Test fun noMoneyDropped() {
        assertEquals(Verdict.NOT_MONEY, check(Input(messages, "Kotak Bank", "Update your KYC today")))
    }

    @Test fun idStableWithinADay() {
        val z = ZoneId.of("Asia/Kolkata")
        val morning = 1_764_560_000_000L
        val a = NotifFilter.id("Kotak Bank", "Rs.5 debited", morning, z)
        assertEquals(a, NotifFilter.id("Kotak Bank", "Rs.5 debited", morning + 60_000, z))
        assertNotEquals(a, NotifFilter.id("Kotak Bank", "Rs.5 debited", morning + 86_400_000L, z))
    }
}
