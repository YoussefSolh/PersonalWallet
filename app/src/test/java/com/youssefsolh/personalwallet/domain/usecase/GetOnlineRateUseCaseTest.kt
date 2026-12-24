package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.repository.ExchangeRateSource
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal

class GetOnlineRateUseCaseTest {

    private val store = InMemoryWalletStore()
    private var answer = Result.success(
        mapOf("USD" to BigDecimal("1"), "EGP" to BigDecimal("50.25"), "KWD" to BigDecimal("0.3071"))
    )
    private val getRate = GetOnlineRateUseCase(
        object : ExchangeRateSource {
            override suspend fun latestRates() = answer
        },
        store.currencyRepository
    )

    private suspend fun errorOf(code: String) = (getRate(code).exceptionOrNull() as? DomainException)?.error

    @Test
    fun `the rate is counted from the default currency, whatever the service counts from`() = runTest {
        store.addCurrency("EGP", "1", isDefault = true)
        // One pound is 0.3071 / 50.25 dinars
        assertThat(getRate("KWD").getOrThrow()).isEqualTo(BigDecimal("0.006111442786"))
        assertThat(store.currencies.keys).containsExactly("EGP")
    }

    @Test
    fun `it says which of the two currencies the service does not know`() = runTest {
        store.addCurrency("EGP", "1", isDefault = true)
        assertThat(errorOf("PTS")).isEqualTo(DomainError.CURRENCY_HAS_NO_ONLINE_RATE)

        store.currencies.clear()
        store.addCurrency("PTS", "1", isDefault = true)
        assertThat(errorOf("EGP")).isEqualTo(DomainError.DEFAULT_CURRENCY_HAS_NO_ONLINE_RATE)
    }

    @Test
    fun `without a connection it fails with what went wrong`() = runTest {
        store.addCurrency("EGP", "1", isDefault = true)
        answer = Result.failure(IOException("offline"))
        assertThat(getRate("KWD").exceptionOrNull()).isInstanceOf(IOException::class.java)
    }
}
