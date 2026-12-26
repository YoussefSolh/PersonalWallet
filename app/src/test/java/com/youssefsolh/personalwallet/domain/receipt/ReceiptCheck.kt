package com.youssefsolh.personalwallet.domain.receipt

import com.google.common.truth.Truth.assertWithMessage
import java.util.Currency

/**
 * A made-up receipt for a test, as a program that reads pictures would copy it: a line of the text for a line of the
 * paper. [total] is what was paid in the end and [day] the day of the purchase, or null where a person could not
 * tell either.
 */
internal class TestReceipt(val total: String?, val day: String?, val currency: String, text: String) {
    val text: String = text.trimIndent().trim()
    override fun toString() = text.lineSequence().first()
}

/** Reads receipts and counts what came out. It is 26 December 2026. */
internal class ReceiptCheck(private val receipts: List<TestReceipt>) {
    private val today = dayNumber("2026-12-26")
    private val reader = ReceiptReader()

    /** The receipts whose total, or whose day, was left out although it is there. */
    val withoutTotal = mutableListOf<String>()
    val withoutDay = mutableListOf<String>()
    private val wrong = mutableListOf<String>()
    var proven = 0
        private set

    init {
        receipts.forEach(::check)
    }

    fun read(text: String, currency: String): ReadReceipt =
        reader.readText(text, ReceiptContext(today, currency, Currency.getInstance(currency).defaultFractionDigits.coerceIn(0, 3).let { if (currency == "IDR") 0 else it }))

    private fun check(receipt: TestReceipt) {
        val read = read(receipt.text, receipt.currency)
        val total = receipt.total?.toBigDecimal()
        when {
            read.amount == null -> if (total != null) withoutTotal += receipt.toString()
            total == null || read.amount.compareTo(total) != 0 -> wrong += "$receipt: ${read.amount.toPlainString()} instead of ${receipt.total}, proven: ${read.isProven}"
            read.isProven -> proven++
        }
        val day = receipt.day?.let(::dayNumber)
        when (read.day) {
            day -> Unit
            null -> withoutDay += receipt.toString()
            else -> wrong += "$receipt: day ${read.day} instead of $day"
        }
    }

    fun nothingIsWrong() = assertWithMessage("${receipts.size} receipts, $proven totals proven, without total: $withoutTotal, without day: $withoutDay").that(wrong).isEmpty()

    companion object {
        fun dayNumber(day: String): Long = day.split('-').map { it.toInt() }.let { (year, month, date) -> ReceiptDayFinder.dayOf(year, month, date)!! }
    }
}
