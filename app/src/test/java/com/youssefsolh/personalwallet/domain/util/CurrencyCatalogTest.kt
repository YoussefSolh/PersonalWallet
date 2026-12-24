package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class CurrencyCatalogTest {

    @Test
    fun `it holds what people pay with today, and nothing else`() {
        val codes = CurrencyCatalog.all(Locale.ENGLISH).map { it.code }

        assertThat(codes).containsAtLeast(
            "USD", "EUR", "CNY", "INR", "SAR", "EGP", "JOD", "BDT", "BRL", "RUB", "IDR", "GBP", "JPY", "XOF"
        )
        assertThat(codes).containsNoDuplicates()
        assertThat(codes).containsNoneOf("DEM", "FRF", "XAU", "XXX", "XTS")
        assertThat(codes.size).isGreaterThan(140)
    }

    @Test
    fun `names are in the language asked for and sorted in it`() {
        val french = CurrencyCatalog.all(Locale.FRENCH)
        assertThat(french.single { it.code == "USD" }.name).isEqualTo("Dollar des États-Unis")
        val collator = java.text.Collator.getInstance(Locale.FRENCH)
        assertThat(french.map { it.name }).isInOrder(collator)
    }

    @Test
    fun `a country leads to its currency`() {
        val expected = mapOf("EG" to "EGP", "jo" to "JOD", "FR" to "EUR", "QA" to "QAR", "BR" to "BRL", "ID" to "IDR")
        assertThat(expected.keys.associateWith { CurrencyCatalog.codeForCountry(it) }).isEqualTo(expected)
        listOf(null, "", "419", "ZZ", "AQ").forEach { assertThat(CurrencyCatalog.codeForCountry(it)).isNull() }
    }

    @Test
    fun `an unknown code is not found`() {
        assertThat(CurrencyCatalog.find("KWD", Locale.ENGLISH)?.decimals).isEqualTo(3)
        assertThat(CurrencyCatalog.find("POINTS")).isNull()
        assertThat(CurrencyCatalog.find("DEM")).isNull()
    }
}
