package com.youssefsolh.personalwallet.widget

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import dagger.Lazy
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class BalanceWidgetLoaderTest {

    private val userPreferences: UserPreferences = mockk()
    private val hiddenAmounts: HiddenAmountsStore = mockk { every { areHidden } returns flowOf(false) }
    private val getAllWallets: GetAllWalletsUseCase = mockk()
    private val currencyRepository: CurrencyRepository = mockk()
    private var databaseOpened = false

    private val loader = BalanceWidgetLoader(
        userPreferences,
        hiddenAmounts,
        Lazy { getAllWallets.also { databaseOpened = true } },
        Lazy { currencyRepository.also { databaseOpened = true } }
    )

    @Before
    fun setup() {
        every { userPreferences.appLockEnabled } returns flowOf(false)
        every { currencyRepository.getAllCurrencies() } returns flowOf(
            listOf(
                Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
                Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.5"))
            )
        )
        coEvery { getAllWallets() } returns flowOf(
            listOf(
                Wallet(id = "a", name = "Cash", balance = BigDecimal("10.00")),
                Wallet(id = "b", name = "Trip", balance = BigDecimal("20.00"), currency = "EUR")
            )
        )
    }

    @Test
    fun `it shows all wallets together in the default currency`() = runTest {
        val state = loader.load() as BalanceWidgetState.Balance
        assertThat(state.total).isEquivalentAccordingToCompareTo(BigDecimal("50"))
        assertThat(state.unit).isEqualTo(MoneyUnit("$", decimals = 2))
        assertThat(state.withoutRate).isEmpty()
    }

    @Test
    fun `with app lock on the amount is not even read`() = runTest {
        every { userPreferences.appLockEnabled } returns flowOf(true)
        assertThat(loader.load()).isEqualTo(BalanceWidgetState.Locked)
        assertThat(databaseOpened).isFalse()
    }

    @Test
    fun `an amount that the user has hidden is not read either`() = runTest {
        every { hiddenAmounts.areHidden } returns flowOf(true)
        assertThat(loader.load()).isEqualTo(BalanceWidgetState.Hidden)
        assertThat(databaseOpened).isFalse()

        // Then the app lock is the reason to name
        every { userPreferences.appLockEnabled } returns flowOf(true)
        assertThat(loader.load()).isEqualTo(BalanceWidgetState.Locked)
    }

    @Test
    fun `before the app is set up there is no amount, not even a zero`() = runTest {
        every { currencyRepository.getAllCurrencies() } returns flowOf(emptyList())
        coEvery { getAllWallets() } returns flowOf(emptyList())
        assertThat(loader.load()).isEqualTo(BalanceWidgetState.OpenApp)
    }

    @Test
    fun `when reading fails no amount is shown`() = runTest {
        coEvery { getAllWallets() } throws IllegalStateException("database is locked")
        assertThat(loader.load()).isEqualTo(BalanceWidgetState.OpenApp)

        every { userPreferences.appLockEnabled } throws IllegalStateException("unreadable")
        assertThat(loader.load()).isEqualTo(BalanceWidgetState.OpenApp)
    }
}
