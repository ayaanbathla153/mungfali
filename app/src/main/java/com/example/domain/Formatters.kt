package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

object Formatters {

    private val shortDateFormat get() = SimpleDateFormat("dd MMM", Locale.ENGLISH)
    private val fullDateFormat get() = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
    private val dateTimeFormat get() = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
    private val monthKeyFormat get() = SimpleDateFormat("MMM yyyy", Locale.ENGLISH)
    private val invoiceDatePrefixFormat get() = SimpleDateFormat("yyyyMMdd", Locale.ENGLISH)

    /**
     * Formats integer paise into Indian Rupee format with Indian comma grouping (e.g. ₹1,25,000 or ₹12,500.50).
     */
    fun formatRupees(paise: Long, showZeroPaise: Boolean = false): String {
        val negative = paise < 0
        val absPaise = abs(paise)
        val rupees = absPaise / 100
        val remPaise = absPaise % 100
        val grouped = formatIndianNumber(rupees)
        val sign = if (negative) "-" else ""
        return if (remPaise > 0 || showZeroPaise) {
            "$sign₹$grouped.${remPaise.toString().padStart(2, '0')}"
        } else {
            "$sign₹$grouped"
        }
    }

    fun formatIndianNumber(value: Long): String {
        val s = abs(value).toString()
        if (s.length <= 3) return if (value < 0) "-$s" else s
        val lastThree = s.takeLast(3)
        val rest = s.dropLast(3)
        val sb = StringBuilder()
        var count = 0
        for (i in rest.length - 1 downTo 0) {
            sb.append(rest[i])
            count++
            if (count == 2 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        val prefix = sb.reverse().toString()
        return (if (value < 0) "-" else "") + "$prefix,$lastThree"
    }

    /**
     * Parses a decimal rupee string (e.g. "125.50") to exact integer paise via BigDecimal.
     */
    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "")
        if (cleaned.isEmpty()) return 0L
        return try {
            BigDecimal(cleaned)
                .multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun paiseToInputString(paise: Long): String {
        if (paise == 0L) return ""
        val rupees = paise / 100
        val rem = abs(paise % 100)
        return if (rem == 0L) rupees.toString() else "$rupees.${rem.toString().padStart(2, '0')}"
    }

    /**
     * Parses a weight string in kg or quintals to exact integer grams via BigDecimal.
     */
    fun parseWeightToGrams(input: String, unit: com.example.model.WeightUnit): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return 0L
        val multiplier = when (unit) {
            com.example.model.WeightUnit.KG -> BigDecimal(1_000)
            com.example.model.WeightUnit.QUINTAL -> BigDecimal(100_000)
        }
        return try {
            BigDecimal(cleaned)
                .multiply(multiplier)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun formatWeight(grams: Long, preferQuintal: Boolean = false): String {
        val sign = if (grams < 0) "-" else ""
        val absG = abs(grams)
        if (absG == 0L) return "0 kg"
        if (absG < 1_000L) return "$sign${absG} g"
        if (preferQuintal && absG >= 100_000L) {
            val qtl = BigDecimal(absG).divide(BigDecimal(100_000), 2, RoundingMode.HALF_UP).stripTrailingZeros()
            return "$sign${qtl.toPlainString()} qtl"
        }
        val kg = BigDecimal(absG).divide(BigDecimal(1_000), 2, RoundingMode.HALF_UP).stripTrailingZeros()
        return "$sign${kg.toPlainString()} kg"
    }

    fun formatPacketWeight(grams: Long): String {
        return if (grams < 1000L) "${grams}g" else {
            val kg = BigDecimal(grams).divide(BigDecimal(1000), 2, RoundingMode.HALF_UP).stripTrailingZeros()
            "${kg.toPlainString()}kg"
        }
    }

    fun formatPercent(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0.0%"
        return String.format(Locale.ENGLISH, "%.1f%%", value)
    }

    fun formatShortDate(millis: Long): String = if (millis <= 0L) "—" else shortDateFormat.format(Date(millis))
    fun formatFullDate(millis: Long): String = if (millis <= 0L) "—" else fullDateFormat.format(Date(millis))
    fun formatDateTime(millis: Long): String = if (millis <= 0L) "—" else dateTimeFormat.format(Date(millis))
    fun formatMonthKey(millis: Long): String = if (millis <= 0L) "Unknown" else monthKeyFormat.format(Date(millis))

    fun startOfTodayMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun endOfDayMillis(millis: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }
        return cal.timeInMillis
    }

    fun daysAgoStartMillis(days: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfTodayMillis(nowMillis)
            add(Calendar.DAY_OF_YEAR, -days)
        }
        return cal.timeInMillis
    }

    fun startOfMonthMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = startOfTodayMillis(nowMillis)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.timeInMillis
    }

    fun generateId(prefix: String): String {
        val shortUuid = UUID.randomUUID().toString().replace("-", "").take(12)
        return "${prefix}_${shortUuid}"
    }

    fun generateInvoiceNumber(dateMillis: Long, existingCount: Int): String {
        val datePart = invoiceDatePrefixFormat.format(Date(dateMillis))
        val seq = (existingCount + 1).toString().padStart(3, '0')
        val rand = UUID.randomUUID().toString().take(3).uppercase(Locale.ENGLISH)
        return "INV-$datePart-$seq$rand"
    }

    fun generateBatchCode(dateMillis: Long, existingCount: Int): String {
        val datePart = invoiceDatePrefixFormat.format(Date(dateMillis))
        val seq = (existingCount + 1).toString().padStart(2, '0')
        return "PK-$datePart-$seq"
    }

    fun generatePairingCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val sb = StringBuilder("MK")
        val random = java.security.SecureRandom()
        repeat(6) { sb.append(chars[random.nextInt(chars.length)]) }
        return sb.toString()
    }

    fun hashPin(pin: String): String {
        val clean = pin.trim()
        if (clean.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("mungfali_khata_v1:$clean".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sanitizePhoneForWhatsApp(phone: String): String {
        val digits = phone.filter { it.isDigit() }
        return when {
            digits.length == 10 -> "91$digits"
            digits.startsWith("0") && digits.length == 11 -> "91${digits.drop(1)}"
            else -> digits
        }
    }
}
