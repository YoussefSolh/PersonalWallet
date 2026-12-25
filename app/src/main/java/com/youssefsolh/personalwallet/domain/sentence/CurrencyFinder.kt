package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.util.CurrencySymbols

/**
 * Finds currencies in a sentence: by the words of its language, by the code of any currency that is
 * in use somewhere, and by the signs that the user has in the app. A currency that the user has not
 * added is found as well, because its number must not pass for one in another currency.
 */
internal class CurrencyFinder(private val tokens: List<Token>, vocabulary: Vocabulary, added: List<NamedCurrency>) {

    private class Name(
        /** A code, or a name in [CurrencyFamilies]. */
        val value: String,
        /** It has to be written like this, capitals and all. Null when that makes no difference. */
        val spelling: String? = null,
        /** No space between it and the number. */
        val mustTouch: Boolean = false
    )

    private val names: Phrases<Name>

    init {
        val others = vocabulary.words.otherCodes.split(',').map { it.trim() }
        val codes = (added.map { it.code } + (CurrencySymbols.codes - others.toSet())).distinct()
            .map { code -> code to Name(code, spelling = code.takeIf { it in ALSO_WORDS }) }
        val signs = added.filter { currency -> currency.symbol.isNotBlank() && vocabulary.currencies.none { it.first.equals(currency.symbol, ignoreCase = true) } }
            .map { currency ->
                // "Lek" and "L" are letters, too. "2 l milk" is not about the currency of Honduras
                val isWord = currency.symbol.all { it.isLetter() }
                currency.symbol to Name(currency.code, spelling = currency.symbol.takeIf { isWord }, mustTouch = isWord && currency.symbol.length == 1)
            }
        names = Phrases(codes + signs + vocabulary.currencies.map { (words, name) -> words to Name(name) })
    }

    fun at(place: Int): Phrases.Found<String>? =
        names.at(tokens, place) { name, length -> isWritten(name, place, length) }?.let { Phrases.Found(it.value.value, it.length) }

    /** The longest one that ends right before [place]. */
    fun before(place: Int): Phrases.Found<String>? = (minOf(names.mostTokens, place) downTo 1).firstNotNullOfOrNull { wanted ->
        val start = place - wanted
        names.at(tokens, start) { name, length -> length == wanted && isWritten(name, start, length) }?.let { Phrases.Found(it.value.value, it.length) }
    }

    private fun isWritten(name: Name, place: Int, length: Int): Boolean {
        if (name.spelling != null && (place until place + length).joinToString("") { tokens[it].text } != name.spelling) return false
        if (!name.mustTouch) return true
        val next = tokens.getOrNull(place + length)
        return tokens[place].isGlued && tokens.getOrNull(place - 1)?.isNumber == true || next != null && next.isGlued && next.isNumber
    }

    private companion object {
        /** Codes that are words in one of the languages, or a unit. They count only in capitals. */
        val ALSO_WORDS = setOf(
            "ALL", "AMD", "ANG", "BAM", "BOB", "COP", "CUP", "DOP", "GEL", "ILS", "KES", "KGS", "LAK", "MAD", "MOP", "MUR", "NIO", "PEN", "RON", "RUB", "SAR", "SOS", "TOP", "TRY"
        )
    }
}
