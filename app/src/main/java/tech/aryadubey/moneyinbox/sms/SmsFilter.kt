package tech.aryadubey.moneyinbox.sms

import java.security.MessageDigest

/**
 * Pure on-device filter. Nothing is stored before a message passes. Order matters:
 * business sender → not promotional (-P) → not blocked → never an OTP → has an amount and a money or bill word.
 * Personal messages (phone-number senders) are never read into the app.
 */
object SmsFilter {
    private val OTP = Regex(
        """otp|one[ -]?time password|verification code|\bcvv\b|\bpin\b|do not share|never share""",
        RegexOption.IGNORE_CASE,
    )
    private val MONEY = Regex(
        """debited|credited|spent|sent|received|paid|withdrawn|withdrawal|refund|reversed|deposited|purchase|txn|transaction""",
        RegexOption.IGNORE_CASE,
    )
    private val BILL = Regex(
        """due|bill|emi|overdue|statement|premium|recharge|renew|expir|balance|limit|salary|fee|invoice|mandate|autopay""",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT = Regex("""(?:Rs\.?|INR|₹)\s*([0-9][0-9,]*(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
    private val CREDIT = Regex("""credited|received|refund|reversed|deposited""", RegexOption.IGNORE_CASE)
    private val PREFIX = Regex("""^[A-Z0-9]{2}-""")
    private val SUFFIX = Regex("""-[STPG]$""")
    private val PHONE_JUNK = Regex("""[\s()+\-.]""")

    enum class Verdict { ACCEPT, NOT_BUSINESS, PROMO, BLOCKED, OTP, NOT_MONEY }

    /** "VM-KOTAKB-S" → "KOTAKB". */
    fun normalizeSender(sender: String): String =
        sender.trim().uppercase().replace(PREFIX, "").replace(SUFFIX, "")

    fun isPhoneNumber(sender: String): Boolean {
        val s = sender.replace(PHONE_JUNK, "")
        return s.isNotEmpty() && s.all { it.isDigit() }
    }

    /** A DLT business header like "AX-KOTAKB-S": has a letter and isn't a phone number. */
    fun isBusiness(sender: String): Boolean = sender.any { it.isLetter() } && !isPhoneNumber(sender)

    /** "-P" marks promotional traffic in India (offers, "pre-approved limit" ads). */
    fun isPromo(sender: String): Boolean = sender.trim().uppercase().endsWith("-P")

    fun isBlocked(sender: String, blocked: List<String>): Boolean {
        val n = normalizeSender(sender)
        return blocked.map { normalizeSender(it) }.any { it.isNotEmpty() && n.contains(it) }
    }

    /** The content rules shared by SMS and notifications. */
    fun contentVerdict(text: String): Verdict = when {
        OTP.containsMatchIn(text) -> Verdict.OTP
        !AMOUNT.containsMatchIn(text) -> Verdict.NOT_MONEY
        !MONEY.containsMatchIn(text) && !BILL.containsMatchIn(text) -> Verdict.NOT_MONEY
        else -> Verdict.ACCEPT
    }

    fun check(sender: String, body: String, blocked: List<String> = emptyList()): Verdict = when {
        !isBusiness(sender) -> Verdict.NOT_BUSINESS
        isPromo(sender) -> Verdict.PROMO
        isBlocked(sender, blocked) -> Verdict.BLOCKED
        else -> contentVerdict(body)
    }

    /** Local guess shown until the server answers. */
    fun amount(body: String): Double? =
        AMOUNT.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

    fun direction(body: String): String = if (CREDIT.containsMatchIn(body)) "credit" else "debit"

    fun id(sender: String, body: String, epochMillis: Long): String = sha256("$sender|$body|$epochMillis")

    fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
