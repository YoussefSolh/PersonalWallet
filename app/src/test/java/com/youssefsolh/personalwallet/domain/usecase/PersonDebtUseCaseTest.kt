package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DebtDirection
import com.youssefsolh.personalwallet.domain.model.PersonDebt
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.util.PaymentPlanner
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

class PersonDebtUseCaseTest {

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val deleteTransaction = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val debts = PersonDebtUseCase(
        store.personDebtRepository,
        store.transactionRepository,
        store.walletRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        deleteTransaction,
        UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner),
        store.runner
    )

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("cash", "100.00")
        store.addWallet("trip", "100.00", "EUR")
        store.wallets.replaceAll { _, wallet -> wallet.copy(openingBalance = wallet.balance) }
    }

    private fun debt(
        direction: DebtDirection = DebtDirection.LENT,
        amount: String = "60.00",
        id: String = "d",
        person: String = "Sam",
        description: String = "",
        dueDate: Long? = null
    ) = PersonDebt(
        id = id, person = person, direction = direction, amount = BigDecimal(amount), currency = "USD", description = description,
        date = 1_000L, dueDate = dueDate
    )

    private fun assertCash(expected: String) =
        assertThat(store.balanceOf("cash")).isEquivalentAccordingToCompareTo(BigDecimal(expected))

    private suspend fun stored() = store.personDebtRepository.getById("d")!!

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

    @Test
    fun `lending takes the money out of the wallet, and repayments bring it back`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        assertCash("40")

        debts.addPayment("d", BigDecimal("25"), 2_000L, "cash").getOrThrow()
        assertCash("65")
        assertThat(stored().remaining).isEquivalentAccordingToCompareTo(BigDecimal("35"))
        assertThat(stored().isSettled).isFalse()

        debts.addPayment("d", BigDecimal("35"), 3_000L, "cash").getOrThrow()
        assertCash("100")
        assertThat(stored().isSettled).isTrue()
    }

    @Test
    fun `borrowing brings money in, and paying back takes it out`() = runTest {
        debts.add(debt(DebtDirection.BORROWED), "cash").getOrThrow()
        assertCash("160")
        debts.addPayment("d", BigDecimal("60"), 2_000L, "cash").getOrThrow()
        assertCash("100")
    }

    @Test
    fun `a debt without a wallet changes no balance`() = runTest {
        debts.add(debt(), null).getOrThrow()
        debts.addPayment("d", BigDecimal("10"), 2_000L, null).getOrThrow()
        assertCash("100")
        assertThat(store.transactions).isEmpty()
        assertThat(stored().paid).isEquivalentAccordingToCompareTo(BigDecimal("10"))
    }

    @Test
    fun `more than what is left is refused`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        assertThat(errorOf(debts.addPayment("d", BigDecimal("60.01"), 2_000L, "cash"))).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        assertCash("40")
    }

    @Test
    fun `a wallet in another currency is refused`() = runTest {
        assertThat(errorOf(debts.add(debt(), "trip"))).isEqualTo(DomainError.WALLET_CURRENCY_DIFFERS)
        assertThat(store.personDebts).isEmpty()
    }

    @Test
    fun `deleting a payment opens the debt again and corrects the wallet`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("60"), 2_000L, "cash").getOrThrow()
        val payment = store.debtPayments.keys.single()

        debts.deletePayment("d", payment).getOrThrow()
        debts.deletePayment("d", payment).getOrThrow()

        assertCash("40")
        assertThat(stored().isSettled).isFalse()
    }

    @Test
    fun `deleting a debt puts every wallet back`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("20"), 2_000L, "cash").getOrThrow()

        debts.delete("d").getOrThrow()

        assertCash("100")
        assertThat(store.personDebts).isEmpty()
        assertThat(store.debtPayments).isEmpty()
    }

    @Test
    fun `a debt outlives the wallet it came from`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        store.transactionRepository.deleteIncomeAndExpensesForWallet("cash")
        store.walletRepository.deleteWallet("cash")

        assertThat(stored().remaining).isEquivalentAccordingToCompareTo(BigDecimal("60"))
        assertThat(debts.delete("d").isSuccess).isTrue()
    }

    @Test
    fun `its transactions can not be changed behind its back`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        val transaction = store.transactions.values.single()
        val update = UpdateTransactionUseCase(store.transactionRepository, updater, store.runner)

        assertThat(errorOf(deleteTransaction(transaction))).isEqualTo(DomainError.TRANSACTION_BELONGS_TO_DEBT)
        assertThat(errorOf(update(transaction, transaction.copy(amount = BigDecimal("1")))))
            .isEqualTo(DomainError.TRANSACTION_BELONGS_TO_DEBT)
        assertCash("40")
    }

    @Test
    fun `lending and borrowing are not spending or income in reports`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("20"), 2_000L, "cash").getOrThrow()
        val amounts = ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository)
        assertThat(amounts.load(0, Long.MAX_VALUE).rows).isEmpty()
    }

    @Test
    fun `renaming reaches the wallet's transactions`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.edit("d", "Samira", "Concert tickets", dueDate = 9_000L).getOrThrow()

        assertThat(store.transactions.values.single().description).isEqualTo("Samira: Concert tickets")
        assertThat(stored().isOverdue(now = 9_001L)).isTrue()
        assertThat(stored().isOverdue(now = 8_999L)).isFalse()
    }

    // One payment for several debts

    /** Tickets for 60.00, due first, and lunch for 20.00, with the money from the wallet. Then there are 20.00 in it. */
    private suspend fun lendTwice() {
        debts.add(debt(id = "lunch", amount = "20.00", description = "Lunch"), "cash").getOrThrow()
        debts.add(debt(id = "tickets", amount = "60.00", description = "Tickets", dueDate = 9_000L), "cash").getOrThrow()
        assertCash("20")
    }

    private fun plan(amount: String, direction: DebtDirection = DebtDirection.LENT) =
        PaymentPlanner.payment(everything(), "USD", direction, BigDecimal(amount))

    private fun everything() = store.personDebts.values.map { debt ->
        PersonDebtWithPayments(debt, store.debtPayments.values.filter { it.debtId == debt.id })
    }

    private fun remaining(id: String): BigDecimal = everything().first { it.debt.id == id }.remaining

    private fun assertBalancesAddUp() = runBlocking {
        val check = CheckBalancesUseCase(store.walletRepository, store.transactionRepository, store.runner)
        assertThat(check().getOrThrow()).isEmpty()
    }

    @Test
    fun `one payment settles what is due first and a part of the next debt`() = runTest {
        lendTwice()
        val recorded = debts.addPayments(plan("70.00").parts, 5_000L, "cash").getOrThrow()

        assertThat(recorded.map { it.debtId to it.amount.toInt() }).containsExactly("tickets" to 60, "lunch" to 10).inOrder()
        assertThat(recorded.map { it.date }.toSet()).containsExactly(5_000L)
        assertThat(remaining("tickets").signum()).isEqualTo(0)
        assertThat(remaining("lunch")).isEquivalentAccordingToCompareTo(BigDecimal("10"))
        assertCash("90")
        // In the wallet it looks like every other payment
        val booked = recorded.map { store.transactions.getValue(it.transactionId!!) }
        assertThat(booked.map { it.description }).containsExactly("Sam: Tickets", "Sam: Lunch").inOrder()
        assertThat(booked.map { it.categoryId }.toSet()).containsExactly(SystemCategories.DEBT_REPAID_TO_ME)
        assertBalancesAddUp()
    }

    @Test
    fun `it can be taken back as a whole, also twice`() = runTest {
        lendTwice()
        val recorded = debts.addPayments(plan("70.00").parts, 5_000L, "cash").getOrThrow()

        debts.undoPayments(recorded).getOrThrow()
        debts.undoPayments(recorded).getOrThrow()

        assertCash("20")
        assertThat(store.debtPayments).isEmpty()
        assertThat(remaining("tickets")).isEquivalentAccordingToCompareTo(BigDecimal("60"))
        assertBalancesAddUp()
    }

    @Test
    fun `taking it back leaves alone what was changed in the meantime`() = runTest {
        lendTwice()
        val recorded = debts.addPayments(plan("70.00").parts, 5_000L, "cash").getOrThrow()
        debts.deletePayment("lunch", recorded.last().id).getOrThrow()
        debts.delete("tickets").getOrThrow()
        assertCash("80")

        debts.undoPayments(recorded).getOrThrow()
        assertCash("80")
        assertBalancesAddUp()
    }

    @Test
    fun `all of it is recorded, or nothing`() = runTest {
        lendTwice()
        val parts = plan("80.00").parts
        // Since the user has seen the plan, a part of the last debt was paid elsewhere
        debts.addPayment("lunch", BigDecimal("0.01"), 4_000L, null).getOrThrow()

        assertThat(errorOf(debts.addPayments(parts, 5_000L, "cash"))).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        assertThat(errorOf(debts.addPayments(plan("1").parts, 5_000L, "trip"))).isEqualTo(DomainError.WALLET_CURRENCY_DIFFERS)
        store.failWalletUpdateAfter = 2
        assertThat(debts.addPayments(plan("70").parts, 5_000L, "cash").isFailure).isTrue()

        assertCash("20")
        assertThat(store.debtPayments).hasSize(1)
        assertBalancesAddUp()
    }

    @Test
    fun `settling up moves only the difference through the wallet`() = runTest {
        lendTwice()
        debts.add(debt(DebtDirection.BORROWED, "30.00", id = "taxi"), "cash").getOrThrow()
        assertCash("50")

        val recorded = debts.addPayments(PaymentPlanner.settlement(everything(), "USD").parts, 5_000L, "cash").getOrThrow()

        assertCash("100")
        assertThat(everything().all { it.isSettled }).isTrue()
        val throughWallet = recorded.filter { it.transactionId != null }.fold(BigDecimal.ZERO) { sum, payment -> sum + payment.amount }
        assertThat(throughWallet).isEquivalentAccordingToCompareTo(BigDecimal("50"))

        debts.undoPayments(recorded).getOrThrow()
        assertCash("50")
        assertThat(everything().none { it.isSettled }).isTrue()
        assertBalancesAddUp()
    }

    @Test
    fun `a payment without a wallet pays several debts as well`() = runTest {
        lendTwice()
        val recorded = debts.addPayments(plan("80.00").parts, 5_000L, null).getOrThrow()
        assertThat(recorded.all { it.transactionId == null }).isTrue()
        assertThat(everything().all { it.isSettled }).isTrue()
        assertCash("20")
    }

    // Undoing the deletion of a payment

    @Test
    fun `a deleted payment comes back as it was, with its transaction`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("25.00"), 2_000L, "cash").getOrThrow()
        val before = store.debtPayments.values.single()
        val deleted = debts.deletePayment("d", before.id).getOrThrow()!!
        assertCash("40")

        debts.restorePayment(deleted).getOrThrow()
        debts.restorePayment(deleted).getOrThrow()

        assertThat(store.debtPayments.values).containsExactly(before)
        assertThat(store.transactionRepository.getTransactionById(before.transactionId!!)?.timestamp).isEqualTo(2_000L)
        assertCash("65")
        assertBalancesAddUp()
    }

    @Test
    fun `it does not come back when something else was paid instead`() = runTest {
        debts.add(debt(), "cash").getOrThrow()
        debts.addPayment("d", BigDecimal("60"), 2_000L, "cash").getOrThrow()
        val deleted = debts.deletePayment("d", store.debtPayments.keys.single()).getOrThrow()!!
        debts.addPayment("d", BigDecimal("0.50"), 3_000L, "cash").getOrThrow()

        assertThat(errorOf(debts.restorePayment(deleted))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertCash("40.50")
        debts.delete("d").getOrThrow()
        assertThat(errorOf(debts.restorePayment(deleted))).isEqualTo(DomainError.DEBT_NOT_FOUND)
        assertCash("100")
    }

    // The name of a person

    @Test
    fun `a corrected name reaches every debt of the person and its transactions`() = runTest {
        debts.add(debt(id = "a", person = "sam", description = "Tickets"), "cash").getOrThrow()
        debts.add(debt(id = "b", person = " Sam "), null).getOrThrow()
        debts.add(debt(id = "c", person = "Samuel K."), null).getOrThrow()
        debts.addPayment("a", BigDecimal("5"), 2_000L, "cash").getOrThrow()

        debts.rename("SAM", "  Samuel  ").getOrThrow()

        assertThat(store.personDebts.mapValues { it.value.person }).containsExactly("a", "Samuel", "b", "Samuel", "c", "Samuel K.")
        assertThat(store.transactions.values.map { it.description }.toSet()).containsExactly("Samuel: Tickets")
        assertCash("45")
    }

    @Test
    fun `a name that is there already joins the two, in one spelling`() = runTest {
        debts.add(debt(id = "a", person = "Sammy"), null).getOrThrow()
        debts.add(debt(id = "b", person = "sam"), null).getOrThrow()
        debts.add(debt(id = "c", person = "Samira"), null).getOrThrow()

        debts.rename("Sammy", "Sam").getOrThrow()
        assertThat(store.personDebts.values.map { it.person }).containsExactly("Sam", "Sam", "Samira")
    }

    @Test
    fun `nobody loses their name`() = runTest {
        debts.add(debt(), null).getOrThrow()
        assertThat(debts.rename("Sam", " \u200B ").isFailure).isTrue()
        assertThat(stored().debt.person).isEqualTo("Sam")
        debts.rename("Sam", "s".repeat(300)).getOrThrow()
        assertThat(stored().debt.person).hasLength(200)
    }
}
