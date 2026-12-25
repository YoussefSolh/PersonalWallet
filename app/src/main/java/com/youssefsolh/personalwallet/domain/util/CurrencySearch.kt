package com.youssefsolh.personalwallet.domain.util

import java.text.Normalizer
import java.util.Locale

/**
 * Finds currencies by whatever people know of them: the name in their language or in English,
 * the code, the symbol, or a country where one pays with it.
 */
class CurrencySearch(private val currencies: List<CatalogCurrency>, private val locale: Locale = Locale.getDefault()) {

    data class Hit(
        val currency: CatalogCurrency,
        /** The country it was found by, to show what "Turkey" has to do with the lira. */
        val country: String? = null
    )

    private class Entry(val currency: CatalogCurrency, val code: String, val symbol: String, val names: List<String>)

    private val entries by lazy {
        currencies.map { currency ->
            Entry(
                currency = currency,
                code = currency.code.simplified(),
                symbol = currency.symbol.simplified(),
                names = listOfNotNull(currency.name, CurrencyCatalog.find(currency.code, Locale.ENGLISH)?.name)
                    .map { it.simplified() }.distinct()
            )
        }
    }

    /** By code, each country with its name in the user's language, and the names to look in. */
    private val countries: Map<String, List<Pair<String, List<String>>>> by lazy {
        Locale.getISOCountries().mapNotNull { country ->
            CurrencyCatalog.codeForCountry(country)?.let { code ->
                val place = Locale.Builder().setRegion(country).build()
                val name = place.getDisplayCountry(locale)
                val names = listOfNotNull(name, place.getDisplayCountry(Locale.ENGLISH), OTHER_NAMES[country])
                code to (name to names.map { it.simplified() }.distinct())
            }
        }.groupBy({ it.first }, { it.second })
    }

    /** Reads the names of all countries, which takes a moment. Otherwise the first search does it. */
    fun prepare() {
        val _ = countries
    }

    /** What fits best comes first. An empty [query] finds everything, in the order it was given. */
    fun find(query: String): List<Hit> {
        val wanted = query.simplified()
        if (wanted.isEmpty()) return currencies.map { Hit(it) }
        val words = wanted.split(' ')
        val found = entries.mapNotNull { entry ->
            val rank = when {
                entry.code == wanted -> 0
                entry.symbol == wanted -> 1
                entry.names.any { it.startsWith(wanted) } -> 2
                entry.names.any { it.hasAll(words) } -> 3
                entry.code.startsWith(wanted) || wanted in entry.symbol -> 4
                entry.names.any { wanted in it } -> 5
                else -> null
            }
            rank?.let { it to Hit(entry.currency) }
        }
        val codes = found.mapTo(mutableSetOf()) { (_, hit) -> hit.currency.code }
        val byCountry = currencies.filterNot { it.code in codes }.mapNotNull { currency ->
            countries[currency.code]?.firstOrNull { (_, names) -> names.any { it.hasAll(words) } }
                ?.let { (country, _) -> Hit(currency, country) }
        }
        return found.sortedBy { (rank, _) -> rank }.map { (_, hit) -> hit } + byCountry
    }

    /** Whether each of the [words] is the beginning of a word in the text: "dol us" finds "US Dollar". */
    private fun String.hasAll(words: List<String>): Boolean {
        val own = split(' ', '-')
        return words.all { word -> own.any { it.startsWith(word) } }
    }

    private companion object {
        /** Accents, and the vowel signs that Arabic is usually written without. */
        val MARKS = Regex("[\u0300-\u036F\u0640\u064B-\u065F\u0670]")
        val SPACES = Regex("\\s+")

        /** What people call a country, besides its official name. */
        val OTHER_NAMES = mapOf(
            "AE" to "UAE Dubai", "CZ" to "Czech Republic", "GB" to "UK England Britain", "NL" to "Holland",
            "SA" to "KSA", "TR" to "Turkey", "US" to "USA America"
        )

        /** Letters that people type for one another in Arabic and Persian. */
        val ARABIC_LETTERS = mapOf(
            '\u0649' to '\u064A', '\u06CC' to '\u064A', '\u0629' to '\u0647', '\u06A9' to '\u0643', '\u0671' to '\u0627'
        )

        /** Without the differences that nobody should have to type: capitals, accents, and signs that cannot be seen. */
        fun String.simplified(): String =
            Normalizer.normalize(this, Normalizer.Form.NFD).replace(MARKS, "")
                .filterNot(MoneyStyle::isInvisible)
                .map { ARABIC_LETTERS[it] ?: it }.joinToString("")
                .lowercase(Locale.ROOT).replace(SPACES, " ").trim()
    }
}
