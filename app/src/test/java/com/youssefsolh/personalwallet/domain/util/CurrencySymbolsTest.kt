package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Currency
import org.junit.Test
import java.util.Locale

class CurrencySymbolsTest {

    private fun currency(code: String, symbol: String) = Currency(code = code, name = code, symbol = symbol)

    private fun shown(vararg currencies: Pair<String, String>): Map<String, String> =
        currencies.map { (code, symbol) -> currency(code, symbol) }.withShownSymbols().associate { it.code to it.shownSymbol }

    @Test
    fun `a symbol nobody else has is shown as it is stored`() {
        assertThat(shown("USD" to "$", "EUR" to "€", "GBP" to "£")).containsExactly("USD", "$", "EUR", "€", "GBP", "£")
        // Also one that the user has thought of
        assertThat(shown("USD" to "bucks", "EUR" to "€")).containsExactly("USD", "bucks", "EUR", "€")
    }

    @Test
    fun `two currencies with the same symbol both get a clear one`() {
        assertThat(shown("USD" to "$", "CAD" to "$", "EUR" to "€")).containsExactly("USD", "US$", "CAD", "CA$", "EUR", "€")
        assertThat(shown("GBP" to "£", "EGP" to "£")).containsExactly("GBP", "UK£", "EGP", "E£")
        assertThat(shown("SEK" to "kr", "NOK" to "kr")).containsExactly("SEK", "SEK", "NOK", "NOK")
        // A point more or less does not tell them apart
        assertThat(shown("INR" to "Rs.", "PKR" to "Rs").values.toSet()).hasSize(2)
        assertThat(shown("JPY" to "¥", "CNY" to "¥")).containsExactly("JPY", "JP¥", "CNY", "CN¥")
    }

    @Test
    fun `a clear symbol that a third currency has taken does not help`() {
        assertThat(shown("USD" to "$", "MXN" to "$", "PTS" to "US$"))
            .containsExactly("USD", "USD", "MXN", "MX$", "PTS", "PTS")
        // Somebody's own currency with the symbol of a known one
        assertThat(shown("EUR" to "€", "PTS" to "€")).containsExactly("EUR", "EUR", "PTS", "PTS")
    }

    @Test
    fun `a currency without a symbol is shown with its code`() {
        assertThat(shown("PTS" to " ", "USD" to "$")).containsExactly("PTS", "PTS", "USD", "$")
    }

    @Test
    fun `all the clear symbols are different`() {
        val clear = CurrencySymbols.codes.associateWith { CurrencySymbols.comparable(CurrencySymbols.clear(it)) }
        val shared = clear.entries.groupBy({ it.value }, { it.key }).filterValues { it.size > 1 }
        assertThat(shared).isEmpty()
        for (symbol in clear.values) assertThat(symbol).isNotEmpty()
    }

    /** Whatever two currencies somebody has, their amounts can be told apart. */
    @Test
    fun `any two currencies are told apart`() {
        for (locale in listOf(Locale.US, Locale("ar", "EG"), Locale("es", "MX"), Locale("en", "IN"))) {
            val all = CurrencyCatalog.all(locale)
            val stored = all.map { currency(it.code, it.symbol) }
            for (first in stored) for (second in stored) {
                if (first.code >= second.code) continue
                val (a, b) = listOf(first, second).withShownSymbols()
                assertWithMessage("${first.code} and ${second.code} in $locale").that(a.shownSymbol).isNotEqualTo(b.shownSymbol)
            }
        }
    }
}
