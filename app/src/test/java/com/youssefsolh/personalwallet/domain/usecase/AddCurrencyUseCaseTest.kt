package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal

class AddCurrencyUseCaseTest {

    private val store = InMemoryWalletStore()
    private val add = AddCurrencyUseCase(store.currencyRepository, store.runner)

    private fun currency(code: String, rate: String = "0") =
        Currency(code = code, name = code, symbol = code, exchangeRateToDefault = BigDecimal(rate))

    @Test
    fun `the first currency is the default and needs no rate`() = runTest {
        add(currency("EGP")).getOrThrow()

        val egp = store.currencies.getValue("EGP")
        assertThat(egp.isDefault).isTrue()
        assertThat(egp.exchangeRateToDefault).isEqualTo(BigDecimal.ONE)
        assertThat(egp.hasRate).isTrue()
    }

    @Test
    fun `another one is counted from it, with or without a rate`() = runTest {
        store.addCurrency("EGP", "1", isDefault = true)
        add(currency("USD", rate = "0.02").copy(isDefault = true)).getOrThrow()
        add(currency("KWD")).getOrThrow()

        assertThat(store.currencies.values.filter { it.isDefault }.map { it.code }).containsExactly("EGP")
        assertThat(store.currencies.getValue("USD").exchangeRateToDefault).isEqualTo(BigDecimal("0.02"))
        assertThat(store.currencies.getValue("KWD").hasRate).isFalse()
    }

    @Test
    fun `one that is there already is not replaced`() = runTest {
        store.addCurrency("EGP", "1", isDefault = true)
        store.addCurrency("USD", "0.02")

        val error = add(currency("USD", rate = "5")).exceptionOrNull() as DomainException

        assertThat(error.error).isEqualTo(DomainError.CURRENCY_ALREADY_EXISTS)
        assertThat(store.currencies.getValue("USD").exchangeRateToDefault).isEqualTo(BigDecimal("0.02"))
    }
}
