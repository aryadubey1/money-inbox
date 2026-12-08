package tech.aryadubey.moneyinbox.sms

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Pure rules for bank notifications (RCS chats and app-only alerts).
 * - The default SMS/Messages app: only conversations whose title matches a bank name. Friends' chats never pass.
 * - Any other app: only apps the user ticked.
 * Group summaries and group chats are skipped. Then the same OTP + amount rules as SMS.
 */
object NotifFilter {
    val DEFAULT_BANKS = listOf("kotak", "sbi", "axis", "onecard", "federal", "kreditbee", "kissht", "cred")

    data class Input(
        val pkg: String,
        val title: String,
        val body: String,
        val isGroupSummary: Boolean = false,
        val isGroupChat: Boolean = false,
    )

    enum class Verdict { ACCEPT, SUMMARY, GROUP_CHAT, NOT_BANK, APP_NOT_PICKED, OTP, NOT_MONEY }

    /** Whole word or word prefix, case-insensitive: "Kotak Bank", "AX-KOTAKB" and "SBI Card" match; "Rahul" doesn't. */
    fun titleIsBank(title: String, banks: List<String>): Boolean =
        banks.map { it.trim() }.filter { it.isNotEmpty() }.any { name ->
            Regex("""(?<![\p{L}\p{N}])""" + Regex.escape(name), RegexOption.IGNORE_CASE).containsMatchIn(title)
        }

    fun check(i: Input, messagesPkg: String?, banks: List<String>, pickedApps: Set<String>): Verdict {
        if (i.isGroupSummary) return Verdict.SUMMARY
        if (i.isGroupChat) return Verdict.GROUP_CHAT
        if (messagesPkg != null && i.pkg == messagesPkg) {
            if (!titleIsBank(i.title, banks)) return Verdict.NOT_BANK
        } else if (i.pkg !in pickedApps) {
            return Verdict.APP_NOT_PICKED
        }
        // OTPs are checked on title + body so "OTP" in either drops it.
        if (SmsFilter.contentVerdict(i.title + "\n" + i.body) == SmsFilter.Verdict.OTP) return Verdict.OTP
        return when (SmsFilter.contentVerdict(i.body)) {
            SmsFilter.Verdict.ACCEPT -> Verdict.ACCEPT
            SmsFilter.Verdict.OTP -> Verdict.OTP
            else -> Verdict.NOT_MONEY
        }
    }

    private val DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    /** Notifications get re-posted, so the id is per day, not per post time. */
    fun id(title: String, body: String, postedAt: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        SmsFilter.sha256("notif|$title|$body|" + DAY.format(Instant.ofEpochMilli(postedAt).atZone(zone)))
}
