package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale
import kotlin.random.Random

/**
 * An amount stays the same amount when it is written, read, copied, pasted and typed, in every
 * language and country the system knows, and for currencies with any number of decimals.
 */
class MoneyInEveryLanguageTest {

    private val random = Random(24)

    /** One locale for each way of writing amounts. */
    private val locales = Locale.getAvailableLocales().filter { it.language.isNotEmpty() }.distinctBy { MoneyStyle.of(it) }

    private val symbols = listOf("$", "€", "Rs.", "L.L.", "د.إ", "ل.ل", "S/", "kr.", "CHF", "¥")

    private fun anyAmount(decimals: Int): BigDecimal {
        val digits = random.nextInt(1, Limits.TYPED_DIGITS)
        val units = random.nextLong(1, BigDecimal.TEN.pow(digits).toLong() * BigDecimal.TEN.pow(minOf(decimals, 3)).toLong())
        return BigDecimal.valueOf(units, minOf(decimals, 3)).setScale(decimals)
    }

    private fun forEveryLanguage(check: (Locale, MoneyStyle, decimals: Int, BigDecimal) -> Unit) {
        for (locale in locales) {
            for (decimals in 0..4) repeat(12) { check(locale, MoneyStyle.of(locale), decimals, anyAmount(decimals)) }
        }
    }

    /** What a field holds after these keys, one after the other. */
    private fun type(keys: String, decimals: Int, style: MoneyStyle): BigDecimal? {
        val input = AmountInput(decimals, style)
        val typed = keys.fold(AmountInput.State("")) { state, key ->
            input.change(state, state.text.take(state.cursor) + key + state.text.drop(state.cursor), state.cursor + 1)
        }
        return MoneyParser.parsePlainOrNull(typed.text, decimals)
    }

    @Test
    fun `what is written can be read again`() = forEveryLanguage { locale, style, decimals, amount ->
        val shown = MoneyFormatter.format(amount, MoneyUnit("", decimals), locale)
        assertWithMessage("'$shown' in $locale").that(MoneyParser.parse(shown, decimals, style = style)).isEqualTo(MoneyParser.Result.Ok(amount))
    }

    @Test
    fun `what is copied with its symbol can be pasted into a field`() = forEveryLanguage { locale, style, decimals, amount ->
        val shown = MoneyFormatter.format(amount, MoneyUnit(symbols.random(random), decimals), locale)
        val pasted = AmountInput(decimals, style).change(AmountInput.State(""), shown, shown.length)
        assertWithMessage("'$shown' in $locale").that(MoneyParser.parsePlainOrNull(pasted.text, decimals)).isEqualTo(amount)
    }

    @Test
    fun `whoever types an amount gets that amount, with thousands separators or without`() = forEveryLanguage { locale, style, decimals, amount ->
        val plain = MoneyFormatter.plain(amount, decimals)
        for (keys in listOf(style.show(plain).text, plain.replace('.', style.decimalSeparator))) {
            assertWithMessage("'$keys' in $locale").that(type(keys, decimals, style)).isEqualTo(amount)
        }
    }
}
