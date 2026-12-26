package com.youssefsolh.personalwallet.domain.receipt

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.receipt.ReceiptCheck.Companion.dayNumber
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random
import kotlin.system.measureTimeMillis

class ReceiptReaderTest {
    private val check = ReceiptCheck(emptyList())

    private fun total(text: String, currency: String = "EUR"): String? = check.read(text.trimIndent(), currency).amount?.toPlainString()
    private fun day(text: String, currency: String = "EUR"): Long? = check.read(text, currency).day

    @Test
    fun `receipts in ten languages are read, and none is read wrongly`() {
        val result = ReceiptCheck(writtenReceipts)
        result.nothingIsWrong()
        assertThat(result.withoutTotal).containsExactly("THE OLD MILL DINER", "SUPER U VILLAGE", "出租车发票")
        assertThat(result.proven).isAtLeast(20)
    }

    @Test
    fun `a sum that the other numbers make up is proven, one that is only there twice is not`() {
        assertThat(check.read("Bread 2.50\nMilk 1.50\nTOTAL 4.00", "EUR").isProven).isTrue()
        assertThat(check.read("Subtotal 10.00\nVAT 2.00\nTOTAL 12.00", "EUR").isProven).isTrue()
        assertThat(check.read("TOTAL 12.00\nCash 20.00\nChange 8.00", "EUR").isProven).isTrue()
        val twice = check.read("TOTAL 12.00\nAmount due 12.00\nVISA 12.00", "EUR")
        assertThat(twice.amount).isEqualTo(BigDecimal("12.00"))
        assertThat(twice.isProven).isFalse()
    }

    @Test
    fun `nothing is taken when two numbers could be it`() {
        assertThat(total("TOTAL 12.00\nTOTAL 21.00")).isNull()
        assertThat(total("TOTAL 12.00 2.00")).isNull()
        assertThat(total("Coffee 3.00\nCake 4.00")).isNull()
        assertThat(total("Subtotal 7.00\nVAT 1.00")).isNull()
        assertThat(total("Coat 45.00\nTOTAL 12.00")).isNull()
        assertThat(total("TOTAL 12.00\nCash 20.00\nChange 5.00")).isNull()
        assertThat(total("TOTAL 12.00\nCash 10.00")).isNull()
        // Two thousand, or two things for three hundred each
        assertThat(total("TOTAL 2 300.00")).isNull()
        assertThat(total("One 1 100.00\nTwo 1 200.00\nTOTAL 2 300.00")).isEqualTo("2300.00")
        assertThat(total("TOTAL 2\u00A0300,00")).isEqualTo("2300.00")
    }

    @Test
    fun `names and amounts in two blocks are not put together`() {
        assertThat(total("Subtotal\nVAT\nTOTAL\n168.73\n13.50\n182.23")).isNull()
        assertThat(total("TOTAL\nCash\nChange\n182.23\n200.00\n17.77")).isNull()
        assertThat(total("Bread 2.50\nAmount due\n12.50\nThank you")).isEqualTo("12.50")
    }

    @Test
    fun `numbers that are no money are left alone`() {
        assertThat(total("TOTAL 12.00\n**** **** **** 1234\nTel 0555 018 2277\nAuth 048213\n24.12.2026 18.45\nItems 5")).isEqualTo("12.00")
        assertThat(total("TOTAL.......12.00")).isEqualTo("12.00")
        assertThat(total("TOTAL: ***12.00")).isEqualTo("12.00")
        assertThat(total("Total weight 1.250kg")).isNull()
        assertThat(total("TOTAL 12.5")).isNull()
        assertThat(total("TOTAL 12.000")).isNull()
        assertThat(total("TOTAL 12.00 / 3.00")).isNull()
    }

    @Test
    fun `amounts are read as each currency writes them`() {
        assertThat(total("TOTAL 1.234,50 €")).isEqualTo("1234.50")
        assertThat(total("TOTAL 1,23,456.00", "INR")).isEqualTo("123456.00")
        assertThat(total("TOTAL Rp 1.250.000", "IDR")).isEqualTo("1250000")
        assertThat(total("TOTAL 3", "IDR")).isNull()
        assertThat(total("الإجمالي ٤٫٧٥٠ د.ك", "KWD")).isEqualTo("4.750")
        assertThat(total("合计：￥86.40", "CNY")).isEqualTo("86.40")
        // A sign that was taken for a digit
        assertThat(total("कुल ३118.20", "INR")).isNull()
    }

    @Test
    fun `an amount in another currency than that of the wallet is left out`() {
        assertThat(total("TOTAL 12.00 €", "USD")).isNull()
        assertThat(total("TOTAL USD 12.00")).isNull()
        assertThat(total("TOTAL R$ 12,00", "USD")).isNull()
        assertThat(total("TOTAL $12.00", "CAD")).isEqualTo("12.00")
        assertThat(total("TOTAL GBP 12.00", "GBP")).isEqualTo("12.00")
    }

    @Test
    fun `a day is taken only when there is one way to read it`() {
        val christmasEve = dayNumber("2026-12-24")
        for (date in listOf("24.12.2026", "24/12/26", "2026-12-24", "24 Dec 2026", "Dec 24, 2026", "24 décembre 2026", "٢٤/١٢/٢٠٢٦", "2026年12月24日", "24 декабря 2026")) {
            assertWithMessage(date).that(day("Shop\n$date 18:45")).isEqualTo(christmasEve)
        }
        assertThat(day("05/11/2026")).isEqualTo(dayNumber("2026-11-05"))
        assertThat(day("05/11/2026", "USD")).isNull()
        assertThat(day("12/24/2026", "USD")).isEqualTo(christmasEve)
        assertThat(day("24.12.2026\n23.12.2026")).isNull()
        assertThat(day("24.12.2026\nReturn by 23.01.2027")).isEqualTo(christmasEve)
        assertThat(day("24.12.2026\nValid until 25.12.2026")).isEqualTo(christmasEve)
        assertThat(day("27.12.2026")).isNull()
        assertThat(day("24.12.2024")).isNull()
        assertThat(day("31.02.2026")).isNull()
    }

    @Test
    fun `no text makes it fail or takes long`() {
        val random = Random(1)
        val signs = "0123456789.,:/-*x €$%\n\t\u0000\u202E\u200F٠٣१ৎTOTAL合计سش".toList()
        val texts = List(200) { String(CharArray(3_000) { signs.random(random) }) } + listOf(
            "1".repeat(1_000_000), "1 ".repeat(500_000), "1.".repeat(500_000), "x".repeat(500_000) + "1", "TOTAL ".repeat(200_000), "\n".repeat(1_000_000),
            "TOTAL 1.00\n".repeat(100_000), "\uFDFA".repeat(100_000), "\uD800".repeat(1_000), "\u0301".repeat(100_000), "[A-Z]*(((", ""
        )
        val slowest = texts.maxOf { text -> measureTimeMillis { check.read(text, "EUR") } }
        assertThat(slowest).isLessThan(5_000)
    }

    @Test
    fun `three lines are a receipt, and fewer are a sentence`() {
        assertThat(ReceiptReader.isReceipt("coffee 3.50 yesterday cash")).isFalse()
        assertThat(ReceiptReader.isReceipt("coffee 3.50\n\nyesterday\n")).isFalse()
        assertThat(ReceiptReader.isReceipt("Shop\nBread 2.50\nTOTAL 2.50")).isTrue()
    }
}
