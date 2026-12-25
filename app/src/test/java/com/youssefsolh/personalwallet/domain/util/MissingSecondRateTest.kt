package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.usecase.SetDefaultCurrencyUseCase
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

class MissingSecondRateTest {

    @get:Rule
    val time = FixedTime()

    private val today = time.at("2026-03-15T09:00")

    private fun coin(code: String, first: String, second: String? = null, isUsed: Boolean = second != null, fetched: Long? = today) = Currency(
        code = code, name = code, symbol = code, exchangeRateToDefault = BigDecimal(first), isDefault = first == "1", createdAt = 1L,
        lastRateUpdate = fetched.takeIf { first != "1" }, isManualRate = fetched == null && first != "1",
        secondRate = second?.let(::BigDecimal), usesSecondRate = isUsed
    )

    private suspend fun List<Currency>.withDefault(code: String): List<Currency> {
        val store = InMemoryWalletStore()
        forEach { store.currencies[it.code] = it }
        SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)(code).getOrThrow()
        return store.currencies.values.toList()
    }

    @Test
    fun `whoever comes after the change of the default gets the rate that it would have had before`() = runTest {
        repeat(500) { seed ->
            val random = Random(seed)
            // A currency with an official rate, round or not, and another one at which it is worth less
            val official = BigDecimal(random.nextLong(2, 200_000)).movePointLeft(random.nextInt(0, 3)).stripTrailingZeros().toPlainString()
            val real = (BigDecimal(official) * BigDecimal(listOf("1.12", "1.5", "6", "10").random(random))).toPlainString()
            val before = listOf(coin("USD", "1"), coin("LBP", official, real), coin("EUR", "0.920345"))
            val pound = coin("GBP", "0.79")
            for (one in before + pound) assertWithMessage("seed $seed, ${one.code}").that(before.missingSecondRate(one)).isNull()

            val after = before.withDefault("LBP")
            for (one in after) assertWithMessage("seed $seed, ${one.code}").that(after.missingSecondRate(one)).isNull()
            val expected = (before + pound).withDefault("LBP").single { it.code == "GBP" }
            val added = expected.copy(secondRate = null, usesSecondRate = false)
            val suggestion = after.missingSecondRate(added)?.suggestion
            assertWithMessage("seed $seed: $official and $real").that(suggestion).isNotNull()
            val difference = (suggestion!! - expected.rateInUse).abs()
            assertWithMessage("seed $seed").that(difference).isAtMost(expected.rateInUse.movePointLeft(9))
        }
    }

    @Test
    fun `with another default currency, a second rate of a third one concerns nobody else`() = runTest {
        for (real in listOf("1000", "89500", "15000.5")) {
            val after = listOf(coin("USD", "1"), coin("ARS", "900", real), coin("EUR", "0.92")).withDefault("EUR")
            // Also when the old default is deleted
            for (coins in listOf(after, after.filterNot { it.code == "USD" })) {
                for (one in coins + coin("GBP", "0.86")) assertWithMessage("$real, ${one.code}").that(coins.missingSecondRate(one)).isNull()
            }
        }
    }

    @Test
    fun `a rate for the default currency that the user has typed for the others counts as well`() {
        val coins = listOf(coin("LBP", "1"), coin("USD", "0.0000667", "0.0000112"))
        assertThat(coins.missingSecondRate(coin("GBP", "0.00005"))!!.suggestion!!).isEquivalentAccordingToCompareTo(BigDecimal("0.000008395802099"))
        // Just what a bank takes for itself is no other rate
        assertThat(listOf(coin("USD", "1"), coin("EUR", "0.92", "0.90")).missingSecondRate(coin("GBP", "0.79"))).isNull()
    }

    @Test
    fun `without rates that can be compared there is only the hint`() {
        val gbp = coin("GBP", "0.00005")
        fun suggestion(vararg others: Currency) = (listOf(coin("LBP", "1")) + others).missingSecondRate(gbp).also { assertThat(it).isNotNull() }!!.suggestion
        assertThat(suggestion(coin("USD", "0.0000667", "0.0000112", fetched = null))).isNull()
        assertThat(suggestion(coin("USD", "0.0000667", "0.0000112", fetched = today - LocalDays.DAY_MILLIS))).isNull()
        // Two that say different things
        assertThat(suggestion(coin("USD", "0.0000667", "0.0000112"), coin("EUR", "0.00006", "0.00002"))).isNull()
    }

    @Test
    fun `a rate of the user, a second one in use and no rate at all are left alone`() {
        val coins = listOf(coin("LBP", "1"), coin("USD", "0.0000667", "0.0000112"))
        assertThat(coins.missingSecondRate(coin("GBP", "0.00005", fetched = null))).isNull()
        assertThat(coins.missingSecondRate(coin("GBP", "0.00005", "0.00001"))).isNull()
        assertThat(coins.missingSecondRate(coin("GBP", "0"))).isNull()
        assertThat(coins.missingSecondRate(coin("GBP", "0.00005", "0.00001", isUsed = false))).isNotNull()
    }
}
