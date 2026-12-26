package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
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

/**
 * Covers AddTransactionUseCase, UpdateTransactionUseCase, DeleteTransactionUseCase and
 * SettleDebtUseCase against an in-memory store, asserting on resulting balances.
 */
class TransactionBalanceUseCasesTest {

    private lateinit var store: InMemoryWalletStore
    private lateinit var add: AddTransactionUseCase
    private lateinit var update: UpdateTransactionUseCase
    private lateinit var delete: DeleteTransactionUseCase
    private lateinit var settle: SettleDebtUseCase
    private lateinit var undoDelete: UndoDeleteTransactionUseCase

    @Before
    fun setup() {
        store = InMemoryWalletStore()
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.92")
        store.addWallet("usd", "100.00", "USD")
        store.addWallet("usd2", "0.00", "USD")
        store.addWallet("eur", "0.00", "EUR")

        val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
        add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
        update = UpdateTransactionUseCase(store.transactionRepository, updater, store.runner)
        delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
        undoDelete = UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
        settle = SettleDebtUseCase(store.transactionRepository, store.walletRepository, add, store.runner)
    }

    private fun tx(
        id: String,
        type: TransactionType,
        amount: String,
        from: String? = null,
        to: String? = null,
        isDebt: Boolean = false
    ) = Transaction(
        id = id,
        amount = BigDecimal(amount),
        type = type,
        description = id,
        categoryId = "cat",
        fromWalletId = from,
        toWalletId = to,
        isDebt = isDebt
    )

    private fun assertBalance(expected: String, walletId: String) {
        assertEquals(0, BigDecimal(expected).compareTo(store.balanceOf(walletId)))
    }

    @Test
    fun `income increases and expense decreases balance`() = runTest {
        assertTrue(add(tx("i", TransactionType.INCOME, "50", to = "usd")).isSuccess)
        assertTrue(add(tx("e", TransactionType.EXPENSE, "30", from = "usd")).isSuccess)
        assertBalance("120", "usd")
    }

    @Test
    fun `same-currency transfer moves the amount`() = runTest {
        add(tx("t", TransactionType.TRANSFER, "40", from = "usd", to = "usd2")).getOrThrow()
        assertBalance("60", "usd")
        assertBalance("40", "usd2")
        assertEquals(0, BigDecimal("40").compareTo(store.transactions.getValue("t").destinationAmount))
    }

    @Test
    fun `cross-currency transfer converts and records credited amount`() = runTest {
        add(tx("t", TransactionType.TRANSFER, "100", from = "usd", to = "eur")).getOrThrow()
        assertBalance("0", "usd")
        assertBalance("92.00", "eur")
        assertEquals(0, BigDecimal("92.00").compareTo(store.transactions.getValue("t").destinationAmount))
    }

    @Test
    fun `deleting a cross-currency transfer restores both balances exactly`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "100", from = "usd", to = "eur")
        add(transfer).getOrThrow()

        delete(transfer).getOrThrow()

        assertBalance("100", "usd")
        assertBalance("0", "eur")
        assertTrue(store.transactions.getValue("t").isDeleted)
    }

    @Test
    fun `deleting twice does not reverse twice`() = runTest {
        val expense = tx("e", TransactionType.EXPENSE, "30", from = "usd")
        add(expense).getOrThrow()
        delete(expense).getOrThrow()
        delete(expense).getOrThrow()
        assertBalance("100", "usd")
    }

    @Test
    fun `editing only the description of a cross-currency transfer keeps balances unchanged`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "100", from = "usd", to = "eur")
        add(transfer).getOrThrow()
        // Rates move after the transfer was made
        store.addCurrency("EUR", "0.50")

        update(transfer, transfer.copy(description = "renamed")).getOrThrow()

        assertBalance("0", "usd")
        assertBalance("92.00", "eur")
    }

    @Test
    fun `changing a cross-currency transfer amount keeps the rate it was made at`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "100", from = "usd", to = "eur")
        add(transfer).getOrThrow()
        store.addCurrency("EUR", "0.50")

        update(transfer, transfer.copy(amount = BigDecimal("50"))).getOrThrow()

        assertBalance("50", "usd")
        assertBalance("46.00", "eur")
    }

    @Test
    fun `changing the amount keeps the rate the user entered`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "100", from = "usd", to = "eur")
            .copy(destinationAmount = BigDecimal("90.00"))
        add(transfer).getOrThrow()

        update(transfer, transfer.copy(amount = BigDecimal("50"))).getOrThrow()

        assertBalance("45.00", "eur")
    }

    @Test
    fun `what arrived can be corrected, alone or together with the amount`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "50", from = "usd", to = "eur")
        add(transfer).getOrThrow()
        assertBalance("46.00", "eur")

        update(transfer, transfer, received = BigDecimal("44.10")).getOrThrow()
        assertBalance("50", "usd")
        assertBalance("44.10", "eur")

        update(transfer, transfer.copy(amount = BigDecimal("60")), received = BigDecimal("53")).getOrThrow()
        assertBalance("40", "usd")
        assertBalance("53", "eur")

        // From now on this is the rate it was made at
        update(transfer, transfer.copy(amount = BigDecimal("30"))).getOrThrow()
        assertBalance("70", "usd")
        assertBalance("26.50", "eur")
    }

    @Test
    fun `within one currency nothing else arrives than what has left`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "50", from = "usd", to = "usd2")
        add(transfer).getOrThrow()

        update(transfer, transfer, received = BigDecimal("44.10")).getOrThrow()
        assertBalance("50", "usd2")

        update(transfer, transfer.copy(toWalletId = "eur"), received = BigDecimal("44.10")).getOrThrow()
        assertBalance("0", "usd2")
        assertBalance("44.10", "eur")
    }

    @Test
    fun `an edited transfer needs no rate when the user says what arrived`() = runTest {
        store.addCurrency("XYZ", "0")
        store.addWallet("xyz", "0.00", "XYZ")
        val transfer = tx("t", TransactionType.TRANSFER, "10", from = "usd", to = "usd2")
        add(transfer).getOrThrow()

        val elsewhere = transfer.copy(toWalletId = "xyz")
        val error = update(transfer, elsewhere).exceptionOrNull() as DomainException
        assertEquals(DomainError.NO_RATE_FOR_TRANSFER, error.error)
        assertBalance("10", "usd2")

        update(transfer, elsewhere, received = BigDecimal("77")).getOrThrow()
        assertBalance("0", "usd2")
        assertBalance("77", "xyz")
        assertBalance("90", "usd")
    }

    @Test
    fun `what arrived of a settled debt and of its settlement stays as it is`() = runTest {
        add(tx("debt", TransactionType.TRANSFER, "50", from = "usd", to = "eur", isDebt = true)).getOrThrow()
        settle(store.transactions.getValue("debt")).getOrThrow()
        val debt = store.transactions.getValue("debt")
        val settlement = store.transactions.values.single { it.relatedTransactionId == "debt" }

        assertTrue(update(debt, debt, received = BigDecimal("40")).isFailure)
        assertTrue(update(settlement, settlement, received = BigDecimal("40")).isFailure)
        // Nor can it stop being a debt, or its settlement would settle nothing
        assertTrue(update(debt, debt.copy(isDebt = false)).isFailure)
        assertBalance("100", "usd")
        assertBalance("0", "eur")

        update(debt, debt.copy(description = "lunch"), received = BigDecimal("46.00")).getOrThrow()
        assertEquals("lunch", store.transactions.getValue("debt").description)
        assertTrue(store.transactions.getValue("debt").debtSettled)
    }

    @Test
    fun `an amount that was typed too small arrives in full once it is corrected`() = runTest {
        store.addCurrency("LBP", "89500", decimals = 0)
        store.addWallet("lbp", "5000000", "LBP")
        // 0.01 dollars say little about the rate, and 0.00 say nothing
        for (slip in listOf("1000", "1")) {
            add(tx("t$slip", TransactionType.TRANSFER, slip, from = "lbp", to = "usd")).getOrThrow()
            val stored = store.transactions.getValue("t$slip")
            update(stored, stored.copy(amount = BigDecimal("1000000"))).getOrThrow()
            val corrected = store.transactions.getValue("t$slip")
            assertEquals(BigDecimal("11.17"), corrected.destinationAmount)
            assertEquals(BigDecimal("11.17"), corrected.amountInDefaultCurrency)
        }
        assertBalance("122.34", "usd")
    }

    @Test
    fun `it arrives in full also when it is corrected after the rates have changed`() = runTest {
        store.addCurrency("LBP", "89500", decimals = 0)
        store.addWallet("lbp", "5000000", "LBP")
        add(tx("t", TransactionType.TRANSFER, "1000", from = "lbp", to = "usd")).getOrThrow()
        store.addCurrency("LBP", "50000", decimals = 0)

        val stored = store.transactions.getValue("t")
        update(stored, stored.copy(amount = BigDecimal("1000000"))).getOrThrow()

        // At the rate of its day
        assertEquals(BigDecimal("11.17"), store.transactions.getValue("t").destinationAmount)
    }

    @Test
    fun `changing the amount after the source wallet was deleted still converts`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "100", from = "usd", to = "eur")
        add(transfer).getOrThrow()
        store.walletRepository.deleteWallet("usd")

        update(transfer, transfer.copy(amount = BigDecimal("110"))).getOrThrow()

        assertBalance("101.20", "eur")
    }

    @Test
    fun `changing the destination after the source wallet was deleted still converts`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "50", from = "eur", to = "usd")
        add(transfer).getOrThrow()
        store.walletRepository.deleteWallet("eur")

        update(transfer, transfer.copy(toWalletId = "usd2")).getOrThrow()

        assertBalance("100", "usd")
        assertBalance("54.35", "usd2")
        val stored = store.transactions.getValue("t")
        assertEquals("EUR", stored.originalCurrency)
        assertEquals(BigDecimal("0.92"), stored.exchangeRate)
        assertEquals(BigDecimal("54.35"), stored.amountInDefaultCurrency)
    }

    @Test
    fun `update expense amount adjusts balance`() = runTest {
        val expense = tx("e", TransactionType.EXPENSE, "30", from = "usd")
        add(expense).getOrThrow()
        update(expense, expense.copy(amount = BigDecimal("45"))).getOrThrow()
        assertBalance("55", "usd")
    }

    @Test
    fun `changing type from expense to income adjusts balance`() = runTest {
        val expense = tx("e", TransactionType.EXPENSE, "30", from = "usd")
        add(expense).getOrThrow()
        update(
            expense,
            expense.copy(type = TransactionType.INCOME, fromWalletId = null, toWalletId = "usd")
        ).getOrThrow()
        assertBalance("130", "usd")
    }

    @Test
    fun `changing transfer destination moves credit to the new wallet`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "40", from = "usd", to = "usd2")
        add(transfer).getOrThrow()
        // As the form does it: with what arrived in the wallet it went to before
        val stored = store.transactions.getValue("t")
        update(stored, stored.copy(toWalletId = "eur")).getOrThrow()
        assertBalance("60", "usd")
        assertBalance("0", "usd2")
        assertBalance("36.80", "eur")
    }

    @Test
    fun `update of unknown transaction fails without touching balances`() = runTest {
        val ghost = tx("ghost", TransactionType.EXPENSE, "30", from = "usd")
        assertTrue(update(ghost, ghost.copy(amount = BigDecimal("10"))).isFailure)
        assertBalance("100", "usd")
    }

    @Test
    fun `failure mid-transfer rolls back the insert and the debit`() = runTest {
        val transfer = tx("t", TransactionType.TRANSFER, "40", from = "usd", to = "usd2")
        // Debit succeeds, credit (second wallet update) fails
        store.failWalletUpdateAfter = 2

        assertTrue(add(transfer).isFailure)

        assertBalance("100", "usd")
        assertBalance("0", "usd2")
        assertFalse(store.transactions.containsKey("t"))
    }

    @Test
    fun `settling a cross-currency debt returns the original amounts`() = runTest {
        val debt = tx("d", TransactionType.TRANSFER, "100", from = "usd", to = "eur", isDebt = true)
        add(debt).getOrThrow()
        // Rates move before settlement
        store.addCurrency("EUR", "0.50")

        settle(store.transactions.getValue("d")).getOrThrow()

        assertBalance("100", "usd")
        assertBalance("0", "eur")
        assertTrue(store.transactions.getValue("d").debtSettled)
    }

    @Test
    fun `settling after the receiving wallet was deleted is recorded in the currency of the debt`() = runTest {
        store.addCurrency("KWD", "0.30715", decimals = 3)
        store.addWallet("kwd", "20.000", "KWD")
        store.addWallet("kwd2", "0.000", "KWD")
        add(tx("d", TransactionType.TRANSFER, "1.250", from = "kwd", to = "kwd2", isDebt = true)).getOrThrow()
        store.walletRepository.deleteWallet("kwd2")

        settle(store.transactions.getValue("d")).getOrThrow()

        assertBalance("20.000", "kwd")
        val settlement = store.transactions.getValue(store.transactions.getValue("d").relatedTransactionId!!)
        assertEquals("KWD", settlement.originalCurrency)
        assertEquals(BigDecimal("1.250"), settlement.amount)
        assertEquals(BigDecimal("0.30715"), settlement.exchangeRate)
        assertEquals(BigDecimal("4.07"), settlement.amountInDefaultCurrency)
    }

    @Test
    fun `an amount never gets the currency of another wallet when the one it was in is deleted`() = runTest {
        store.addCurrency("KWD", "0.30715", decimals = 3)
        store.addWallet("kwd", "0.000", "KWD")
        add(tx("d", TransactionType.TRANSFER, "10.00", from = "usd", to = "kwd", isDebt = true)).getOrThrow()
        assertEquals(BigDecimal("3.072"), store.transactions.getValue("d").destinationAmount)
        store.walletRepository.deleteWallet("kwd")

        settle(store.transactions.getValue("d")).getOrThrow()

        assertBalance("100.00", "usd")
        val settlement = store.transactions.getValue(store.transactions.getValue("d").relatedTransactionId!!)
        // Not 3.072, which were dinars
        assertEquals(BigDecimal("10.00"), settlement.amount)
        assertEquals("USD", settlement.originalCurrency)
        assertEquals(BigDecimal("10.00"), settlement.destinationAmount)
    }

    @Test
    fun `failed settlement leaves debt unsettled`() = runTest {
        val debt = tx("d", TransactionType.TRANSFER, "40", from = "usd", to = "usd2", isDebt = true)
        add(debt).getOrThrow()
        store.failNextWalletUpdate = true

        assertTrue(settle(store.transactions.getValue("d")).isFailure)

        assertFalse(store.transactions.getValue("d").debtSettled)
        assertBalance("60", "usd")
        assertBalance("40", "usd2")
        assertEquals(1, store.transactions.size)
    }

    // ========== Debt and settlement consistency ==========

    private suspend fun settledDebt(): Pair<Transaction, Transaction> {
        add(tx("debt", TransactionType.TRANSFER, "30", from = "usd", to = "usd2", isDebt = true)).getOrThrow()
        settle(store.transactions.getValue("debt")).getOrThrow()
        val debt = store.transactions.getValue("debt")
        val settlement = store.transactions.getValue(debt.relatedTransactionId!!)
        return debt to settlement
    }

    @Test
    fun `deleting a settled debt is refused and changes nothing`() = runTest {
        val (debt, _) = settledDebt()

        assertTrue(delete(debt).isFailure)
        assertFalse(store.transactions.getValue("debt").isDeleted)
        assertBalance("100", "usd")
        assertBalance("0", "usd2")
    }

    @Test
    fun `undoing a delete brings back the transaction and the balances, once`() = runTest {
        add(tx("t", TransactionType.TRANSFER, "30", from = "usd", to = "usd2")).getOrThrow()
        val deleted = delete(store.transactions.getValue("t")).getOrThrow()!!
        assertBalance("100", "usd")

        undoDelete(deleted).getOrThrow()
        undoDelete(deleted).getOrThrow()

        assertFalse(store.transactions.getValue("t").isDeleted)
        assertBalance("70", "usd")
        assertBalance("30", "usd2")
    }

    @Test
    fun `what was deleted comes back only while its wallet is there`() = runTest {
        add(tx("own", TransactionType.EXPENSE, "10", from = "usd2")).getOrThrow()
        add(tx("shared", TransactionType.TRANSFER, "20", from = "usd", to = "usd2")).getOrThrow()
        val own = delete(store.transactions.getValue("own")).getOrThrow()!!
        val shared = delete(store.transactions.getValue("shared")).getOrThrow()!!
        store.walletRepository.deleteWallet("usd2")

        val refused = undoDelete(own).exceptionOrNull() as DomainException
        assertEquals(DomainError.UNDO_NOT_POSSIBLE, refused.error)
        assertTrue(store.transactions.getValue("own").isDeleted)

        // The other wallet of a transfer still counts it
        undoDelete(shared).getOrThrow()
        assertBalance("80", "usd")
    }

    @Test
    fun `what was deleted comes back to where it belongs by now`() = runTest {
        add(tx("own", TransactionType.EXPENSE, "10", from = "usd2")).getOrThrow()
        add(tx("shared", TransactionType.TRANSFER, "20", from = "usd", to = "usd2")).getOrThrow()
        val own = delete(store.transactions.getValue("own")).getOrThrow()!!
        val shared = delete(store.transactions.getValue("shared")).getOrThrow()!!
        // The wallet has got another currency since. Its deleted transactions have nothing to do with it any more
        store.transactions["own"] = store.transactions.getValue("own").copy(fromWalletId = "nobody's")
        store.transactions["shared"] = store.transactions.getValue("shared").copy(toWalletId = "nobody's")

        val refused = undoDelete(own).exceptionOrNull() as DomainException
        assertEquals(DomainError.UNDO_NOT_POSSIBLE, refused.error)
        undoDelete(shared).getOrThrow()

        assertBalance("80", "usd")
        assertBalance("0", "usd2")
    }

    @Test
    fun `ten dollars do not come back as ten euros`() = runTest {
        add(tx("coffee", TransactionType.EXPENSE, "10", from = "usd2")).getOrThrow()
        val deleted = delete(store.transactions.getValue("coffee")).getOrThrow()!!
        // Without transactions it can get another currency
        store.wallets["usd2"] = store.wallets.getValue("usd2").copy(currency = "EUR")

        val refused = undoDelete(deleted).exceptionOrNull() as DomainException

        assertEquals(DomainError.UNDO_NOT_POSSIBLE, refused.error)
        assertBalance("0", "usd2")
    }

    @Test
    fun `an entry whose wallet was gone before it was deleted comes back as well`() = runTest {
        store.transactions["old"] = tx("old", TransactionType.EXPENSE, "10", from = "gone")
        val deleted = delete(store.transactions.getValue("old")).getOrThrow()!!

        undoDelete(deleted).getOrThrow()

        assertFalse(store.transactions.getValue("old").isDeleted)
    }

    @Test
    fun `what is not kept any more can not come back`() = runTest {
        add(tx("t", TransactionType.EXPENSE, "30", from = "usd")).getOrThrow()
        val deleted = delete(store.transactions.getValue("t")).getOrThrow()!!
        store.transactions.clear()

        val refused = undoDelete(deleted).exceptionOrNull() as DomainException

        assertEquals(DomainError.UNDO_NOT_POSSIBLE, refused.error)
        assertBalance("100", "usd")
    }

    @Test
    fun `undoing the delete of a settlement settles its debt again`() = runTest {
        val (_, settlement) = settledDebt()
        val deleted = delete(settlement).getOrThrow()!!

        undoDelete(deleted).getOrThrow()

        val debt = store.transactions.getValue("debt")
        assertEquals(true, debt.debtSettled)
        assertEquals(settlement.id, debt.relatedTransactionId)
        assertBalance("100", "usd")
        assertBalance("0", "usd2")
    }

    @Test
    fun `a settlement can not come back once its debt was settled another way`() = runTest {
        val (_, settlement) = settledDebt()
        val deleted = delete(settlement).getOrThrow()!!
        settle(store.transactions.getValue("debt")).getOrThrow()

        assertEquals(true, undoDelete(deleted).isFailure)

        assertBalance("100", "usd")
        assertBalance("0", "usd2")
    }

    @Test
    fun `deleting a settlement reopens its debt`() = runTest {
        val (_, settlement) = settledDebt()

        delete(settlement).getOrThrow()

        val debt = store.transactions.getValue("debt")
        assertFalse(debt.debtSettled)
        assertEquals(null, debt.relatedTransactionId)
        assertBalance("70", "usd")
        assertBalance("30", "usd2")
    }

    @Test
    fun `changing the amount of a settled debt is refused`() = runTest {
        val (debt, _) = settledDebt()

        val result = update(debt, debt.copy(amount = BigDecimal("31")))

        assertTrue(result.isFailure)
        assertBalance("100", "usd")
    }

    @Test
    fun `editing the description of a settled debt keeps it settled`() = runTest {
        val (debt, _) = settledDebt()

        update(debt, debt.copy(description = "lunch")).getOrThrow()

        val stored = store.transactions.getValue("debt")
        assertTrue(stored.isDebt)
        assertTrue(stored.debtSettled)
        assertEquals("lunch", stored.description)
        assertBalance("100", "usd")
    }

    @Test
    fun `another description keeps what arrived for less than a cent`() = runTest {
        store.addCurrency("LBP", "89500")
        store.addWallet("lbp", "0", "LBP")
        add(tx("t", TransactionType.TRANSFER, "0", from = "usd", to = "lbp").copy(destinationAmount = BigDecimal("400"))).getOrThrow()
        val stored = store.transactions.getValue("t")

        update(stored, stored.copy(description = "Coins")).getOrThrow()

        assertBalance("400", "lbp")
        assertEquals(BigDecimal("400"), store.transactions.getValue("t").destinationAmount)
    }

    @Test
    fun `changing the amount of a settlement is refused`() = runTest {
        val (_, settlement) = settledDebt()

        assertTrue(update(settlement, settlement.copy(amount = BigDecimal("1"))).isFailure)
    }

    // ========== Currency record ==========

    @Test
    fun `new rows record the wallet currency and the amount in the default currency`() = runTest {
        add(tx("e", TransactionType.EXPENSE, "9.20", from = "eur")).getOrThrow()

        val stored = store.transactions.getValue("e")
        assertEquals("EUR", stored.originalCurrency)
        assertEquals("USD", stored.defaultCurrency)
        assertEquals(0, BigDecimal("0.92").compareTo(stored.exchangeRate))
        assertEquals(0, BigDecimal("10.00").compareTo(stored.amountInDefaultCurrency))
    }

    @Test
    fun `income is recorded in the receiving wallet's currency`() = runTest {
        add(tx("i", TransactionType.INCOME, "4.60", to = "eur")).getOrThrow()

        assertEquals("EUR", store.transactions.getValue("i").originalCurrency)
        assertEquals(0, BigDecimal("5.00").compareTo(store.transactions.getValue("i").amountInDefaultCurrency))
    }

    @Test
    fun `editing only the description keeps the recorded rate`() = runTest {
        add(tx("e", TransactionType.EXPENSE, "9.20", from = "eur")).getOrThrow()
        store.addCurrency("EUR", "0.50")
        val stored = store.transactions.getValue("e")

        update(stored, stored.copy(description = "changed")).getOrThrow()

        assertEquals(0, BigDecimal("0.92").compareTo(store.transactions.getValue("e").exchangeRate))
    }

    // ========== Balance invariant ==========

    /**
     * Random add, edit, delete and settle operations. Afterwards every wallet's balance
     * must equal its opening balance plus the signed sum of its live transactions.
     */
    @Test
    fun `balances always match the transaction history`() = runTest {
        val random = java.util.Random(42)
        val walletIds = listOf("usd", "usd2", "eur")
        val opening = walletIds.associateWith { store.balanceOf(it) }
        val types = TransactionType.values()

        repeat(300) { step ->
            val live = store.transactions.values.filter { !it.isDeleted }
            when (random.nextInt(4)) {
                0, 1 -> {
                    val type = types[random.nextInt(types.size)]
                    val from = walletIds[random.nextInt(3)]
                    val to = walletIds.filter { it != from }[random.nextInt(2)]
                    val amount = BigDecimal(random.nextInt(10_000) + 1).movePointLeft(2)
                    add(
                        when (type) {
                            TransactionType.INCOME -> tx("t$step", type, amount.toPlainString(), to = to)
                            TransactionType.EXPENSE -> tx("t$step", type, amount.toPlainString(), from = from)
                            TransactionType.TRANSFER -> tx("t$step", type, amount.toPlainString(), from = from, to = to, isDebt = random.nextBoolean())
                        }
                    )
                }
                2 -> live.randomOrNull(random)?.let { t ->
                    val newAmount = BigDecimal(random.nextInt(10_000) + 1).movePointLeft(2)
                    update(t, t.copy(amount = if (random.nextBoolean()) newAmount else t.amount, description = "e$step"))
                }
                else -> live.randomOrNull(random)?.let { t ->
                    if (t.isDebt && !t.debtSettled && random.nextBoolean()) settle(t) else delete(t)
                }
            }
        }

        val live = store.transactions.values.filter { !it.isDeleted }
        walletIds.forEach { walletId ->
            var expected = opening.getValue(walletId)
            live.forEach { t ->
                when (t.type) {
                    TransactionType.INCOME -> if (t.toWalletId == walletId) expected += t.amount
                    TransactionType.EXPENSE -> if (t.fromWalletId == walletId) expected -= t.amount
                    TransactionType.TRANSFER -> {
                        if (t.fromWalletId == walletId) expected -= t.amount
                        if (t.toWalletId == walletId) expected += (t.destinationAmount ?: t.amount)
                    }
                }
            }
            assertEquals("balance of $walletId", 0, expected.compareTo(store.balanceOf(walletId)))
        }
    }

    private fun <T> List<T>.randomOrNull(random: java.util.Random): T? =
        if (isEmpty()) null else this[random.nextInt(size)]

    @Test
    fun `settling a debt twice moves the money back once`() = runTest {
        add(tx("debt", TransactionType.TRANSFER, "30", from = "usd", to = "usd2", isDebt = true)).getOrThrow()
        val seenByTheScreen = store.transactions.getValue("debt")

        settle(seenByTheScreen).getOrThrow()
        assertEquals(true, settle(seenByTheScreen).isFailure)

        assertBalance("100", "usd")
        assertBalance("0", "usd2")
        assertEquals(2, store.transactions.size)
    }

    @Test
    fun `a debt that was deleted meanwhile can not be settled`() = runTest {
        add(tx("debt", TransactionType.TRANSFER, "30", from = "usd", to = "usd2", isDebt = true)).getOrThrow()
        val seenByTheScreen = store.transactions.getValue("debt")
        delete(seenByTheScreen).getOrThrow()

        assertEquals(true, settle(seenByTheScreen).isFailure)

        assertBalance("100", "usd")
        assertBalance("0", "usd2")
    }

    @Test
    fun `without a rate only the user can say what arrived`() = runTest {
        store.addCurrency("XYZ", "0")
        store.addWallet("xyz", "0.00", "XYZ")

        val error = add(tx("t", TransactionType.TRANSFER, "10", from = "usd", to = "xyz")).exceptionOrNull() as DomainException
        assertEquals(DomainError.NO_RATE_FOR_TRANSFER, error.error)
        assertBalance("100.00", "usd")
        assertBalance("0.00", "xyz")

        add(tx("t", TransactionType.TRANSFER, "10", from = "usd", to = "xyz").copy(destinationAmount = BigDecimal("77"))).getOrThrow()
        assertBalance("77", "xyz")
        val stored = store.transactions.getValue("t")
        assertEquals("USD", stored.originalCurrency)
    }

    @Test
    fun `an entry in a currency without a rate is not recorded as so many dollars`() = runTest {
        store.addCurrency("XYZ", "0")
        store.addWallet("xyz", "50.00", "XYZ")
        add(tx("t", TransactionType.EXPENSE, "10", from = "xyz")).getOrThrow()

        assertBalance("40.00", "xyz")
        val stored = store.transactions.getValue("t")
        assertEquals("XYZ", stored.originalCurrency)
        assertEquals(BigDecimal.ZERO, stored.exchangeRate)
        assertEquals(BigDecimal.ZERO, stored.amountInDefaultCurrency)
    }

    @Test
    fun `what arrives has the decimals of the currency it arrives in`() = runTest {
        store.addCurrency("JPY", "151.37", decimals = 0)
        store.addCurrency("KWD", "0.30715", decimals = 3)
        store.addWallet("jpy", "0", "JPY")
        store.addWallet("kwd", "0.000", "KWD")

        // 10.01 USD are 1515.2137 JPY and 3.07457... KWD
        add(tx("a", TransactionType.TRANSFER, "10.01", from = "usd", to = "jpy")).getOrThrow()
        assertEquals(BigDecimal("1515"), store.transactions.getValue("a").destinationAmount)
        add(tx("b", TransactionType.TRANSFER, "10.01", from = "usd", to = "kwd")).getOrThrow()
        assertEquals(BigDecimal("3.075"), store.transactions.getValue("b").destinationAmount)
        // 1000 JPY are 2.02913... KWD, and that is 6.61 USD
        add(tx("c", TransactionType.TRANSFER, "1000", from = "jpy", to = "kwd")).getOrThrow()
        assertEquals(BigDecimal("2.029"), store.transactions.getValue("c").destinationAmount)
        assertEquals(BigDecimal("6.61"), store.transactions.getValue("c").amountInDefaultCurrency)

        assertBalance("515", "jpy")
        assertBalance("5.104", "kwd")
    }

    @Test
    fun `a changed transfer keeps the rate it was made at, to the decimals of the other currency`() = runTest {
        store.addCurrency("KWD", "0.30715", decimals = 3)
        store.addWallet("kwd", "0.000", "KWD")
        val transfer = tx("t", TransactionType.TRANSFER, "30.00", from = "usd", to = "kwd").copy(destinationAmount = BigDecimal("9.100"))
        add(transfer).getOrThrow()

        update(transfer, transfer.copy(amount = BigDecimal("40.00"))).getOrThrow()

        assertEquals(BigDecimal("12.133"), store.transactions.getValue("t").destinationAmount)
        assertBalance("12.133", "kwd")
    }
}
