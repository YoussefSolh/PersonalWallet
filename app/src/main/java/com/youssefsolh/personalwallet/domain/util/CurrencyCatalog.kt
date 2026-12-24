package com.youssefsolh.personalwallet.domain.util

import java.util.Currency
import java.util.Locale

/** A currency of the world, before the user has added it. */
data class CatalogCurrency(
    val code: String,
    /** In the language it was asked for in. */
    val name: String,
    val symbol: String,
    val decimals: Int
)

/** The currencies that are in use somewhere today, from the lists that come with Android. */
object CurrencyCatalog {

    /** Sorted by name. */
    fun all(locale: Locale = Locale.getDefault()): List<CatalogCurrency> =
        codesInUse.map { describe(it, locale) }.sortedWith(compareBy(java.text.Collator.getInstance(locale)) { it.name })

    fun find(code: String, locale: Locale = Locale.getDefault()): CatalogCurrency? =
        code.takeIf { it in codesInUse }?.let { describe(it, locale) }

    /** What people pay with in a country, given as its two-letter code, or null when that is not known. */
    fun codeForCountry(country: String?): String? =
        country?.takeIf { it.length == 2 }?.let { code ->
            runCatching { Currency.getInstance(Locale("", code.uppercase(Locale.ROOT))) }.getOrNull()?.currencyCode
        }

    /** Java's own list also holds currencies that are gone, precious metals and test codes. */
    private val codesInUse: Set<String> by lazy {
        Locale.getISOCountries().mapNotNullTo(sortedSetOf()) { codeForCountry(it) }
    }

    private fun describe(code: String, locale: Locale): CatalogCurrency {
        val currency = Currency.getInstance(code)
        return CatalogCurrency(
            code = code,
            name = currency.getDisplayName(locale),
            symbol = currency.getSymbol(locale),
            decimals = CurrencyDecimals.of(code)
        )
    }
}
