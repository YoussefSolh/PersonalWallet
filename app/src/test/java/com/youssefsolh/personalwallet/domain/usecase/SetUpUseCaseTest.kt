package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.repository.TransactionRunner
import com.youssefsolh.personalwallet.domain.repository.WalletRepository
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class SetUpUseCaseTest {

    private val currencies = mutableListOf<Currency>()
    private val wallets = mutableListOf<Wallet>()
    private var transactions = 0
    private var isInTransaction = false

    private val currencyRepository: CurrencyRepository = mockk()
    private val walletRepository: WalletRepository = mockk()
    private val runner = object : TransactionRunner {
        override suspend fun <R> runInTransaction(block: suspend () -> R): R {
            // As with Room, one inside another belongs to it
            if (isInTransaction) return block()
            transactions++
            isInTransaction = true
            return try { block() } finally { isInTransaction = false }
        }
    }
    private val setUp = SetUpUseCase(
        currencyRepository, AddCurrencyUseCase(currencyRepository, runner), CreateWalletUseCase(walletRepository), runner
    )

    private val dinar = CatalogCurrency(code = "KWD", name = "Kuwaiti Dinar", symbol = "KD", decimals = 3)

    @Before
    fun setup() {
        coEvery { currencyRepository.getDefaultCurrencySync() } answers { currencies.firstOrNull { it.isDefault } }
        coEvery { currencyRepository.getCurrencyByCode(any()) } answers { currencies.firstOrNull { it.code == firstArg() } }
        coEvery { currencyRepository.insertCurrency(any()) } answers {
            check(isInTransaction)
            currencies += firstArg<Currency>()
        }
        coEvery { walletRepository.insertWallet(any()) } answers {
            check(isInTransaction)
            wallets += firstArg<Wallet>()
        }
    }

    @Test
    fun `an app without a default currency has to be set up`() = runTest {
        assertThat(setUp.isNeeded()).isTrue()
        currencies += Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true)
        assertThat(setUp.isNeeded()).isFalse()
    }

    @Test
    fun `the chosen currency becomes the default, and there is an empty wallet in it`() = runTest {
        setUp(dinar, "نقد").getOrThrow()

        val currency = currencies.single()
        assertThat(currency.code).isEqualTo("KWD")
        assertThat(currency.isDefault).isTrue()
        assertThat(currency.decimals).isEqualTo(3)
        assertThat(currency.exchangeRateToDefault).isEquivalentAccordingToCompareTo(BigDecimal.ONE)
        val wallet = wallets.single()
        assertThat(wallet.name).isEqualTo("نقد")
        assertThat(wallet.currency).isEqualTo("KWD")
        assertThat(wallet.balance.signum()).isEqualTo(0)
        assertThat(transactions).isEqualTo(1)
        assertThat(setUp.isNeeded()).isFalse()
    }

    @Test
    fun `a second time nothing is added`() = runTest {
        setUp(dinar, "Cash").getOrThrow()
        setUp(dinar, "Cash").getOrThrow()

        assertThat(currencies).hasSize(1)
        assertThat(wallets).hasSize(1)
    }

    @Test
    fun `a failure is told, and the app still has to be set up`() = runTest {
        coEvery { walletRepository.insertWallet(any()) } throws IllegalStateException("disk full")
        assertThat(setUp(dinar, "Cash").isFailure).isTrue()
    }
}
