package com.youssefsolh.personalwallet.presentation.ui.common

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import org.junit.Test

class CurrencySearchTest {

    private val currencies = listOf(
        CatalogCurrency("EUR", "Euro", "€", 2),
        CatalogCurrency("PLN", "Polnischer Złoty", "zł", 2),
        CatalogCurrency("PYG", "Guaraní paraguayo", "₲", 0),
        CatalogCurrency("KWD", "دينار كويتي", "د.ك", 3),
        CatalogCurrency("RUB", "Российский рубль", "₽", 2)
    )

    private fun found(search: String) = currencies.matching(search).map { it.code }

    @Test
    fun `it finds a part of the name, the code or the sign`() {
        assertThat(found("eur")).containsExactly("EUR")
        assertThat(found("€")).containsExactly("EUR")
        assertThat(found("KWD")).containsExactly("KWD")
        assertThat(found("كويت")).containsExactly("KWD")
        assertThat(found("РУБЛЬ")).containsExactly("RUB")
    }

    @Test
    fun `accents do not have to be typed`() {
        assertThat(found("guarani")).containsExactly("PYG")
        assertThat(found("GUARANÍ")).containsExactly("PYG")
    }

    @Test
    fun `an empty search shows all, in their order`() {
        assertThat(found("  ")).containsExactly("EUR", "PLN", "PYG", "KWD", "RUB").inOrder()
        assertThat(found("xyz")).isEmpty()
    }
}
