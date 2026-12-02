package com.example.core.format

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

object Formatters {
    val DHAKA_TIMEZONE: TimeZone = TimeZone.getTimeZone("Asia/Dhaka")

    private val symbols = DecimalFormatSymbols(Locale.US)

    // Anonymous ThreadLocal subclasses work on API 24+ (ThreadLocal.withInitial requires API 26).
    private val currencyDecimal = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat = DecimalFormat("#,##0.00", symbols)
    }
    private val integerFormat = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat = DecimalFormat("#,##0", symbols)
    }
    private val percentFormat = object : ThreadLocal<DecimalFormat>() {
        override fun initialValue(): DecimalFormat = DecimalFormat("0.0", symbols)
    }

    val supportedDatePatterns = listOf("dd MMM yyyy", "dd/MM/yyyy", "yyyy-MM-dd")

    @Volatile
    private var activeDatePattern: String = "dd MMM yyyy"

    fun setDatePattern(pattern: String) {
        if (pattern in supportedDatePatterns) {
            activeDatePattern = pattern
        }
    }

    fun currentDatePattern(): String = activeDatePattern

    private val dateFormatCache = object : ThreadLocal<Pair<String, SimpleDateFormat>>() {
        override fun initialValue(): Pair<String, SimpleDateFormat> {
            val pat = activeDatePattern
            return pat to SimpleDateFormat(pat, Locale.US).apply {
                timeZone = DHAKA_TIMEZONE
            }
        }
    }
    private val dateTimeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US).apply {
            timeZone = DHAKA_TIMEZONE
        }
    }
    private val monthFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.US).apply {
            timeZone = DHAKA_TIMEZONE
        }
    }
    private val shortDayFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM", Locale.US).apply {
            timeZone = DHAKA_TIMEZONE
        }
    }

    /**
     * Consistent currency format across the entire app: "৳ 1,250.00" or "-৳ 450.00".
     */
    fun currency(paisa: Long): String {
        val major = abs(paisa) / 100.0
        val formatted = currencyDecimal.get()!!.format(major)
        return if (paisa < 0) "-৳ $formatted" else "৳ $formatted"
    }

    fun signedCurrencyDelta(paisa: Long): String {
        val major = abs(paisa) / 100.0
        val formatted = currencyDecimal.get()!!.format(major)
        return when {
            paisa > 0 -> "+৳ $formatted"
            paisa < 0 -> "-৳ $formatted"
            else -> "৳ 0.00"
        }
    }

    fun count(value: Number): String = integerFormat.get()!!.format(value)

    fun percent(value: Double): String = "${percentFormat.get()!!.format(value)}%"

    fun signedPercent(value: Double): String {
        val formatted = percentFormat.get()!!.format(abs(value))
        return when {
            value > 0.0 -> "+$formatted%"
            value < 0.0 -> "-$formatted%"
            else -> "0.0%"
        }
    }

    fun date(epochMillis: Long): String {
        val targetPattern = activeDatePattern
        val current = dateFormatCache.get()!!
        val sdf = if (current.first == targetPattern) {
            current.second
        } else {
            SimpleDateFormat(targetPattern, Locale.US).apply {
                timeZone = DHAKA_TIMEZONE
            }.also { dateFormatCache.set(targetPattern to it) }
        }
        return sdf.format(Date(epochMillis))
    }

    fun shortDay(epochMillis: Long): String {
        return shortDayFormatter.get()!!.format(Date(epochMillis))
    }

    fun yearMonth(epochMillis: Long): String {
        return monthFormatter.get()!!.format(Date(epochMillis))
    }

    fun dateTime(epochMillis: Long): String {
        return dateTimeFormatter.get()!!.format(Date(epochMillis))
    }

    fun currentYearMonth(): String {
        return monthFormatter.get()!!.format(Date(System.currentTimeMillis()))
    }

    fun startOfTodayMillis(): Long {
        return Calendar.getInstance(DHAKA_TIMEZONE, Locale.US).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun daysAgoMillis(days: Long): Long {
        return daysAgoFromMillis(System.currentTimeMillis(), days)
    }

    fun startOfDayMillis(epochMillis: Long): Long {
        return Calendar.getInstance(DHAKA_TIMEZONE, Locale.US).apply {
            timeInMillis = epochMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfDayMillis(epochMillis: Long): Long {
        return Calendar.getInstance(DHAKA_TIMEZONE, Locale.US).apply {
            timeInMillis = epochMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun daysAgoFromMillis(anchorMillis: Long, days: Long): Long {
        return Calendar.getInstance(DHAKA_TIMEZONE, Locale.US).apply {
            timeInMillis = anchorMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -days.toInt())
        }.timeInMillis
    }

    fun parseMajorToPaisa(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        val bd = cleaned.toBigDecimalOrNull() ?: return null
        return bd.movePointRight(2).longValueExactOrNull()
    }

    private fun BigDecimal.longValueExactOrNull(): Long? {
        return try {
            this.setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: ArithmeticException) {
            null
        }
    }
}
