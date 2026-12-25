package com.youssefsolh.personalwallet.domain.util

import java.text.Collator
import java.util.Currency
import java.util.Locale
import com.youssefsolh.personalwallet.domain.model.Currency as AppCurrency

/** A currency of the world, before the user has added it. */
data class CatalogCurrency(
    val code: String,
    /** In the language it was asked for in. */
    val name: String,
    val symbol: String,
    val decimals: Int
)

/** The currencies that are in use somewhere today, with the names that come with Android. */
object CurrencyCatalog {

    /** Sorted by name. */
    fun all(locale: Locale = Locale.getDefault()): List<CatalogCurrency> {
        val collator = Collator.getInstance(locale)
        val local = codeForCountry(locale.country)
        return codesInUse.map { describe(it, locale, local) }
            // Working out where a name belongs takes long, so it is done once for each
            .map { it to collator.getCollationKey(it.name) }
            .sortedBy { (_, key) -> key }
            .map { (currency, _) -> currency }
    }

    fun find(code: String, locale: Locale = Locale.getDefault()): CatalogCurrency? =
        code.takeIf { it in codesInUse }?.let { describe(it, locale, codeForCountry(locale.country)) }

    /**
     * A currency of the app the way it stands in a list. The name of one of the world's is in the
     * language of [locale], whatever it was when it was added.
     */
    fun describe(currency: AppCurrency, locale: Locale = Locale.getDefault()) = CatalogCurrency(
        code = currency.code,
        name = find(currency.code, locale)?.name ?: currency.name,
        symbol = currency.shownSymbol,
        decimals = currency.decimals
    )

    /** What people pay with in a country, given as its two-letter code, or null when that is not known. */
    fun codeForCountry(country: String?): String? {
        val code = country?.takeIf { it.length == 2 }?.uppercase(Locale.ROOT) ?: return null
        val changed = CHANGED[code]?.takeIf(::isKnown)
        return changed
            ?: runCatching { Currency.getInstance(Locale.Builder().setRegion(code).build()) }.getOrNull()?.currencyCode?.takeIf { it != NO_CURRENCY }
    }

    /**
     * Java's own list also holds currencies that are gone, precious metals and test codes. And a
     * currency can be missing from the list by country, when the neighbour's is used there as well.
     */
    private val codesInUse: Set<String> by lazy {
        val byCountry = Locale.getISOCountries().mapNotNull { codeForCountry(it) }
        (byCountry + CurrencySymbols.codes.filter(::isKnown)).toSortedSet()
    }

    /** An older Android does not know a currency that was introduced after it. */
    private fun isKnown(code: String): Boolean = runCatching { Currency.getInstance(code) }.getOrNull() != null

    private fun describe(code: String, locale: Locale, local: String?): CatalogCurrency = CatalogCurrency(
        code = code,
        // Some languages write names of currencies in small letters, which looks odd in a list
        name = Currency.getInstance(code).getDisplayName(locale).replaceFirstChar { it.titlecase(locale) },
        symbol = CurrencySymbols.of(code, locale, local),
        decimals = CurrencyDecimals.of(code)
    )

    /** Countries that older versions of Android, or Java, give a currency that is no longer used there. */
    private val CHANGED = mapOf(
        "BG" to "EUR", "BY" to "BYN", "CW" to "XCG", "HR" to "EUR", "LS" to "LSL", "MR" to "MRU",
        "SL" to "SLE", "ST" to "STN", "SV" to "USD", "SX" to "XCG", "VE" to "VES", "ZW" to "ZWG"
    )

    /** What some versions of Android say about Antarctica. */
    private const val NO_CURRENCY = "XXX"
}
