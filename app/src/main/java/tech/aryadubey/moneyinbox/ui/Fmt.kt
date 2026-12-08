package tech.aryadubey.moneyinbox.ui

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formatting that the screens and tests share. Pure, no Android. */
object Fmt {
    /** Indian grouping: ₹1,23,456. Paise only when non-zero: ₹1,250.50. */
    fun inr(v: Double, plus: Boolean = false): String {
        val bd = BigDecimal.valueOf(v).abs().setScale(2, RoundingMode.HALF_UP)
        val rupees = bd.toBigInteger().toString()
        val paise = bd.remainder(BigDecimal.ONE).movePointRight(2).toInt()
        val sign = when {
            v < 0 && bd.signum() != 0 -> "−"
            plus && bd.signum() != 0 -> "+"
            else -> ""
        }
        return sign + "₹" + group(rupees) + if (paise != 0) ".%02d".format(paise) else ""
    }

    fun group(digits: String): String {
        if (digits.length <= 3) return digits
        val last3 = digits.takeLast(3)
        var rest = digits.dropLast(3)
        val parts = ArrayList<String>()
        while (rest.length > 2) {
            parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return parts.joinToString(",") + "," + last3
    }

    /** "just now", "2 min ago", "3 h ago", "2 d ago". */
    fun ago(thenMs: Long, nowMs: Long): String {
        val m = (nowMs - thenMs) / 60_000
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 60 * 24 -> "${m / 60} h ago"
            else -> "${m / (60 * 24)} d ago"
        }
    }

    fun dueWords(daysLeft: Int?): String? = when {
        daysLeft == null -> null
        daysLeft == 0 -> "due today"
        daysLeft == 1 -> "due tomorrow"
        daysLeft > 1 -> "in $daysLeft days"
        daysLeft == -1 -> "1 day late"
        else -> "${-daysLeft} days late"
    }

    fun coveredWords(covered: Boolean?): String? = when (covered) {
        true -> "covered"
        false -> "not enough in bank"
        null -> null
    }

    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH)

    fun dayLabel(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> DAY.format(d)
    }

    fun time(t: ZonedDateTime): String = TIME.format(t)

    /** Server timestamps are ISO 8601 with an offset; tolerate a bare local time too. */
    fun parseTs(s: String?, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime? {
        if (s.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(s).atZoneSameInstant(zone) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(s).atZone(zone) }.getOrNull()
            ?: runCatching { LocalDate.parse(s).atStartOfDay(zone) }.getOrNull()
    }

    fun weekdayLetter(d: LocalDate): String = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, Locale.ENGLISH)
    fun weekdayLong(d: LocalDate): String = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
}
