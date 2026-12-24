package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class SetDefaultCurrencyUseCaseTest {

    @Test
    fun `re-bases every rate on the new default`() = runTest {
        val store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.8")
        store.addCurrency("LBP", "89500")
        val eurPerLbpBefore = BigDecimal("0.8").divide(BigDecimal("89500"), 10, java.math.RoundingMode.HALF_UP)

        SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)("EUR").getOrThrow()

        val eur = store.currencies.getValue("EUR")
        val usd = store.currencies.getValue("USD")
        val lbp = store.currencies.getValue("LBP")
        assertTrue(eur.isDefault)
        assertFalse(usd.isDefault)
        assertEquals(0, BigDecimal.ONE.compareTo(eur.exchangeRateToDefault))
        assertEquals(0, BigDecimal("1.25").compareTo(usd.exchangeRateToDefault))
        assertEquals(0, BigDecimal("111875").compareTo(lbp.exchangeRateToDefault))
        // Cross rates are unchanged
        val eurPerLbpAfter = BigDecimal.ONE.divide(lbp.exchangeRateToDefault, 10, java.math.RoundingMode.HALF_UP)
        assertEquals(0, eurPerLbpBefore.compareTo(eurPerLbpAfter))
    }

    @Test
    fun `switching to a currency with small units and back changes nothing`() = runTest {
        val store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("LBP", "89500")
        val setDefault = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)

        setDefault("LBP").getOrThrow()
        val hundredDollars = store.currencies.getValue("USD").toDefault(BigDecimal("100"))
        assertEquals(BigDecimal("8950000.00"), hundredDollars.setScale(2, java.math.RoundingMode.HALF_UP))

        setDefault("USD").getOrThrow()
        val rate = store.currencies.getValue("LBP").exchangeRateToDefault
        assertEquals(BigDecimal("89500.0000000000"), rate.setScale(10, java.math.RoundingMode.HALF_UP))
    }

    @Test
    fun `unknown currency fails and changes nothing`() = runTest {
        val store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)

        val result = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)("XYZ")

        assertTrue(result.isFailure)
        assertTrue(store.currencies.getValue("USD").isDefault)
    }
}
