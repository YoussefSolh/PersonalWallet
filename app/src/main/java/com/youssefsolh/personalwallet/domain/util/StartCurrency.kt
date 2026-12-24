package com.youssefsolh.personalwallet.domain.util

/** The currency that a new app suggests. */
object StartCurrency {
    /** Known in every country, for a phone that does not say where it is from. */
    private const val FALLBACK = "USD"

    /** [countries] are two-letter codes, the likeliest one first. */
    fun codeFor(countries: List<String>): String =
        countries.firstNotNullOfOrNull { CurrencyCatalog.codeForCountry(it) } ?: FALLBACK
}
