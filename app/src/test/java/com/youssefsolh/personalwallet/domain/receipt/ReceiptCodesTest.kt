package com.youssefsolh.personalwallet.domain.receipt

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.receipt.ReceiptCheck.Companion.dayNumber
import org.junit.Test
import java.math.BigDecimal
import kotlin.io.encoding.Base64
import kotlin.random.Random

class ReceiptCodesTest {
    private val today = dayNumber("2026-12-26")

    private fun read(code: String) = ReceiptCodes.read(code, today)

    private fun saudi(vararg fields: String): String =
        Base64.encode(fields.flatMapIndexed { place, text -> text.encodeToByteArray().let { listOf((place + 1).toByte(), it.size.toByte()) + it.toList() } }.toByteArray())

    @Test
    fun `a Russian sale is read, and a refund is not`() {
        val sale = "t=20261213T1807&s=1284.60&fn=0000000000000000&i=00000&fp=0000000000&n=1"
        assertThat(read(sale)).isEqualTo(ReadReceipt(BigDecimal("1284.60"), "RUB", true, dayNumber("2026-12-13")))
        assertThat(read(sale.replace("n=1", "n=2"))).isNull()
        assertThat(read(sale.replace("1284.60", "-5"))).isNull()
        assertThat(read(sale.replace("20261213T1807", "20271213T1807"))?.day).isNull()
        assertThat(read("t=20261213T1807&s=1284.60&n=1")).isNull()
    }

    @Test
    fun `a Saudi invoice is read from its fields`() {
        val shop = "بقالة النور"
        val number = "300000000000003"
        assertThat(read(saudi(shop, number, "2026-12-11T17:14:00Z", "57.50", "7.50")))
            .isEqualTo(ReadReceipt(BigDecimal("57.50"), "SAR", true, dayNumber("2026-12-11")))
        // With the signature that newer ones have
        assertThat(read(saudi(shop, number, "2026-12-11 17:14:00", "57.50", "7.50", "A".repeat(44)))?.amount).isEqualTo(BigDecimal("57.50"))
        // Late in the evening it may be the next day already
        assertThat(read(saudi(shop, number, "2026-12-11T22:14:00Z", "57.50", "7.50"))?.day).isNull()
        assertThat(read(saudi(shop, number, "2026-12-11T17:14:00Z", "7.50", "57.50"))).isNull()
        assertThat(read(saudi(shop, "12345", "2026-12-11T17:14:00Z", "57.50", "7.50"))).isNull()
        assertThat(read(saudi(shop, number, "2026-12-11T17:14:00Z", "57.50"))).isNull()
    }

    @Test
    fun `a Spanish invoice is read from its address, and only that of the tax office`() {
        val query = "?nif=00000000T&numserie=A-1&fecha=13-12-2026&importe=241.40"
        assertThat(read("https://www2.agenciatributaria.gob.es/wlpl/TIKE-CONT/ValidarQR$query"))
            .isEqualTo(ReadReceipt(BigDecimal("241.40"), "EUR", true, dayNumber("2026-12-13")))
        assertThat(read("https://agenciatributaria.gob.es.example.com/ValidarQR$query")).isNull()
        assertThat(read("http://www2.agenciatributaria.gob.es/ValidarQR$query")).isNull()
        assertThat(read("https://www2.agenciatributaria.gob.es/ValidarQR" + query.replace("241.40", "-241.40"))).isNull()
    }

    @Test
    fun `any other code says nothing and does no harm`() {
        val random = Random(1)
        val codes = listOf("", "https://example.com/?s=12.00", "WIFI:S:home;;", "AQ==", "Af8=", "%%%", "=&=&=", "a".repeat(100_000)) +
            List(500) { Base64.encode(random.nextBytes(random.nextInt(200))) }
        codes.forEach { assertThat(read(it)).isNull() }
    }

    @Test
    fun `a code counts more than the text, and two codes count for nothing`() {
        val code = "t=20261213T1807&s=12.00&fn=1&i=1&fp=1&n=1"
        val context = ReceiptContext(today, "RUB", 2)
        val reader = ReceiptReader()
        assertThat(reader.readPicture(PictureContents(listOf("https://example.com", code), "TOTAL 13.00"), context).amount).isEqualTo(BigDecimal("12.00"))
        assertThat(reader.readPicture(PictureContents(listOf(code, code.replace("12.00", "15.00")), "TOTAL 13.00"), context).isEmpty).isTrue()
        assertThat(reader.readPicture(PictureContents(listOf("https://example.com"), "Tea 6.00\nPie 7.00\nTOTAL 13.00"), context).amount).isEqualTo(BigDecimal("13.00"))
        // Read off a photo and not proven by anything, it may be wrong
        assertThat(reader.readPicture(PictureContents(text = "TOTAL 13.00"), context).amount).isNull()
    }
}
