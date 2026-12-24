package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CurrencyDecimalsTest {

    @Test
    fun `amounts are written the way people write them`() {
        val expected = mapOf(
            "USD" to 2, "EUR" to 2, "INR" to 2, "BRL" to 2, "EGP" to 2, "DZD" to 2,
            "KWD" to 3, "BHD" to 3, "OMR" to 3, "JOD" to 3, "TND" to 3, "LYD" to 3,
            "JPY" to 0, "KRW" to 0, "VND" to 0, "XOF" to 0,
            // Two or three on paper, none in the shops
            "IDR" to 0, "IQD" to 0, "LBP" to 0, "SYP" to 0, "YER" to 0
        )
        assertThat(expected.keys.associateWith { CurrencyDecimals.of(it) }).isEqualTo(expected)
    }

    @Test
    fun `a code that nobody knows gets two`() {
        listOf("POINTS", "", "usd", "XXX").forEach { assertThat(CurrencyDecimals.of(it)).isEqualTo(2) }
    }
}
