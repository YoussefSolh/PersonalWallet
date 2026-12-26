package com.youssefsolh.personalwallet.domain.receipt

import com.youssefsolh.personalwallet.domain.receipt.ReceiptDayFinder.Companion.dayOf
import java.math.BigDecimal
import kotlin.io.encoding.Base64

/**
 * Reads the QR codes that the tax offices of some countries want on a receipt, and that hold what was paid and when.
 * Every other code says nothing. An address in a code is only read, never opened. Refunds are left out: that is
 * money that came back.
 */
internal object ReceiptCodes {
    /** The longest one has signatures in it. A QR code can hold about four thousand signs. */
    const val MAX_LENGTH = 4_500

    fun read(code: String, today: Long): ReadReceipt? {
        if (code.length > MAX_LENGTH) return null
        val found = find(code) ?: return null
        return found.copy(day = found.day?.takeIf(ReceiptDayFinder(today)::isPossible))
    }

    fun isKnown(code: String): Boolean = code.length <= MAX_LENGTH && find(code) != null

    private fun find(code: String): ReadReceipt? = readRussian(code) ?: readSpanish(code) ?: readSaudi(code)

    /** "t=20261213T1807&s=1284.60&fn=...&i=...&fp=...&n=1". The last one says that it is a sale. */
    private fun readRussian(code: String): ReadReceipt? {
        val fields = fieldsOf(code)
        if (!fields.keys.containsAll(listOf("t", "s", "fn", "i", "fp")) || fields["n"] != "1") return null
        val time = fields.getValue("t")
        val day = time.takeIf { RUSSIAN_TIME.matches(it) }?.let { dayOf(it.take(4).toInt(), it.substring(4, 6).toInt(), it.substring(6, 8).toInt()) }
        return amountOf(fields.getValue("s"))?.let { ReadReceipt(it, "RUB", isProven = true, day) }
    }

    /** The address where an invoice can be checked: "...ValidarQR?nif=...&numserie=...&fecha=13-12-2026&importe=12.50". */
    private fun readSpanish(code: String): ReadReceipt? {
        val address = code.substringBefore('?')
        if (!SPANISH_ADDRESS.matches(address)) return null
        val fields = fieldsOf(code.substringAfter('?', ""))
        val day = fields["fecha"]?.let(SPANISH_DAY::matchEntire)?.destructured?.let { (day, month, year) -> dayOf(year.toInt(), month.toInt(), day.toInt()) }
        return fields["importe"]?.let(::amountOf)?.let { ReadReceipt(it, "EUR", isProven = true, day) }
    }

    /** Five fields, each with its number and its length in one byte: seller, tax number, time, total and tax. More may follow. */
    private fun readSaudi(code: String): ReadReceipt? {
        val bytes = try {
            Base64.decode(code.trim())
        } catch (_: IllegalArgumentException) {
            return null
        }
        val fields = mutableListOf<String>()
        var place = 0
        while (fields.size < SAUDI_FIELDS) {
            if (place + 2 > bytes.size || bytes[place].toInt() != fields.size + 1) return null
            val end = place + 2 + (bytes[place + 1].toInt() and 0xFF)
            if (end > bytes.size) return null
            fields += bytes.decodeToString(place + 2, end)
            place = end
        }
        if (!SAUDI_TAX_NUMBER.matches(fields[1])) return null
        val total = amountOf(fields[3]) ?: return null
        val tax = fields[4].takeIf { PLAIN_AMOUNT.matches(it) }?.let(::BigDecimal) ?: return null
        return if (tax < total) ReadReceipt(total, "SAR", isProven = true, saudiDay(fields[2])) else null
    }

    /** Some tills write the time of Greenwich and some their own with the same sign. In the last hours that can be two days. */
    private fun saudiDay(time: String): Long? {
        val (year, month, day, hour) = SAUDI_TIME.find(time)?.destructured ?: return null
        val isUnclear = time.endsWith('Z') && hour.toInt() >= 24 - SAUDI_OFFSET_HOURS
        return if (isUnclear) null else dayOf(year.toInt(), month.toInt(), day.toInt())
    }

    private fun fieldsOf(text: String): Map<String, String> =
        text.split('&', limit = MOST_FIELDS).filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }

    private fun amountOf(text: String): BigDecimal? = text.takeIf { PLAIN_AMOUNT.matches(it) }?.let(::BigDecimal)?.takeIf { it.signum() > 0 }

    private const val MOST_FIELDS = 30
    private const val SAUDI_FIELDS = 5
    private const val SAUDI_OFFSET_HOURS = 3
    private val PLAIN_AMOUNT = Regex("[0-9]{1,9}(?:\\.[0-9]{1,2})?")
    private val RUSSIAN_TIME = Regex("[0-9]{8}T[0-9]{4}(?:[0-9]{2})?")
    private val SPANISH_ADDRESS = Regex("https://(?:[a-z0-9]{1,20}\\.)?agenciatributaria\\.gob\\.es/[A-Za-z0-9/._-]{0,100}ValidarQR", RegexOption.IGNORE_CASE)
    private val SPANISH_DAY = Regex("([0-9]{2})-([0-9]{2})-([0-9]{4})")
    private val SAUDI_TAX_NUMBER = Regex("3[0-9]{13}3")
    private val SAUDI_TIME = Regex("^([0-9]{4})-([0-9]{2})-([0-9]{2})[T ]([0-9]{2}):")
}
