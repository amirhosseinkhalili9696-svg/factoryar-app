package com.example.core.util

import java.math.BigDecimal
import java.math.RoundingMode

fun BigDecimal.normalized(): BigDecimal {
    if (compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
    val stripped = stripTrailingZeros()
    return if (stripped.scale() < 0) stripped.setScale(0) else stripped
}

object PersianNumberUtils {
    private val persianDigits = charArrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')

    const val MAX_QUANTITY_INPUT_LENGTH = 18
    const val MAX_QUANTITY_SCALE = 6
    const val MAX_QUANTITY_INTEGER_DIGITS = 9
    const val MAX_PRICE_INPUT_LENGTH = 19

    fun toPersianDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '0'..'9' -> sb.append(persianDigits[ch - '0'])
                in '\u0660'..'\u0669' -> sb.append(persianDigits[ch - '\u0660'])
                ',' -> sb.append('٬')
                '.' -> sb.append('٫')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun toEnglishDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '۰'..'۹' -> sb.append(('0' + (ch - '۰')))
                in '\u0660'..'\u0669' -> sb.append(('0' + (ch - '\u0660')))
                '٬', ',' -> {} // strip thousands separators
                '٫' -> sb.append('.')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    fun formatLong(value: Long): String {
        val isNegative = value < 0
        val absStr = if (value == Long.MIN_VALUE) {
            "9223372036854775808"
        } else {
            kotlin.math.abs(value).toString()
        }
        val sb = StringBuilder(absStr.length + absStr.length / 3 + 1)
        var count = 0
        for (i in absStr.length - 1 downTo 0) {
            sb.append(absStr[i])
            count++
            if (count % 3 == 0 && i != 0) {
                sb.append('٬')
            }
        }
        if (isNegative) sb.append('-')
        return toPersianDigits(sb.reverse().toString())
    }

    fun formatRial(amount: Long, compact: Boolean = false): String {
        if (compact && (amount == Long.MIN_VALUE || kotlin.math.abs(amount) >= 1_000_000_000L)) {
            val billions = BigDecimal.valueOf(amount)
                .divide(BigDecimal.valueOf(1_000_000_000L), 3, RoundingMode.HALF_UP)
                .normalized()
            return "${formatQuantity(billions)} میلیارد ریال"
        }
        return "${formatLong(amount)} ریال"
    }

    fun formatQuantity(quantity: BigDecimal): String {
        val clean = quantity.normalized()
        val plain = clean.toPlainString()
        val isNegative = plain.startsWith("-")
        val unsigned = if (isNegative) plain.substring(1) else plain
        val dotIndex = unsigned.indexOf('.')
        val intPart = if (dotIndex >= 0) unsigned.substring(0, dotIndex) else unsigned
        val fracPart = if (dotIndex >= 0) unsigned.substring(dotIndex + 1) else ""

        val intFormatted = StringBuilder(intPart.length + intPart.length / 3)
        var count = 0
        for (i in intPart.length - 1 downTo 0) {
            intFormatted.append(intPart[i])
            count++
            if (count % 3 == 0 && i != 0) {
                intFormatted.append('٬')
            }
        }
        intFormatted.reverse()

        val combined = buildString {
            if (isNegative) append('-')
            append(intFormatted)
            if (fracPart.isNotEmpty()) {
                append('٫')
                append(fracPart)
            }
        }
        return toPersianDigits(combined)
    }

    fun formatInvoiceNumber(number: Int, minDigits: Int = 4): String {
        val padded = number.toString().padStart(minDigits, '0')
        return toPersianDigits(padded)
    }

    /**
     * Parses a user-entered decimal quantity directly from normalized String to BigDecimal.
     * Rejects empty/blank, NaN, Infinity, scientific notation, negative or zero values,
     * and inputs exceeding supported precision/length.
     */
    fun parsePositiveQuantity(input: String): Result<BigDecimal> {
        val clean = toEnglishDigits(input).replace(" ", "")
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("مقدار را وارد کنید."))
        }
        if (clean.contains("NaN", ignoreCase = true) ||
            clean.contains("Infinity", ignoreCase = true) ||
            clean.contains('e', ignoreCase = true)
        ) {
            return Result.failure(IllegalArgumentException("مقدار عددی نامعتبر است."))
        }
        if (clean.length > MAX_QUANTITY_INPUT_LENGTH) {
            return Result.failure(IllegalArgumentException("طول مقدار واردشده بیش از حد مجاز است."))
        }
        if (clean.startsWith("-")) {
            return Result.failure(IllegalArgumentException("مقدار باید بزرگ‌تر از صفر باشد."))
        }
        val unsigned = if (clean.startsWith("+")) clean.substring(1) else clean
        if (!unsigned.matches(Regex("^\\d+(\\.\\d+)?$"))) {
            return Result.failure(IllegalArgumentException("فرمت مقدار واردشده معتبر نیست."))
        }
        val parts = unsigned.split('.')
        val intPart = parts[0].trimStart('0').ifEmpty { "0" }
        if (intPart.length > MAX_QUANTITY_INTEGER_DIGITS) {
            return Result.failure(
                IllegalArgumentException("بخش صحیح مقدار نمی‌تواند بیش از ۹ رقم باشد.")
            )
        }
        val fracPart = parts.getOrNull(1) ?: ""
        if (fracPart.length > MAX_QUANTITY_SCALE) {
            return Result.failure(
                IllegalArgumentException("حداکثر ۶ رقم اعشار مجاز است.")
            )
        }
        val bd = runCatching { BigDecimal(unsigned).normalized() }.getOrElse {
            return Result.failure(IllegalArgumentException("مقدار عددی نامعتبر است."))
        }
        if (bd <= BigDecimal.ZERO) {
            return Result.failure(IllegalArgumentException("مقدار باید بزرگ‌تر از صفر باشد."))
        }
        return Result.success(bd)
    }

    fun parsePositiveQuantityOrNull(input: String): BigDecimal? =
        parsePositiveQuantity(input).getOrNull()

    fun parseNonNegativeLong(input: String): Result<Long> {
        val clean = toEnglishDigits(input).replace(" ", "")
        if (clean.isEmpty()) {
            return Result.failure(IllegalArgumentException("مبلغ را وارد کنید."))
        }
        if (clean.contains("NaN", ignoreCase = true) ||
            clean.contains("Infinity", ignoreCase = true)
        ) {
            return Result.failure(IllegalArgumentException("مبلغ واردشده نامعتبر است."))
        }
        if (clean.startsWith("-")) {
            return Result.failure(IllegalArgumentException("مبلغ نمی‌تواند منفی باشد."))
        }
        if (clean.length > MAX_PRICE_INPUT_LENGTH || !clean.matches(Regex("^\\d+$"))) {
            return Result.failure(IllegalArgumentException("مبلغ باید یک عدد صحیح معتبر باشد."))
        }
        val parsed = clean.toLongOrNull()
            ?: return Result.failure(IllegalArgumentException("مبلغ واردشده بیش از حد مجاز است."))
        return Result.success(parsed)
    }

    fun parseLongOrNull(input: String): Long? = parseNonNegativeLong(input).getOrNull()

    fun safeAdd(a: Long, b: Long): Long {
        return try {
            Math.addExact(a, b)
        } catch (e: ArithmeticException) {
            throw ArithmeticException("جمع مبالغ از حداکثر مقدار مجاز بیشتر است (سرریز محاسباتی).")
        }
    }

    fun safeSum(values: Iterable<Long>): Long {
        var acc = 0L
        for (v in values) {
            acc = safeAdd(acc, v)
        }
        return acc
    }
}
