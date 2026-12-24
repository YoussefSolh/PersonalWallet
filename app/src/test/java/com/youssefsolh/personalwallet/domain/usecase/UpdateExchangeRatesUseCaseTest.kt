package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.SkippedRate
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.domain.util.ExchangeRateFormat
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal

class UpdateExchangeRatesUseCaseTest {

    private val store = InMemoryWalletStore()
    private var answer: Result<Map<String, BigDecimal>> = Result.success(
        mapOf("USD" to BigDecimal("1"), "EUR" to BigDecimal("0.5"), "LBP" to BigDecimal("89500"), "GBP" to BigDecimal("0.8"))
    )
    private val source = object : ExchangeRateSource {
        override suspend fun latestRates() = answer
    }
    private val update = UpdateExchangeRatesUseCase(source, store.currencyRepository, store.runner)

    private fun rate(code: String) = store.currencies.getValue(code).exchangeRateToDefault

    @Before
    fun setup() {
        // The default is not the currency the service counts in
        store.addCurrency("EUR", "1", isDefault = true)
        store.addCurrency("USD", "1.1")
        store.addCurrency("LBP", "100000")
        store.addCurrency("GBP", "0.9")
        store.currencies["GBP"] = store.currencies.getValue("GBP").copy(isManualRate = true)
    }

    @Test
    fun `rates are counted from the user's default currency`() = runTest {
        val outcome = update(now = 9L).getOrThrow()

        assertThat(outcome).isEqualTo(UpdateExchangeRatesUseCase.Outcome(updated = 2, unknown = emptyList()))
        assertThat(rate("USD")).isEquivalentAccordingToCompareTo(BigDecimal("2"))
        assertThat(rate("LBP")).isEquivalentAccordingToCompareTo(BigDecimal("179000"))
        assertThat(store.currencies.getValue("USD").lastRateUpdate).isEqualTo(9L)
        assertThat(rate("EUR")).isEquivalentAccordingToCompareTo(BigDecimal.ONE)
    }

    @Test
    fun `a rate the user set is never changed`() = runTest {
        update(now = 9L).getOrThrow()
        assertThat(rate("GBP")).isEquivalentAccordingToCompareTo(BigDecimal("0.9"))
    }

    @Test
    fun `a currency the service does not know keeps its rate`() = runTest {
        store.addCurrency("XYZ", "7")
        assertThat(update(now = 9L).getOrThrow().unknown).containsExactly("XYZ")
        assertThat(rate("XYZ")).isEquivalentAccordingToCompareTo(BigDecimal("7"))
    }

    @Test
    fun `a rate that jumped is left alone and reported, and the others are updated`() = runTest {
        store.addCurrency("LBP", "3000")

        val outcome = update(now = 9L).getOrThrow()

        assertThat(outcome.updated).isEqualTo(1)
        assertThat(outcome.skipped.map { it.code to it.baseCode }).containsExactly("LBP" to "EUR")
        assertThat(outcome.skipped.single().rate).isEquivalentAccordingToCompareTo(BigDecimal("179000"))
        assertThat(rate("LBP")).isEquivalentAccordingToCompareTo(BigDecimal("3000"))
        assertThat(rate("USD")).isEquivalentAccordingToCompareTo(BigDecimal("2"))
    }

    @Test
    fun `three times as much, or a third, is still a change and not a jump`() {
        fun isJump(saved: String, online: String) = RateJumpRule.isJump(BigDecimal(saved), BigDecimal(online))
        assertThat(isJump("1.10", "1.12")).isFalse()
        assertThat(isJump("1", "3")).isFalse()
        assertThat(isJump("1", "3.0001")).isTrue()
        assertThat(isJump("3", "1")).isFalse()
        assertThat(isJump("3", "0.9999")).isTrue()
        // Typed the wrong way round
        assertThat(isJump("0.0000111", "89500")).isTrue()
        // There was no usable rate to compare with
        assertThat(isJump("0", "89500")).isFalse()
    }

    @Test
    fun `a currency without a rate takes the first one it gets`() = runTest {
        store.addCurrency("LBP", "0")
        assertThat(update(now = 9L).getOrThrow().skipped).isEmpty()
        assertThat(rate("LBP")).isEquivalentAccordingToCompareTo(BigDecimal("179000"))
    }

    @Test
    fun `the user can take over a rate that was skipped, and the next update goes on from there`() = runTest {
        store.addCurrency("LBP", "3000")
        val skipped = update(now = 9L).getOrThrow().skipped.single()

        update.useSkipped(skipped, now = 10L).getOrThrow()

        assertThat(rate("LBP")).isEquivalentAccordingToCompareTo(BigDecimal("179000"))
        assertThat(store.currencies.getValue("LBP").lastRateUpdate).isEqualTo(10L)
        assertThat(store.currencies.getValue("LBP").isManualRate).isFalse()
        assertThat(update(now = 11L).getOrThrow().skipped).isEmpty()
    }

    @Test
    fun `a skipped rate is of no use once its currency is gone or the default is another`() = runTest {
        val skipped = SkippedRate("LBP", "USD", BigDecimal("89500"))
        assertThat(update.useSkipped(skipped, now = 10L).isFailure).isTrue()
        assertThat(rate("LBP")).isEquivalentAccordingToCompareTo(BigDecimal("100000"))

        val gone = update.useSkipped(SkippedRate("XYZ", "EUR", BigDecimal.ONE), now = 10L).exceptionOrNull() as DomainException
        assertThat(gone.error).isEqualTo(DomainError.CURRENCY_NOT_FOUND)
    }

    @Test(timeout = 5_000)
    fun `a rate nobody can calculate with counts as none, and the rest of the answer as usual`() = runTest {
        val rates = ExchangeRateFormat.parse(
            """{"result":"success","rates":{"USD":1,"EUR":0.5,"LBP":1E+999999999,"GBP":${"7".repeat(100_000)},"JPY":1e-300}}"""
        )
        assertThat(rates.keys).containsExactly("USD", "EUR")

        answer = Result.success(rates)
        assertThat(update(now = 9L).getOrThrow().unknown).containsExactly("LBP")
        assertThat(rate("LBP")).isEquivalentAccordingToCompareTo(BigDecimal("100000"))
    }

    @Test
    fun `a rate that would be out of range against the default is not saved`() = runTest {
        // Each of the two can be stored, but not what comes out between them
        answer = Result.success(mapOf("EUR" to BigDecimal("1E-15"), "USD" to BigDecimal("1E+15")))
        store.currencies["USD"] = store.currencies.getValue("USD").copy(exchangeRateToDefault = BigDecimal.ZERO)
        assertThat(update(now = 9L).getOrThrow().unknown).containsExactly("USD", "LBP")
        assertThat(rate("USD")).isEqualTo(BigDecimal.ZERO)
    }

    @Test
    fun `nothing changes when the default is unknown or the download fails`() = runTest {
        answer = Result.success(mapOf("USD" to BigDecimal.ONE))
        val error = update(now = 9L).exceptionOrNull() as DomainException
        assertThat(error.error).isEqualTo(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE)

        answer = Result.failure(IOException("offline"))
        assertThat(update(now = 9L).isFailure).isTrue()
        assertThat(rate("USD")).isEquivalentAccordingToCompareTo(BigDecimal("1.1"))
    }

    @Test
    fun `the service's answer is read exactly, without what makes no sense`() {
        val rates = ExchangeRateFormat.parse(
            """{"result":"success","base_code":"USD","rates":{"USD":1,"EUR":0.920113,"ZWL":0,"bad":5,"JPY":-3,"LBP":89500}}"""
        )
        assertThat(rates).containsExactly(
            "USD", BigDecimal("1"), "EUR", BigDecimal("0.920113"), "LBP", BigDecimal("89500")
        )
    }

    @Test
    fun `an error or another page is not taken for rates`() {
        val nested = """{"result":"success","rates":""" + "[".repeat(100_000)
        for (text in listOf("""{"result":"error","error-type":"x"}""", "<html>", "[]", """{"result":"success","rates":{}}""", "", nested)) {
            assertThrows(IllegalArgumentException::class.java) { ExchangeRateFormat.parse(text) }
        }
    }

    @Test
    fun `the daily update waits a day, and only runs when it is on`() {
        val day = 24L * 60 * 60 * 1000
        assertThat(RateUpdateRule.isDue(enabled = false, lastUpdate = null, now = day)).isFalse()
        assertThat(RateUpdateRule.isDue(enabled = true, lastUpdate = null, now = day)).isTrue()
        assertThat(RateUpdateRule.isDue(enabled = true, lastUpdate = 1, now = day)).isFalse()
        assertThat(RateUpdateRule.isDue(enabled = true, lastUpdate = 0, now = day)).isTrue()
        assertThat(RateUpdateRule.isDue(enabled = true, lastUpdate = day * 9, now = day)).isTrue()
    }
}
