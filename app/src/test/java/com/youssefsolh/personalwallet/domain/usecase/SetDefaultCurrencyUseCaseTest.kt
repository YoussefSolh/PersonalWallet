package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Currency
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
        val hundredDollars = store.currencies.getValue("USD").convert(BigDecimal("100"), store.currencies.getValue("LBP"))
        assertEquals(BigDecimal("8950000.00"), hundredDollars)

        setDefault("USD").getOrThrow()
        val rate = store.currencies.getValue("LBP").exchangeRateToDefault
        assertEquals(BigDecimal("89500.0000000000"), rate.setScale(10, java.math.RoundingMode.HALF_UP))
    }

    /** Dollars, euros and pounds with an official rate and the one people get. */
    private fun withTwoRates(used: Boolean) = InMemoryWalletStore().apply {
        addCurrency("USD", "1", isDefault = true)
        addCurrency("EUR", "0.8")
        addCurrency("LBP", "15000")
        currencies["LBP"] = currencies.getValue("LBP").copy(secondRate = BigDecimal("90000"), usesSecondRate = used)
    }

    private fun InMemoryWalletStore.convert(amount: String, from: String, to: String) =
        currencies.getValue(from).convert(BigDecimal(amount), currencies.getValue(to))

    @Test
    fun `with the second rate in use everything is worth what it was`() = runTest {
        val store = withTwoRates(used = true)
        val setDefault = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)

        setDefault("LBP").getOrThrow()
        assertEquals(BigDecimal("9000000.00"), store.convert("100", "USD", "LBP"))
        assertEquals(BigDecimal("80.00"), store.convert("100", "USD", "EUR"))
        assertEquals(BigDecimal("112500.00"), store.convert("1", "EUR", "LBP"))
        // The first rates go with each other, so that online rates have something to be compared with
        val eur = store.currencies.getValue("EUR")
        assertEquals(0, BigDecimal("18750").compareTo(BigDecimal.ONE.divide(eur.exchangeRateToDefault, 10, java.math.RoundingMode.HALF_UP)))
        assertEquals(null, store.currencies.getValue("LBP").secondRate)
        assertFalse(store.currencies.getValue("LBP").usesSecondRate)

        setDefault("USD").getOrThrow()
        val lbp = store.currencies.getValue("LBP")
        assertTrue(lbp.usesSecondRate)
        assertEquals(BigDecimal("15000.000000"), lbp.exchangeRateToDefault.setScale(6, java.math.RoundingMode.HALF_UP))
        assertEquals(BigDecimal("90000.000000"), lbp.secondRate!!.setScale(6, java.math.RoundingMode.HALF_UP))
        // The euro never had two of them
        assertEquals(null, store.currencies.getValue("EUR").secondRate)
        assertEquals(BigDecimal("80.00"), store.convert("100", "USD", "EUR"))
    }

    @Test
    fun `a second rate that is not in use is counted anew as well`() = runTest {
        val store = withTwoRates(used = false)
        val setDefault = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)

        setDefault("EUR").getOrThrow()
        val lbp = store.currencies.getValue("LBP")
        assertFalse(lbp.usesSecondRate)
        assertEquals(0, BigDecimal("18750").compareTo(lbp.exchangeRateToDefault))
        assertEquals(0, BigDecimal("112500").compareTo(lbp.secondRate))

        // Between the old and the new default there are both rates, seen from the other side
        setDefault("LBP").getOrThrow()
        val eur = store.currencies.getValue("EUR")
        assertFalse(eur.usesSecondRate)
        assertEquals(BigDecimal("112500.0000"), BigDecimal.ONE.divide(eur.secondRate, 4, java.math.RoundingMode.HALF_UP))
        assertEquals(BigDecimal("18750.0000"), BigDecimal.ONE.divide(eur.exchangeRateToDefault, 4, java.math.RoundingMode.HALF_UP))
        assertEquals(null, store.currencies.getValue("USD").secondRate)
        assertEquals(BigDecimal("1500000.00"), store.convert("100", "USD", "LBP"))
    }

    @Test
    fun `unknown currency fails and changes nothing`() = runTest {
        val store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)

        val result = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)("XYZ")

        assertTrue(result.isFailure)
        assertTrue(store.currencies.getValue("USD").isDefault)
    }

    @Test
    fun `where a rate is from goes with it`() = runTest {
        val store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.8")
        store.addCurrency("GBP", "0.7")
        store.addCurrency("EGP", "50")
        fun change(code: String, change: (Currency) -> Currency) {
            store.currencies[code] = change(store.currencies.getValue(code).copy(createdAt = 1L))
        }
        change("EUR") { it.copy(lastRateUpdate = 20L) }
        change("GBP") { it.copy(lastRateUpdate = 10L) }
        change("EGP") { it.copy(isManualRate = true) }
        val setDefault = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)

        // Both are from the internet, so what comes of them is too, as old as the older one
        setDefault("EUR").getOrThrow()
        assertEquals(20L, store.currencies.getValue("USD").onlineSince)
        assertEquals(10L, store.currencies.getValue("GBP").onlineSince)
        assertTrue(store.currencies.getValue("EGP").isManualRate)

        // The user has typed what a pound is worth. Seen from the other side it is still their rate
        setDefault("EGP").getOrThrow()
        val euro = store.currencies.getValue("EUR")
        assertTrue(euro.isManualRate)
        assertEquals(null, euro.onlineSince)
        // This one is worked out with it, so nobody can call it an online rate until the next update
        val gbp = store.currencies.getValue("GBP")
        assertFalse(gbp.isManualRate)
        assertEquals(null, gbp.onlineSince)
    }
}
