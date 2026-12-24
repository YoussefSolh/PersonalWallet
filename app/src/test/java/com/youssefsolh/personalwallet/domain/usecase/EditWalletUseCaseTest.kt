package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class EditWalletUseCaseTest {

    private lateinit var store: InMemoryWalletStore
    private lateinit var add: AddTransactionUseCase
    private lateinit var edit: EditWalletUseCase

    @Before
    fun setup() {
        store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.92")
        store.addWallet("w", "100.00", "USD")
        val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
        add = AddTransactionUseCase(store.transactionRepository, updater, store.runner)
        edit = EditWalletUseCase(store.walletRepository, store.transactionRepository, add, store.runner)
    }

    @Test
    fun `renaming keeps createdAt and balance`() = runTest {
        val createdAt = store.wallets.getValue("w").createdAt

        edit("w", "Renamed", BigDecimal("100.00"), "USD").getOrThrow()

        val wallet = store.wallets.getValue("w")
        assertEquals("Renamed", wallet.name)
        assertEquals(createdAt, wallet.createdAt)
        assertEquals(0, BigDecimal("100").compareTo(wallet.balance))
        assertTrue(store.transactions.isEmpty())
    }

    @Test
    fun `raising the balance records an income adjustment`() = runTest {
        edit("w", "w", BigDecimal("150.00"), "USD").getOrThrow()

        assertEquals(0, BigDecimal("150").compareTo(store.balanceOf("w")))
        val adjustment = store.transactions.values.single()
        assertEquals(TransactionType.INCOME, adjustment.type)
        assertEquals(SystemCategories.ADJUSTMENT_INCOME, adjustment.categoryId)
        assertEquals(0, BigDecimal("50").compareTo(adjustment.amount))
    }

    @Test
    fun `lowering the balance records an expense adjustment`() = runTest {
        edit("w", "w", BigDecimal("-20.00"), "USD").getOrThrow()

        assertEquals(0, BigDecimal("-20").compareTo(store.balanceOf("w")))
        val adjustment = store.transactions.values.single()
        assertEquals(TransactionType.EXPENSE, adjustment.type)
        assertEquals(0, BigDecimal("120").compareTo(adjustment.amount))
    }

    @Test
    fun `currency can change while the wallet has no transactions`() = runTest {
        edit("w", "w", BigDecimal("100.00"), "EUR").getOrThrow()
        assertEquals("EUR", store.wallets.getValue("w").currency)
    }

    @Test
    fun `currency is locked once the wallet has transactions`() = runTest {
        add(
            Transaction(id = "t", amount = BigDecimal("1"), type = TransactionType.EXPENSE, description = "x",
                categoryId = "c", fromWalletId = "w", toWalletId = null)
        ).getOrThrow()

        val result = edit("w", "w", BigDecimal("99.00"), "EUR")

        assertTrue(result.isFailure)
        assertEquals("USD", store.wallets.getValue("w").currency)
        assertEquals(0, BigDecimal("99").compareTo(store.balanceOf("w")))
    }

    @Test
    fun `whether the wallet counts in the total changes only when it is said`() = runTest {
        edit("w", "w", null, "USD", isInTotal = false).getOrThrow()
        assertFalse(store.wallets.getValue("w").isInTotal)

        edit("w", "Renamed", null, "USD").getOrThrow()
        assertFalse(store.wallets.getValue("w").isInTotal)
        assertTrue(store.transactions.isEmpty())
    }

    @Test
    fun `missing wallet fails`() = runTest {
        assertTrue(edit("nope", "x", BigDecimal.ONE, "USD").isFailure)
    }
}
