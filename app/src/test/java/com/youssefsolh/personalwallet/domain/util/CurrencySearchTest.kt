package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.util.Locale

class CurrencySearchTest {

    private fun search(language: String): (String) -> List<String> {
        val locale = Locale.forLanguageTag(language)
        val search = CurrencySearch(CurrencyCatalog.all(locale), locale)
        return { query -> search.find(query).map { it.currency.code } }
    }

    private val english = search("en-US")
    private val arabic = search("ar-EG")

    @Test
    fun `the first find is what people mean`() {
        val cases = mapOf(
            "usd" to "USD", "Egyptian" to "EGP", "egp" to "EGP", "euro" to "EUR", "€" to "EUR", "yen" to "JPY",
            "swiss" to "CHF", "south korean" to "KRW", "kuwaiti dinar" to "KWD", "dinar kuw" to "KWD", "  british  pound " to "GBP",
            "R$" to "BRL", "sao" to "STN"
        )
        for ((query, code) in cases) assertWithMessage(query).that(english(query).first()).isEqualTo(code)
    }

    @Test
    fun `a name is found in the user's language, in English, and without accents or capitals`() {
        for (query in listOf("كويتي", "دينار كويتي", "الكويت", "kuwaiti", "KWD", "د.ك")) {
            assertWithMessage(query).that(arabic(query)).contains("KWD")
        }
        // With and without the hamza and the marks that show how a word is spoken
        assertThat(arabic("دولار امريكي")).contains("USD")
        assertThat(arabic("دُولار أمريكي")).contains("USD")

        val french = search("fr-FR")
        assertThat(french("roupie nepalaise").first()).isEqualTo("NPR")
        assertThat(search("ru-RU")("белорусскии").first()).isEqualTo("BYN")
    }

    @Test
    fun `a sign finds every currency that has it`() {
        val dollars = english("$")
        assertThat(dollars.first()).isEqualTo("USD")
        assertThat(dollars).containsAtLeast("CAD", "AUD", "MXN", "SGD", "HKD")
        assertThat(dollars).doesNotContain("EUR")
    }

    @Test
    fun `a currency is found by the countries it is used in, and says which`() {
        val search = CurrencySearch(CurrencyCatalog.all(Locale.US), Locale.US)
        assertThat(search.find("Germany")).containsExactly(CurrencySearch.Hit(CurrencyCatalog.find("EUR", Locale.US)!!, "Germany"))
        for ((country, code) in listOf("philippines" to "PHP", "turkey" to "TRY", "uk" to "GBP", "UAE" to "AED")) {
            assertWithMessage(country).that(search.find(country).map { it.currency.code }).contains(code)
        }
        // Found by its own name, it needs no explanation
        assertThat(search.find("euro").first().country).isNull()
        assertThat(arabic("ألمانيا")).containsExactly("EUR")
    }

    @Test
    fun `nothing typed finds everything, and nonsense nothing`() {
        assertThat(english(" ")).isEqualTo(CurrencyCatalog.all(Locale.US).map { it.code })
        assertThat(english("qwxz")).isEmpty()
    }

    @Test
    fun `every currency is found by its code, its name and its English name in every language of the app`() {
        for (language in listOf("en", "zh-Hans", "hi", "es", "ar", "fr", "bn", "pt", "ru", "id")) {
            val locale = Locale.forLanguageTag(language)
            val all = CurrencyCatalog.all(locale)
            val search = CurrencySearch(all, locale)
            for (currency in all) {
                val names = listOf(currency.code, currency.name, CurrencyCatalog.find(currency.code, Locale.ENGLISH)!!.name)
                for (name in names) {
                    assertWithMessage("$name in $language").that(search.find(name).map { it.currency }).contains(currency)
                }
            }
        }
    }
}
