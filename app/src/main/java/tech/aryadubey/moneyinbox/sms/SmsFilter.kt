package tech.aryadubey.moneyinbox.sms

import java.security.MessageDigest

/** Pure on-device filter. Order matters: allow-list → OTP drop → money check. Nothing is stored before it passes. */
object SmsFilter {
    val DEFAULT_SENDERS = listOf(
        "KOTAKB", "KOTAK", "SBICRD", "SBIINB", "SBIUPI", "AXISBK", "AXISBNK", "ONECRD",
        "ONECARD", "FEDBNK", "FEDBANK", "KRBEE", "KREDTB", "KISSHT", "CREDIN", "CREDCL",
    )

    private val OTP = Regex(
        """otp|one[ -]?time password|verification code|\bcvv\b|\bpin\b|do not share|never share""",
        RegexOption.IGNORE_CASE,
    )
    private val MONEY = Regex(
        """debited|credited|spent|sent|received|paid|withdrawn|withdrawal|refund|reversed|deposited|purchase|txn|transaction""",
        RegexOption.IGNORE_CASE,
    )
    private val AMOUNT = Regex("""(?:Rs\.?|INR|₹)\s*([0-9][0-9,]*(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
    private val CREDIT = Regex("""credited|received|refund|reversed|deposited""", RegexOption.IGNORE_CASE)
    private val PREFIX = Regex("""^[A-Z0-9]{2}-""")
    private val SUFFIX = Regex("""-[STPG]$""")

    enum class Verdict { ACCEPT, NOT_BANK, OTP, NOT_MONEY }

    /** "VM-KOTAKB-S" → "KOTAKB". */
    fun normalizeSender(sender: String): String =
        sender.trim().uppercase().replace(PREFIX, "").replace(SUFFIX, "")

    fun isAllowed(sender: String, allow: List<String>): Boolean {
        val n = normalizeSender(sender)
        return allow.map { it.trim().uppercase() }.any { it.isNotEmpty() && n.contains(it) }
    }

    fun check(sender: String, body: String, allow: List<String> = DEFAULT_SENDERS): Verdict = when {
        !isAllowed(sender, allow) -> Verdict.NOT_BANK
        OTP.containsMatchIn(body) -> Verdict.OTP
        !MONEY.containsMatchIn(body) || !AMOUNT.containsMatchIn(body) -> Verdict.NOT_MONEY
        else -> Verdict.ACCEPT
    }

    /** Local guess shown until the server answers. */
    fun amount(body: String): Double? =
        AMOUNT.find(body)?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()

    fun direction(body: String): String = if (CREDIT.containsMatchIn(body)) "credit" else "debit"

    fun id(sender: String, body: String, epochMillis: Long): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$sender|$body|$epochMillis".toByteArray())
            .joinToString("") { "%02x".format(it) }
}
