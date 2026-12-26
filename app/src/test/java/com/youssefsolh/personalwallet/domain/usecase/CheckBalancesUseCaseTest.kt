package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class CheckBalancesUseCaseTest {

    private val store = InMemoryWalletStore()
    private val check = CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner)
    private val add = AddTransactionUseCase(
        store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner, store.debitCards
    )

    @Before
    fun setup() = runTest {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.9")
        CreateWalletUseCase(store.walletRepository)("Cash", BigDecimal("100.00"), "USD")
        CreateWalletUseCase(store.walletRepository)("Bank", BigDecimal("-20.50"), "EUR")
    }

    private val cash get() = store.wallets.values.first { it.name == "Cash" }
    private val bank get() = store.wallets.values.first { it.name == "Bank" }

    private fun transaction(id: String, type: TransactionType, amount: String, from: String?, to: String?) = Transaction(
        id = id, amount = BigDecimal(amount), type = type, description = "", categoryId = "c", fromWalletId = from, toWalletId = to
    )

    private suspend fun addSome() {
        add(transaction("1", TransactionType.INCOME, "50", null, cash.id)).getOrThrow()
        add(transaction("2", TransactionType.EXPENSE, "0.10", cash.id, null)).getOrThrow()
        add(transaction("3", TransactionType.TRANSFER, "33.33", cash.id, bank.id)).getOrThrow()
    }

    @Test
    fun `everything the app writes adds up`() = runTest {
        assertThat(check().getOrThrow()).isEmpty()
        addSome()
        assertThat(check().getOrThrow()).isEmpty()
        val delete = DeleteTransactionUseCase(
            store.transactionRepository, WalletBalanceUpdater(store.walletRepository, store.currencyRepository), store.runner
        )
        delete(store.transactions.getValue("3")).getOrThrow()
        assertThat(check().getOrThrow()).isEmpty()
        // The same number with other decimals is the same balance
        store.wallets[cash.id] = cash.copy(balance = cash.balance.setScale(6))
        assertThat(check().getOrThrow()).isEmpty()
    }

    @Test
    fun `a balance that does not follow from the history is found`() = runTest {
        addSome()
        store.wallets[cash.id] = cash.copy(balance = BigDecimal("999"))

        val found = check().getOrThrow().single()

        assertThat(found.wallet.name).isEqualTo("Cash")
        assertThat(found.calculated).isEqualTo(BigDecimal("116.57"))
    }

    @Test
    fun `the user can take the balance the history adds up to`() = runTest {
        addSome()
        store.wallets[cash.id] = cash.copy(balance = BigDecimal("999"))

        check.useHistory(cash.id).getOrThrow()

        assertThat(cash.balance).isEqualTo(BigDecimal("116.57"))
        assertThat(cash.openingBalance).isEqualTo(BigDecimal("100.00"))
        assertThat(check().getOrThrow()).isEmpty()
    }

    @Test
    fun `the user can keep the balance that is shown`() = runTest {
        addSome()
        store.wallets[cash.id] = cash.copy(balance = BigDecimal("999"))

        check.keepBalance(cash.id).getOrThrow()

        assertThat(cash.balance).isEqualTo(BigDecimal("999"))
        assertThat(cash.openingBalance).isEqualTo(BigDecimal("982.43"))
        assertThat(check().getOrThrow()).isEmpty()
    }

    @Test
    fun `a wallet that is gone can not be corrected`() = runTest {
        assertThat(check.useHistory("nobody").isFailure).isTrue()
        assertThat(check.keepBalance("nobody").isFailure).isTrue()
    }
}
