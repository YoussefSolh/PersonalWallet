package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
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
        for (text in listOf("""{"result":"error","error-type":"x"}""", "<html>", "[]", """{"result":"success","rates":{}}""", "")) {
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
