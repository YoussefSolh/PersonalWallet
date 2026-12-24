package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class StartCurrencyTest {
    @Test
    fun `it is the money of the country the phone is from`() {
        assertThat(StartCurrency.codeFor(listOf("DE"))).isEqualTo("EUR")
        assertThat(StartCurrency.codeFor(listOf("EG", "US"))).isEqualTo("EGP")
    }

    @Test
    fun `a country without a currency of its own is skipped, and nothing known means the dollar`() {
        assertThat(StartCurrency.codeFor(listOf("AQ", "JP"))).isEqualTo("JPY")
        assertThat(StartCurrency.codeFor(listOf("419"))).isEqualTo("USD")
        assertThat(StartCurrency.codeFor(emptyList())).isEqualTo("USD")
    }
}
