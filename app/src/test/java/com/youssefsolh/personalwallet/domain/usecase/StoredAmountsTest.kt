package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.domain.util.Limits
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.withOpeningBalances
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/**
 * Amounts add up and are converted, and so can outgrow what a form takes. Whatever comes out,
 * either it can be read again from a backup or it is not saved.
 */
class StoredAmountsTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val update = UpdateTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val undoDelete = UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val editWallet = EditWalletUseCase(store.walletRepository, store.transactionRepository, add, store.runner)
    private val setDefault = SetDefaultCurrencyUseCase(store.currencyRepository, store.runner)
    private val debts = PersonDebtUseCase(
        store.personDebtRepository, store.transactionRepository, store.walletRepository, add, delete, undoDelete, store.runner
    )

    /** The largest amount and the lowest and highest rate that can be typed in. */
    private val most = (MoneyParser.parsePlain("9".repeat(Limits.TYPED_DIGITS) + ".99", decimals = 2) as MoneyParser.Result.Ok).value
    private val lowestRate = "0." + "0".repeat(Limits.STORED_DECIMALS - 1) + "1"
    private val highestRate = "9".repeat(Limits.TYPED_DIGITS)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.92")
        store.addCurrency("LOW", lowestRate)
        store.addCurrency("BIG", highestRate)
        store.addWallet("usd", "0.00")
        store.addWallet("low", "0.00", "LOW")
        store.addWallet("big", "0.00", "BIG")
    }

    @After
    fun everythingStoredCanBeReadAgain() {
        val backup = BackupData(
            wallets = store.wallets.values.toList(),
            transactions = store.transactions.values.toList(),
            categories = emptyList(),
            currencies = store.currencies.values.toList(),
            personDebts = store.personDebts.values.toList(),
            debtPayments = store.debtPayments.values.toList()
        )
        assertThat(BackupFormat.decode(BackupFormat.encode(backup))).isEqualTo(backup)
    }

    private fun tx(id: String, type: TransactionType, amount: BigDecimal, from: String? = null, to: String? = null) = Transaction(
        id = id, amount = amount, type = type, description = id, categoryId = "c", fromWalletId = from, toWalletId = to
    )

    private fun assertTooLarge(result: Result<*>) =
        assertThat((result.exceptionOrNull() as DomainException).error).isEqualTo(DomainError.AMOUNT_TOO_LARGE)

    private fun assertBalance(walletId: String, expected: BigDecimal) =
        assertThat(store.balanceOf(walletId)).isEquivalentAccordingToCompareTo(expected)

    @Test
    fun `the largest amount can be typed, saved, changed and deleted`() = runTest {
        add(tx("a", TransactionType.INCOME, most, to = "usd")).getOrThrow()
        assertBalance("usd", most)
        update(store.transactions.getValue("a"), store.transactions.getValue("a").copy(amount = BigDecimal("1.00"))).getOrThrow()
        assertBalance("usd", BigDecimal("1"))
        delete(store.transactions.getValue("a")).getOrThrow()
        assertBalance("usd", BigDecimal.ZERO)
    }

    @Test
    fun `a balance grows no further than what can be stored, and the rest is as it was`() = runTest {
        var saved = 0
        var refused: Result<Unit>? = null
        while (refused == null) {
            val result = add(tx("t$saved", TransactionType.INCOME, most, to = "usd"))
            if (result.isSuccess) saved++ else refused = result
            check(saved < 2_000)
        }

        assertTooLarge(refused)
        // A thousand times the largest amount
        assertThat(saved).isEqualTo(1_000)
        assertBalance("usd", most * BigDecimal(1_000))
        assertThat(store.transactions).hasSize(1_000)
        // There is always a way back
        add(tx("out", TransactionType.EXPENSE, most, from = "usd")).getOrThrow()
        delete(store.transactions.getValue("t0")).getOrThrow()
        assertBalance("usd", most * BigDecimal(998))
    }

    @Test
    fun `amounts from before there was a limit can still be deleted and put right`() = runTest {
        val huge = BigDecimal("1.0E+20")
        store.wallets["usd"] = store.wallets.getValue("usd").copy(balance = huge * BigDecimal(3))
        listOf("a", "b", "c").forEach { store.transactions[it] = tx(it, TransactionType.INCOME, huge, to = "usd") }

        delete(store.transactions.getValue("a")).getOrThrow()
        assertBalance("usd", huge * BigDecimal(2))
        update(store.transactions.getValue("b"), store.transactions.getValue("b").copy(amount = BigDecimal("7.00"))).getOrThrow()
        delete(store.transactions.getValue("c")).getOrThrow()

        assertBalance("usd", BigDecimal("7"))
        store.transactions.keys.removeAll(setOf("a", "c"))
    }

    @Test
    fun `a converted amount that gets too large is not saved`() = runTest {
        // Sent from a currency with a tiny rate: worth 10^55 dollars
        assertTooLarge(add(tx("a", TransactionType.TRANSFER, most, from = "low", to = "usd")))
        assertTooLarge(add(tx("b", TransactionType.TRANSFER, most, from = "usd", to = "big")))
        // Only what it is worth in the default currency would be too large
        assertTooLarge(add(tx("c", TransactionType.EXPENSE, most, from = "low")))

        assertThat(store.transactions).isEmpty()
        assertBalance("usd", BigDecimal.ZERO)
        assertBalance("low", BigDecimal.ZERO)
    }

    @Test
    fun `the amount received can still be given by hand`() = runTest {
        add(tx("a", TransactionType.TRANSFER, most, from = "usd", to = "big").copy(destinationAmount = BigDecimal("5.00"))).getOrThrow()
        assertBalance("big", BigDecimal("5"))
    }

    @Test
    fun `a new amount is not saved when the converted one that follows from it is too large`() = runTest {
        // The bank gave 10^12 for a cent
        add(
            tx("a", TransactionType.TRANSFER, BigDecimal("0.01"), from = "usd", to = "big")
                .copy(destinationAmount = BigDecimal("1000000000000.00"))
        ).getOrThrow()
        val stored = store.transactions.getValue("a")

        assertTooLarge(update(stored, stored.copy(amount = most)))

        assertThat(store.transactions.getValue("a")).isEqualTo(stored)
        assertBalance("usd", BigDecimal("-0.01"))
        assertBalance("big", BigDecimal("1000000000000"))
    }

    @Test
    fun `a new amount is not saved when only its worth in the default currency gets too large`() = runTest {
        store.addCurrency("MID", "0.000000000001")
        store.addWallet("mid", "0.00", "MID")
        add(tx("a", TransactionType.EXPENSE, BigDecimal("0.01"), from = "mid")).getOrThrow()
        val stored = store.transactions.getValue("a")

        // The balance has room for it, the ten to the 27th dollars have not
        assertTooLarge(update(stored, stored.copy(amount = most)))

        assertThat(store.transactions.getValue("a")).isEqualTo(stored)
        assertBalance("mid", BigDecimal("-0.01"))
    }

    @Test
    fun `a balance is not corrected to one that is too large`() = runTest {
        // More than there is room for, which only a file that was changed by hand can hold
        repeat(11) { store.transactions["t$it"] = tx("t$it", TransactionType.INCOME, most * BigDecimal(100), to = "usd") }
        val check = CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner)

        assertTooLarge(check.useHistory("usd"))
        assertTooLarge(check.keepBalance("usd"))

        assertBalance("usd", BigDecimal.ZERO)
        assertThat(store.wallets.getValue("usd").openingBalance).isEquivalentAccordingToCompareTo(BigDecimal.ZERO)
    }

    @Test
    fun `the starting balance worked out for an old backup is checked, too`() {
        fun oldBackup(expenses: Int) = BackupData(
            wallets = listOf(store.wallets.getValue("usd")),
            transactions = List(expenses) { tx("t$it", TransactionType.EXPENSE, most * BigDecimal(100), from = "usd") },
            categories = emptyList(),
            version = "3"
        )
        val opening = oldBackup(9).withOpeningBalances().wallets.single().openingBalance
        assertThat(opening).isEquivalentAccordingToCompareTo(most * BigDecimal(900))
        assertTooLarge(runCatching { oldBackup(11).withOpeningBalances() })
    }

    @Test
    fun `from the lowest to the highest balance and back`() = runTest {
        // Only in a wallet with a history is a new balance a difference
        add(tx("in", TransactionType.INCOME, BigDecimal.ONE, to = "usd")).getOrThrow()
        add(tx("out", TransactionType.EXPENSE, BigDecimal.ONE, from = "usd")).getOrThrow()
        editWallet("usd", "Bank", most, "USD").getOrThrow()
        editWallet("usd", "Bank", most.negate(), "USD").getOrThrow()
        editWallet("usd", "Bank", most, "USD").getOrThrow()
        assertBalance("usd", most)
        // A difference has a digit more than what was typed
        assertThat(store.transactions.values.map { it.amount }).containsAtLeast(most, most + most)
    }

    @Test
    fun `undoing a deletion is refused when the balance has no room for it any more`() = runTest {
        add(tx("a", TransactionType.INCOME, most, to = "usd")).getOrThrow()
        val deleted = delete(store.transactions.getValue("a")).getOrThrow()!!
        repeat(1_000) { add(tx("t$it", TransactionType.INCOME, most, to = "usd")).getOrThrow() }

        assertTooLarge(undoDelete(deleted))

        assertThat(store.transactions.getValue("a").isDeleted).isTrue()
        assertBalance("usd", most * BigDecimal(1_000))
    }

    @Test
    fun `a debt with a long name and a long note fits into its transaction`() = runTest {
        val debt = PersonDebt(
            id = "d", person = "p".repeat(Limits.NAME_LENGTH), direction = DebtDirection.BORROWED, amount = most, currency = "USD",
            description = "n".repeat(Limits.DESCRIPTION_LENGTH), date = 1L
        )
        debts.add(debt, "usd").getOrThrow()
        debts.addPayment("d", most, 2L, "usd").getOrThrow()

        val texts = store.transactions.values.map { it.description }
        assertThat(texts).hasSize(2)
        assertThat(texts.map { it.length }.toSet()).containsExactly(Limits.DESCRIPTION_LENGTH)
        assertThat(texts.first()).startsWith(debt.person + ": n")
    }

    @Test
    fun `a default currency that would put another rate out of range is refused, and no rate changes`() = runTest {
        val before = store.currencies.toMap()
        for (code in listOf("LOW", "BIG")) {
            val error = setDefault(code).exceptionOrNull() as DomainException
            assertThat(error.error).isEqualTo(DomainError.RATES_OUT_OF_RANGE)
            assertThat(store.currencies).isEqualTo(before)
        }

        store.currencies.remove("LOW")
        setDefault("BIG").getOrThrow()
        assertThat(store.currencies.getValue("BIG").isDefault).isTrue()
    }
}
