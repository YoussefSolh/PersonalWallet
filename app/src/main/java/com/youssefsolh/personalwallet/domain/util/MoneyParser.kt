package com.youssefsolh.personalwallet.domain.util

import java.math.BigDecimal

/**
 * Parses amounts typed by the user straight to [BigDecimal], never through Double.
 *
 * Accepts "." or "," as the decimal separator. When both appear, the last one is the
 * decimal separator and the other is treated as grouping ("1,234.50" and "1.234,50").
 * Exponents, letters and more than [MAX_SCALE] decimal places are rejected.
 */
object MoneyParser {
    const val MAX_SCALE = 2

    sealed class Result {
        data class Ok(val value: BigDecimal) : Result()
        data class Error(val reason: Reason) : Result()
    }

    /** Why the text is not an acceptable amount. The screens turn this into a message. */
    enum class Reason { REQUIRED, INVALID, TOO_MANY_DECIMALS, NOT_POSITIVE }

    fun parse(
        input: String,
        allowZero: Boolean = false,
        allowNegative: Boolean = false
    ): Result {
        var text = input.trim().replace(" ", "").replace("\u00A0", "")
        if (text.isEmpty()) return Result.Error(Reason.REQUIRED)

        var negative = false
        if (text.startsWith("-")) {
            negative = true
            text = text.substring(1)
        }
        if (text.isEmpty() || !text.all { it.isDigit() || it == '.' || it == ',' }) {
            return Result.Error(Reason.INVALID)
        }

        val lastDot = text.lastIndexOf('.')
        val lastComma = text.lastIndexOf(',')
        val decimalIndex = maxOf(lastDot, lastComma)
        val normalized = if (decimalIndex < 0) {
            text
        } else {
            val intPart = text.substring(0, decimalIndex)
            val fracPart = text.substring(decimalIndex + 1)
            if (fracPart.contains('.') || fracPart.contains(',')) return Result.Error(Reason.INVALID)
            val separator = text[decimalIndex]
            // Grouping characters must be the other separator
            if (intPart.contains(separator)) return Result.Error(Reason.INVALID)
            intPart.replace(",", "").replace(".", "") + "." + fracPart
        }
        if (normalized == ".") return Result.Error(Reason.INVALID)

        val value = try {
            BigDecimal(if (normalized.startsWith(".")) "0$normalized" else normalized)
        } catch (e: NumberFormatException) {
            return Result.Error(Reason.INVALID)
        }
        if (value.scale() > MAX_SCALE && value.stripTrailingZeros().scale() > MAX_SCALE) {
            return Result.Error(Reason.TOO_MANY_DECIMALS)
        }
        val signed = if (negative) value.negate() else value
        return when {
            signed.signum() < 0 && !allowNegative -> Result.Error(Reason.NOT_POSITIVE)
            signed.signum() == 0 && !allowZero -> Result.Error(Reason.NOT_POSITIVE)
            else -> Result.Ok(signed.setScale(MAX_SCALE))
        }
    }

    /** The parsed value, or null when [input] is not a valid amount. */
    fun parseOrNull(input: String, allowZero: Boolean = false, allowNegative: Boolean = false): BigDecimal? =
        (parse(input, allowZero, allowNegative) as? Result.Ok)?.value
}
