package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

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
        add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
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

    /** The app sets up the first wallet with nothing in it. What the user has is entered afterwards. */
    @Test
    fun `the balance entered for a wallet without transactions is what it starts with`() = runTest {
        edit("w", "w", BigDecimal("250.00"), "USD").getOrThrow()

        val wallet = store.wallets.getValue("w")
        assertEquals(0, BigDecimal("250").compareTo(wallet.balance))
        assertEquals(0, BigDecimal("250").compareTo(wallet.openingBalance))
        assertTrue(store.transactions.isEmpty())
    }

    @Test
    fun `a wallet becomes a credit card and a wallet again, and nothing is lost`() = runTest {
        spendOne()
        val before = store.wallets.getValue("w")
        val history = store.transactions.toMap()
        val terms = CardTerms(BigDecimal("500"), statementDay = 5, dueDay = 20)

        edit("w", "w", null, "USD", use = WalletUse.Card(terms)).getOrThrow()
        val card = store.wallets.getValue("w")
        assertEquals(WalletKind.CARD, card.kind)
        assertEquals(before.balance, card.balance)
        assertEquals(before.openingBalance, card.openingBalance)

        // Whoever only corrects the name says nothing about it
        edit("w", "Visa", null, "USD").getOrThrow()
        assertEquals(WalletKind.CARD, store.wallets.getValue("w").kind)

        edit("w", "w", null, "USD", use = WalletUse.Everyday).getOrThrow()
        val wallet = store.wallets.getValue("w")
        assertEquals(before.copy(updatedAt = 0), wallet.copy(updatedAt = 0, creditLimit = null, statementDay = null, dueDay = null))
        // It is remembered, should it become a card again
        assertEquals(listOf(BigDecimal("500"), 5, 20), listOf(wallet.creditLimit, wallet.statementDay, wallet.dueDay))
        assertEquals(history, store.transactions.toMap())
    }

    @Test
    fun `a savings goal does not become a card`() = runTest {
        store.wallets["w"] = store.wallets.getValue("w").copy(kind = WalletKind.SAVINGS)
        edit("w", "w", null, "USD", use = WalletUse.Card(CardTerms())).getOrThrow()
        assertEquals(WalletKind.SAVINGS, store.wallets.getValue("w").kind)
    }

    @Test
    fun `raising the balance records an income adjustment`() = runTest {
        spendOne()
        val start = store.wallets.getValue("w").openingBalance

        edit("w", "w", BigDecimal("150.00"), "USD").getOrThrow()

        assertEquals(0, BigDecimal("150").compareTo(store.balanceOf("w")))
        val adjustment = store.transactions.values.single { it.id != "t" }
        assertEquals(TransactionType.INCOME, adjustment.type)
        assertEquals(SystemCategories.ADJUSTMENT_INCOME, adjustment.categoryId)
        assertEquals(0, BigDecimal("51").compareTo(adjustment.amount))
        assertEquals(start, store.wallets.getValue("w").openingBalance)
    }

    @Test
    fun `lowering the balance records an expense adjustment`() = runTest {
        spendOne()

        edit("w", "w", BigDecimal("-20.00"), "USD").getOrThrow()

        assertEquals(0, BigDecimal("-20").compareTo(store.balanceOf("w")))
        val adjustment = store.transactions.values.single { it.id != "t" }
        assertEquals(TransactionType.EXPENSE, adjustment.type)
        assertEquals(0, BigDecimal("119").compareTo(adjustment.amount))
    }

    @Test
    fun `currency can change while the wallet has no transactions`() = runTest {
        edit("w", "w", BigDecimal("100.00"), "EUR").getOrThrow()
        assertEquals("EUR", store.wallets.getValue("w").currency)
    }

    @Test
    fun `currency is locked once the wallet has transactions`() = runTest {
        spendOne()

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

    /** The wallet had 100, and from now on it has a history. */
    private suspend fun spendOne() = add(
        Transaction(id = "t", amount = BigDecimal("1"), type = TransactionType.EXPENSE, description = "x",
            categoryId = "c", fromWalletId = "w", toWalletId = null)
    ).getOrThrow()
}
