package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DeleteWalletUseCaseTest {

    private lateinit var store: InMemoryWalletStore
    private lateinit var add: AddTransactionUseCase
    private lateinit var delete: DeleteWalletUseCase

    @Before
    fun setup() {
        store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("a", "100.00")
        store.addWallet("b", "100.00")
        val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
        add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
        delete = DeleteWalletUseCase(store.walletRepository, store.transactionRepository, store.debitCards, store.runner, store.personDebtRepository)
    }

    private fun tx(id: String, type: TransactionType, amount: String, from: String?, to: String?) =
        Transaction(id = id, amount = BigDecimal(amount), type = type, description = id,
            categoryId = "c", fromWalletId = from, toWalletId = to)

    @Test
    fun `deletes the wallet and its own income and expenses but keeps transfers`() = runTest {
        add(tx("exp", TransactionType.EXPENSE, "10", "a", null)).getOrThrow()
        add(tx("inc", TransactionType.INCOME, "5", null, "a")).getOrThrow()
        add(tx("move", TransactionType.TRANSFER, "30", "a", "b")).getOrThrow()
        add(tx("other", TransactionType.EXPENSE, "1", "b", null)).getOrThrow()

        delete("a").getOrThrow()

        assertTrue(store.wallets.getValue("a").isDeleted)
        assertTrue(store.transactions.getValue("exp").isDeleted)
        assertTrue(store.transactions.getValue("inc").isDeleted)
        assertFalse(store.transactions.getValue("move").isDeleted)
        assertFalse(store.transactions.getValue("other").isDeleted)
        // The other wallet keeps the money it received
        assertEquals(0, BigDecimal("129").compareTo(store.balanceOf("b")))
    }

    @Test
    fun `missing wallet fails`() = runTest {
        assertTrue(delete("nope").isFailure)
    }
}
