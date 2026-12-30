package com.gameocr.app.billing

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

object BillingFormat {

    fun currencySymbol(code: String): String = when (code) {
        "CNY", "JPY" -> "¥"
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "KRW" -> "₩"
        "HKD" -> "HK$"
        "TWD" -> "NT$"
        else -> "$code "
    }

    /** Small amounts keep four decimals so a single request is still readable. */
    fun cost(nanos: Long, currency: String): String {
        val amount = BigDecimal.valueOf(nanos, 9)
        val scale = if (nanos != 0L && amount.abs() < BigDecimal("0.01")) 4 else 2
        return currencySymbol(currency) + amount.setScale(scale, RoundingMode.HALF_UP).toPlainString()
    }

    /** Price without symbol, per 1M tokens or per 1K; at least two decimals, no trailing zeros beyond. */
    fun price(microsPerMillion: Long, perThousand: Boolean): String {
        var value = BigDecimal.valueOf(microsPerMillion, if (perThousand) 9 else 6).stripTrailingZeros()
        if (value.scale() < 2) value = value.setScale(2)
        return value.toPlainString()
    }

    fun priceWithSymbol(microsPerMillion: Long, perThousand: Boolean, currency: String): String =
        currencySymbol(currency) + price(microsPerMillion, perThousand)

    /** Parses user input into micros per 1M tokens; null when invalid, negative or too precise. */
    fun parsePrice(text: String, perThousand: Boolean): Long? {
        val value = text.trim().replace(',', '.').toBigDecimalOrNull() ?: return null
        if (value.signum() < 0) return null
        val micros = value.movePointRight(if (perThousand) 9 else 6)
        return runCatching { micros.setScale(0, RoundingMode.UNNECESSARY).longValueExact() }.getOrNull()
    }

    internal fun hourBucketLabel(hour: Int, showRange: Boolean): String {
        val hourText = hour.toString().padStart(2, '0')
        return if (showRange) "${hourText}:00～${hourText}:59" else "${hourText}:00"
    }

    fun tokens(count: Long, locale: Locale = Locale.getDefault()): String = when {
        count >= 1_000_000_000L -> String.format(locale, "%.2fB", count / 1e9)
        count >= 1_000_000L -> String.format(locale, "%.2fM", count / 1e6)
        count >= 1_000L -> String.format(locale, "%.1fk", count / 1e3)
        else -> count.toString()
    }

    fun minute(minuteOfDay: Int): String =
        String.format(Locale.ROOT, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)

    /** "HH:mm", 00:00–24:00. */
    fun parseMinute(text: String): Int? {
        val match = Regex("""^\s*(\d{1,2}):(\d{2})\s*$""").find(text) ?: return null
        val hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].toInt()
        if (minute > 59 || hour > 24 || (hour == 24 && minute != 0)) return null
        return hour * 60 + minute
    }

    fun utcOffset(minutes: Int): String {
        if (minutes == 0) return "UTC"
        val sign = if (minutes > 0) "+" else "-"
        val abs = kotlin.math.abs(minutes)
        val tail = if (abs % 60 == 0) "${abs / 60}" else "${abs / 60}:${String.format(Locale.ROOT, "%02d", abs % 60)}"
        return "UTC$sign$tail"
    }

    /** Whole hours from UTC-12 to UTC+14, plus the common half/three-quarter hour zones. */
    val UTC_OFFSETS: List<Int> = ((-12..14).map { it * 60 } +
        listOf(-570, -210, 210, 270, 330, 345, 390, 570, 630, 765)).sorted()
}
