package com.youssefsolh.personalwallet.domain.loans

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.usecase.AddDueTransactionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.AnswerBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.ReportAmounts
import com.youssefsolh.personalwallet.domain.usecase.UndoAddedBillUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.domain.util.withoutThoseOf
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FakeLoanRepository
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

class LoanUseCaseTest {

    private val store = InMemoryWalletStore()
    private val loans = FakeLoanRepository()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val useCase = LoanUseCase(
        loans, store.recurringRepository, store.walletRepository, store.currencyRepository, store.transactionRepository, add, delete,
        UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner), store.runner
    )
    private val answer = AnswerBillUseCase(store.recurringRepository, store.walletRepository, add, store.runner, useCase)
    private val undoAnswer = UndoAddedBillUseCase(answer, UndoSavedEntryUseCase(store.transactionRepository, delete, updater, store.runner), store.runner, store.recurringRepository, useCase)
    private val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork())

    private val now = at("2026-01-15")

    private fun day(date: String) = LocalDate.parse(date).toEpochDay()
    private fun at(date: String) = LocalDays.start(day(date)) + 10 * 3_600_000L
    private fun dateOf(moment: Long) = LocalDate.ofEpochDay(LocalDays.number(moment)).toString()
    private fun String.amount() = BigDecimal(this)

    @Before
    fun setUp() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("bank", "5000")
        store.addWallet("euros", "5000", "EUR")
        store.wallets.replaceAll { _, wallet -> wallet.copy(openingBalance = wallet.balance) }
    }

    /** 1000 at 12 percent in six payments of 172.55. */
    private fun details(owed: String = "1000", walletId: String? = "bank", payments: Int? = 6, payment: String? = null, nextDue: String = "2026-01-31") = LoanDetails(
        name = "Car", currency = "USD", owed = owed.amount(), nextDueDay = day(nextDue), walletId = walletId,
        terms = (LoanPlanner.terms(owed.amount(), LoanKind.EQUAL_PAYMENTS, "12".amount(), payment?.amount(), payments, 2) as LoanAnswer.Terms).terms
    )

    private suspend fun created(details: LoanDetails = details(), isReceived: Boolean = false) = useCase.create(details, now, isReceived).getOrThrow().loanId

    private suspend fun item(id: String) = checkNotNull(loans.getById(id))
    private suspend fun rule(id: String): RecurringTransaction = store.recurring.getValue(checkNotNull(item(id).loan.recurringId))
    private fun entries(): List<Transaction> = store.transactions.values.filterNot { it.isDeleted }

    /** What wallets hold is what they began with and their transactions, whatever was done. */
    private fun assertBalancesExplained() {
        val changes = entries().changesByWallet()
        for (wallet in store.wallets.values) {
            assertThat(wallet.balance).isEquivalentAccordingToCompareTo(wallet.openingBalance + (changes[wallet.id] ?: BigDecimal.ZERO))
        }
    }

    private suspend fun spent(): BigDecimal =
        ReportAmounts(store.transactionRepository, store.walletRepository, store.currencyRepository).load(0, Long.MAX_VALUE).let { it.sum(it.rows) }

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as? DomainException)?.error

    @Test
    fun `a payment takes all of it from the wallet, and only the interest is spent`() = runTest {
        val id = created()
        useCase.pay(id, PaymentSplit("162.55".amount(), "10.00".amount()), day("2026-01-31"), "bank", at("2026-01-31")).getOrThrow()

        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo("4827.45".amount())
        assertThat(spent()).isEquivalentAccordingToCompareTo("10".amount())
        assertThat(entries().associate { it.categoryId to it.amount.toPlainString() })
            .containsExactly(SystemCategories.LOAN_REPAID, "162.55", DefaultCategories.LOANS, "10.00")
        assertThat(item(id).owed).isEquivalentAccordingToCompareTo("837.45".amount())
        assertThat(dateOf(rule(id).nextDate)).isEqualTo("2026-02-28")
        assertBalancesExplained()
        // At the bank it is one line
        val pair = listOf(item(id)).paymentsInTwo().single()
        assertThat(pair.total).isEquivalentAccordingToCompareTo("172.55".amount())
        assertThat(entries().map { it.id }).containsExactly(pair.transactionId, pair.interestTransactionId)
    }

    @Test
    fun `its recurring transaction asks for the payments to the last cent`() = runTest {
        val id = created()
        val dates = listOf("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30", "2026-05-31", "2026-06-30")
        assertThat(rule(id).asksFirst).isTrue()
        assertThat(rule(id).openDates(until = at("2030-01-01")).map { dateOf(it.value) }).isEqualTo(dates)
        val amounts = dates.mapIndexed { index, date ->
            val amount = rule(id).nextAmount
            assertThat(answer.add(rule(id).id, index, at(date)).getOrThrow()).isTrue()
            // A second tap on the same notification
            assertThat(answer.add(rule(id).id, index, at(date)).getOrThrow()).isFalse()
            amount.toPlainString()
        }
        assertThat(amounts).containsExactly("172.55", "172.55", "172.55", "172.55", "172.55", "172.53").inOrder()
        assertThat(item(id).owed.signum()).isEqualTo(0)
        assertThat(rule(id).hasEnded).isTrue()
        assertThat(spent()).isEquivalentAccordingToCompareTo("35.28".amount())
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo("3964.72".amount())
        assertBalancesExplained()
    }

    @Test
    fun `an answer from a notification can be undone, and says what was paid altogether`() = runTest {
        val id = created()
        var added: Transaction? = null
        answer.add(rule(id).id, 0, at("2026-01-31"), amount = "200".amount()) { added = it }.getOrThrow()
        assertThat(added!!.amount).isEqualTo("200".amount())
        assertThat(item(id).owed).isEquivalentAccordingToCompareTo("810".amount())

        assertThat(undoAnswer(rule(id).id, 0, added!!, at("2026-01-31")).getOrThrow()).isTrue()
        assertThat(entries()).isEmpty()
        assertThat(item(id).payments).isEmpty()
        assertThat(rule(id).nextIndex).isEqualTo(0)
        assertThat(rule(id).nextAmount.toPlainString()).isEqualTo("172.55")
        assertThat(undoAnswer(rule(id).id, 0, added!!, at("2026-01-31")).getOrThrow()).isFalse()
        assertBalancesExplained()
    }

    @Test
    fun `several missed payments wait and are answered one by one`() = runTest {
        val id = created()
        val late = at("2026-04-02")
        assertThat(addDue(late).getOrThrow()).isEqualTo(0)
        // Even a rule that a file has changed adds nothing by itself
        store.recurring.replaceAll { _, rule -> rule.copy(asksFirst = false) }
        assertThat(addDue(late).getOrThrow()).isEqualTo(0)
        store.recurring.replaceAll { _, rule -> rule.copy(asksFirst = true) }
        assertThat(rule(id).openDates(until = late)).hasSize(3)
        answer.add(rule(id).id, 0, late).getOrThrow()
        answer.skip(rule(id).id, 1, late).getOrThrow()
        answer.add(rule(id).id, 2, late).getOrThrow()
        // The one that was left out is still owed, so it ends a month later
        assertThat(item(id).owed).isEquivalentAccordingToCompareTo("673.27".amount())
        assertThat(rule(id).openDates(until = at("2030-01-01")).map { dateOf(it.value) }).containsExactly("2026-04-30", "2026-05-31", "2026-06-30", "2026-07-31").inOrder()
        assertThat(item(id).payments.map { LocalDate.ofEpochDay(checkNotNull(it.dueDay)).toString() }).containsExactly("2026-01-31", "2026-03-31").inOrder()
        assertBalancesExplained()
    }

    @Test
    fun `the money of a new loan is no income`() = runTest {
        val id = created(isReceived = true)
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo("6000".amount())
        assertThat(spent().signum()).isEqualTo(0)
        assertThat(entries().single().categoryId).isEqualTo(SystemCategories.LOAN_RECEIVED)
        assertThat(item(id).loan.receivedTransactionId).isEqualTo(entries().single().id)
        assertBalancesExplained()
    }

    @Test
    fun `an extra payment makes it shorter and leaves the next date`() = runTest {
        val id = created()
        useCase.payExtra(id, "500".amount(), day("2026-01-20"), "bank", at("2026-01-20")).getOrThrow()
        assertThat(item(id).owed).isEquivalentAccordingToCompareTo("500".amount())
        assertThat(spent().signum()).isEqualTo(0)
        val dates = rule(id).openDates(until = at("2030-01-01")).map { dateOf(it.value) }
        assertThat(dates).containsExactly("2026-01-31", "2026-02-28", "2026-03-31").inOrder()
        assertThat(errorOf(useCase.payExtra(id, "500.01".amount(), day("2026-01-20"), "bank", now))).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        useCase.payExtra(id, "500".amount(), day("2026-01-21"), "bank", at("2026-01-21")).getOrThrow()
        assertThat(rule(id).hasEnded).isTrue()
        assertBalancesExplained()
    }

    @Test
    fun `the figure of the bank counts from then on, and moves no money`() = runTest {
        val id = created()
        useCase.correct(id, "1012.34".amount(), day("2026-01-20"), now).getOrThrow()
        assertThat(item(id).owed).isEqualTo("1012.34".amount())
        assertThat(entries()).isEmpty()
        // The last payment takes what is more
        assertThat(LoanStanding.of(item(id), rule(id), 2).plan!!.steps).hasSize(6)
        useCase.correct(id, "0".amount(), day("2026-01-21"), now).getOrThrow()
        assertThat(LoanStanding.of(item(id), rule(id), 2).isPaidOff).isTrue()
        assertThat(rule(id).hasEnded).isTrue()
    }

    @Test
    fun `everything can be undone`() = runTest {
        val creation = useCase.create(details(), now, isReceived = true).getOrThrow()
        val id = creation.loanId
        val steps = listOf<suspend () -> Result<LoanChange>>(
            { useCase.pay(id, PaymentSplit("162.55".amount(), "10".amount()), day("2026-01-31"), "bank", at("2026-01-31")) },
            { useCase.payExtra(id, "100".amount(), day("2026-02-01"), "bank", at("2026-02-01")) },
            { useCase.correct(id, "700".amount(), day("2026-02-02"), at("2026-02-02")) },
            { useCase.edit(id, details(nextDue = "2026-03-05", payment = "150").copy(name = "Red car"), at("2026-02-03")) },
            { useCase.edit(id, details(walletId = null), at("2026-02-03")) },
            { useCase.delete(id, at("2026-02-04")) }
        )
        fun state() = runBlocking {
            listOf(loans.getById(id)?.let { it.copy(loan = it.loan.copy(updatedAt = 0)) }, store.recurring.values.map { it.copy(updatedAt = 0) }, entries().map { it.id }.sorted(), store.balanceOf("bank").stripTrailingZeros())
        }
        for (step in steps) {
            val before = state()
            val change = step().getOrThrow()
            assertThat(state()).isNotEqualTo(before)
            assertBalancesExplained()
            useCase.undo(change, at("2026-02-05")).getOrThrow()
            assertThat(state()).isEqualTo(before)
            assertBalancesExplained()
            // Not twice
            assertThat(errorOf(useCase.undo(change, at("2026-02-05")))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
            if (step !== steps.last()) step().getOrThrow()
        }
        assertThat(errorOf(useCase.undo(creation, now))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        useCase.delete(id, at("2026-02-06")).getOrThrow()
        assertThat(entries()).isEmpty()
        assertThat(store.recurring).isEmpty()
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo("5000".amount())
    }

    @Test
    fun `taking the last payment away asks for its date again`() = runTest {
        val id = created()
        repeat(2) { index -> answer.add(rule(id).id, index, at("2026-02-28")).getOrThrow() }
        val (first, second) = item(id).payments.sortedBy { it.dueDay }
        useCase.removePayment(id, first.id, now).getOrThrow()
        assertThat(rule(id).nextIndex).isEqualTo(2)
        useCase.removePayment(id, second.id, now).getOrThrow()
        assertThat(rule(id).nextIndex).isEqualTo(1)
        assertThat(item(id).owed).isEquivalentAccordingToCompareTo("1000".amount())
        assertThat(entries()).isEmpty()
        assertBalancesExplained()
    }

    @Test
    fun `without a wallet nothing is booked, and the dates go on all the same`() = runTest {
        val id = created(details(walletId = null))
        assertThat(store.recurring).isEmpty()
        useCase.pay(id, PaymentSplit("162.55".amount(), "10".amount()), day("2026-01-31"), null, at("2026-01-31")).getOrThrow()
        assertThat(entries()).isEmpty()
        val standing = LoanStanding.of(item(id), null, 2)
        assertThat(LocalDate.ofEpochDay(standing.next!!.day).toString()).isEqualTo("2026-02-28")
        assertThat(standing.interestPaid).isEquivalentAccordingToCompareTo("10".amount())
        // From now on it is paid from a wallet
        useCase.edit(id, details(owed = "837.45", payments = 5, nextDue = "2026-02-28"), at("2026-02-01")).getOrThrow()
        assertThat(rule(id).openDates(until = at("2030-01-01")).map { dateOf(it.value) })
            .containsExactly("2026-02-28", "2026-03-31", "2026-04-30", "2026-05-31", "2026-06-30").inOrder()
    }

    private suspend fun standing(id: String) = item(id).let { LoanStanding.of(it, it.loan.recurringId?.let(store.recurring::get), 2) }
    private fun dayText(day: Long) = LocalDate.ofEpochDay(day).toString()

    @Test
    fun `the dates go on after the wallet was deleted, and another wallet takes over`() = runTest {
        val id = created()
        store.walletRepository.deleteWallet("bank")
        val dates = (1..3).map {
            useCase.pay(id, PaymentSplit("150".amount(), "10".amount()), day("2026-04-01"), null, at("2026-04-01")).getOrThrow()
            dayText(standing(id).next!!.day)
        }
        assertThat(dates).containsExactly("2026-02-28", "2026-03-31", "2026-04-30").inOrder()
        assertThat(rule(id).nextIndex).isEqualTo(3)
        assertThat(standing(id).plan!!.steps).hasSize(3)
        assertThat(rule(id).openDates(until = at("2030-01-01")).map { dateOf(it.value) }).containsExactly("2026-04-30", "2026-05-31", "2026-06-30").inOrder()

        store.addWallet("new", "1000")
        useCase.edit(id, unchanged(standing(id)).copy(walletId = "new"), at("2026-04-02")).getOrThrow()
        assertThat(answer.add(rule(id).id, 3, at("2026-04-30")).getOrThrow()).isTrue()
        assertThat(store.balanceOf("new").toDouble()).isLessThan(1000.0)
    }

    private fun unchanged(standing: LoanStanding) = standing.loan.run {
        LoanDetails(name, lender, note, currency, standing.owed, borrowed, standing.terms, standing.nextDueDay, walletId)
    }

    @Test
    fun `a form that was open while a payment was answered changes only what the user has changed`() = runTest {
        val id = created()
        val opened = standing(id)
        answer.add(rule(id).id, 0, at("2026-01-31")).getOrThrow()

        useCase.edit(id, unchanged(opened).copy(name = "Red car"), at("2026-01-31"), opened).getOrThrow()
        assertThat(rule(id).description).isEqualTo("Red car")
        assertThat(dayText(standing(id).next!!.day)).isEqualTo("2026-02-28")
        assertThat(standing(id).plan!!.steps).hasSize(5)

        // Eight payments were left when the user counted them, and one of them is done
        val terms = (LoanPlanner.terms("1000".amount(), LoanKind.EQUAL_PAYMENTS, "12".amount(), null, 8, 2) as LoanAnswer.Terms).terms
        useCase.edit(id, unchanged(opened).copy(name = "Red car", terms = terms), at("2026-01-31"), opened).getOrThrow()
        assertThat(item(id).loan.numberOfPayments).isEqualTo(8)
        assertThat(standing(id).terms.paymentsLeft).isEqualTo(7)
        assertThat(dayText(standing(id).next!!.day)).isEqualTo("2026-02-28")

        useCase.edit(id, unchanged(opened).copy(nextDueDay = day("2026-03-05")), at("2026-01-31"), opened).getOrThrow()
        assertThat(rule(id).description).isEqualTo("Red car")
        assertThat(dayText(standing(id).next!!.day)).isEqualTo("2026-03-05")
    }

    @Test
    fun `the next date stays when a loan no longer has a wallet`() = runTest {
        // Left out and then paid, and left out at last
        for (isLastPaid in listOf(true, false)) {
            val id = created()
            answer.skip(rule(id).id, 0, at("2026-03-01")).getOrThrow()
            answer.add(rule(id).id, 1, at("2026-03-01")).getOrThrow()
            if (!isLastPaid) answer.skip(rule(id).id, 2, at("2026-03-31")).getOrThrow()
            val next = standing(id).nextDueDay
            useCase.edit(id, unchanged(standing(id)).copy(walletId = null), at("2026-04-01")).getOrThrow()
            assertThat(item(id).loan.recurringId).isNull()
            assertThat(standing(id).nextDueDay).isEqualTo(next)
            useCase.pay(id, PaymentSplit("100".amount(), "8".amount()), day("2026-04-01"), null, at("2026-04-01")).getOrThrow()
            assertThat(dayText(standing(id).nextDueDay)).isEqualTo(if (isLastPaid) "2026-04-30" else "2026-05-30")
        }
    }

    @Test
    fun `without a wallet an older payment can go without asking for a paid date again`() = runTest {
        val id = created(details(walletId = null))
        repeat(3) { useCase.pay(id, PaymentSplit("100".amount(), "8".amount()), day("2026-04-01"), null, at("2026-04-01")).getOrThrow() }
        useCase.removePayment(id, item(id).payments.minBy { it.dueDay!! }.id, now).getOrThrow()
        assertThat(dayText(standing(id).nextDueDay)).isEqualTo("2026-04-30")
        useCase.removePayment(id, item(id).payments.maxBy { it.dueDay!! }.id, now).getOrThrow()
        assertThat(dayText(standing(id).nextDueDay)).isEqualTo("2026-03-31")
    }

    @Test
    fun `a form for a payment pays only the date it was opened for`() = runTest {
        val id = created()
        val dueDay = standing(id).nextDueDay
        answer.add(rule(id).id, 0, at("2026-01-31")).getOrThrow()
        val split = PaymentSplit("162.55".amount(), "10".amount())
        assertThat(useCase.payDue(id, dueDay, split, day("2026-01-31"), "bank", at("2026-01-31")).getOrThrow()).isNull()
        assertThat(item(id).payments).hasSize(1)
        assertThat(useCase.payDue(id, standing(id).nextDueDay, split, day("2026-01-31"), "bank", at("2026-01-31")).getOrThrow()).isNotNull()
        assertThat(item(id).payments).hasSize(2)
        assertBalancesExplained()
    }

    @Test
    fun `a wallet in another currency can't pay`() = runTest {
        val id = created()
        val split = PaymentSplit("100".amount(), "10".amount())
        assertThat(errorOf(useCase.pay(id, split, day("2026-01-31"), "euros", now))).isEqualTo(DomainError.WALLET_CURRENCY_DIFFERS)
        assertThat(entries()).isEmpty()
        assertThat(rule(id).nextIndex).isEqualTo(0)
    }

    @Test
    fun `its transactions change only with it`() = runTest {
        val id = created()
        answer.add(rule(id).id, 0, at("2026-01-31")).getOrThrow()
        val principal = entries().single { it.categoryId == SystemCategories.LOAN_REPAID }
        assertThat(errorOf(delete(principal))).isEqualTo(DomainError.TRANSACTION_BELONGS_TO_LOAN)
        val interest = entries().single { it.categoryId == DefaultCategories.LOANS }
        // One that went with its wallet is no obstacle for taking the payment back
        delete(interest, fromDebt = true).getOrThrow()
        useCase.removePayment(id, item(id).payments.single().id, now).getOrThrow()
        assertBalancesExplained()
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo("5000".amount())
    }

    @Test
    fun `the average of everyday spending has no interest in it, because the plan has`() = runTest {
        val id = created()
        answer.add(rule(id).id, 0, at("2026-01-31")).getOrThrow()
        val spent = entries().filter { it.categoryId !in SystemCategories.notInReports }
        assertThat(spent).hasSize(1)
        assertThat(spent.withoutThoseOf(listOf(rule(id)), since = at("2026-01-01"))).isEmpty()
    }

    @Test
    fun `more than is owed is not taken`() = runTest {
        val id = created()
        val result = answer.add(rule(id).id, 0, at("2026-01-31"), amount = "1010.01".amount())
        assertThat(errorOf(result)).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        assertThat(rule(id).nextIndex).isEqualTo(0)
        assertThat(answer.add(rule(id).id, 0, at("2026-01-31"), amount = "1010".amount()).getOrThrow()).isTrue()
        assertThat(rule(id).hasEnded).isTrue()
    }


    @Test
    fun `x a left out date and no wallet any more keep the end of the month`() = runTest {
        val id = created()
        answer.skip(rule(id).id, 0, at("2026-01-31")).getOrThrow()
        useCase.edit(id, details(walletId = null, nextDue = "2026-02-28"), at("2026-02-02")).getOrThrow()
        fun next(i: com.youssefsolh.personalwallet.domain.model.LoanWithPayments) = LocalDate.ofEpochDay(LoanStanding.of(i, null, 2).nextDueDay).toString()
        assertThat(next(item(id))).isEqualTo("2026-02-28")
        useCase.pay(id, PaymentSplit("162.55".amount(), "10".amount()), day("2026-02-28"), null, at("2026-02-28")).getOrThrow()
        assertThat(next(item(id))).isEqualTo("2026-03-31")
    }

    @Test
    fun `x loans at random`() = runBlocking<Unit> {
        store.addCurrency("JPY", "150")
        store.addCurrency("KWD", "0.3")
        store.currencies["JPY"] = store.currencies.getValue("JPY").copy(decimals = 0)
        store.currencies["KWD"] = store.currencies.getValue("KWD").copy(decimals = 3)
        store.addWallet("JPY", "9000000", "JPY")
        store.addWallet("KWD", "90000", "KWD")
        store.wallets.replaceAll { _, wallet -> if (wallet.id in listOf("JPY", "KWD")) wallet.copy(openingBalance = wallet.balance) else wallet }
        val zoneBefore = java.util.TimeZone.getDefault()
        val problems = linkedSetOf<String>()
        try {
            for (seed in 1..400) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(listOf("Asia/Beirut", "America/Santiago", "Pacific/Auckland", "UTC", "Africa/Cairo")[seed % 5]))
                val random = kotlin.random.Random(seed)
                val (code, decimals) = listOf("USD" to 2, "JPY" to 0, "KWD" to 3)[seed % 3]
                val wallet = if (code == "USD") "bank" else code
                val owed = BigDecimal(random.nextInt(1000, 500_000)).movePointLeft(decimals)
                val kind = LoanKind.entries.random(random)
                val answerTerms = LoanPlanner.terms(owed, kind, if (kind == LoanKind.NO_INTEREST) null else BigDecimal(random.nextInt(0, 40)), null, random.nextInt(2, 30), decimals)
                val terms = (answerTerms as? LoanAnswer.Terms)?.terms ?: continue
                val first = day("2026-01-01") + random.nextInt(0, 95)
                var clock = LocalDays.start(first - 5) + 36_000_000L
                val log = mutableListOf("seed $seed $code $owed $terms ${LocalDate.ofEpochDay(first)}")
                val id = useCase.create(LoanDetails("L", currency = code, owed = owed, terms = terms, nextDueDay = first, walletId = wallet.takeIf { random.nextInt(4) > 0 }), clock).getOrThrow().loanId
                suspend fun ruleOrNull() = item(id).loan.recurringId?.let { store.recurring[it] }
                suspend fun standing() = LoanStanding.of(item(id), ruleOrNull(), decimals)
                suspend fun picture() = listOf(item(id).owed.stripTrailingZeros().toPlainString(), standing().nextDueDay, item(id).payments.map { it.id }.toSet(), item(id).loan.copy(updatedAt = 0), store.balanceOf(wallet).stripTrailingZeros().toPlainString(), ruleOrNull()?.let { listOf(it.nextIndex, it.amount.stripTrailingZeros(), it.endDate) })
                repeat(25) {
                    clock += random.nextInt(1, 20) * 86_400_000L
                    val before = picture()
                    val next = standing().next
                    val what = random.nextInt(9)
                    val payFrom = wallet.takeIf { random.nextBoolean() }
                    log += "$what"
                    var change: Result<LoanChange?>? = null
                    when (what) {
                        0, 1 -> if (next != null) change = useCase.payDue(id, standing().nextDueDay, PaymentSplit(next.principal, next.interest), LocalDays.number(clock), payFrom, clock)
                        2 -> if (next != null) change = useCase.payExtra(id, item(id).owed.min(BigDecimal(random.nextInt(1, 500)).movePointLeft(decimals)), LocalDays.number(clock), payFrom, clock)
                        3 -> change = useCase.correct(id, BigDecimal(random.nextInt(0, 500_000)).movePointLeft(decimals), LocalDays.number(clock), clock)
                        4 -> item(id).payments.randomOrNull(random)?.let { change = useCase.removePayment(id, it.id, clock) }
                        5, 6 -> {
                            val s = standing()
                            change = useCase.edit(id, LoanDetails("L$it", currency = code, owed = s.owed, terms = s.terms, nextDueDay = s.nextDueDay, walletId = wallet.takeIf { random.nextBoolean() }), clock)
                            if (standing().nextDueDay != s.nextDueDay) problems += "edit moved the date: $log"
                        }
                        7 -> ruleOrNull()?.takeIf { !it.hasEnded }?.let { r ->
                            var added: Transaction? = null
                            val index = r.nextIndex
                            val done = answer.add(r.id, index, clock) { t -> added = t }
                            if (done.isFailure) problems += "answer failed ${done.exceptionOrNull()}: $log"
                            if (done.getOrDefault(false) && random.nextBoolean()) {
                                if (undoAnswer(r.id, index, added!!, clock).getOrThrow().not()) problems += "no undo: $log"
                                if (picture() != before) problems += "undo of answer: $log\n$before\n${picture()}"
                            }
                        }
                        8 -> ruleOrNull()?.takeIf { !it.hasEnded }?.let { r ->
                            answer.skip(r.id, r.nextIndex, clock).getOrThrow()
                            if (random.nextBoolean()) { answer.undoSkip(r.id, r.nextIndex, clock).getOrThrow(); if (picture() != before) problems += "undo of skip: $log" }
                        }
                    }
                    change?.let { c ->
                        if (c.isFailure) problems += "failed ${c.exceptionOrNull()}: $log"
                        val done = c.getOrNull()
                        if (done != null && random.nextInt(3) == 0) {
                            val undone = useCase.undo(done, clock)
                            log += "u"
                            if (undone.isFailure) problems += "undo failed ${undone.exceptionOrNull()}: $log"
                            else if (picture() != before) problems += "undo differs: $log\n$before\n${picture()}"
                        }
                    }
                    val s = standing()
                    val r = ruleOrNull()
                    if (s.nextDueDay in item(id).payments.mapNotNull { p -> p.dueDay } && !s.isPaidOff) problems += "paid date asked again: $log"
                    if (r != null) {
                        if (LocalDays.number(r.nextDate) != s.nextDueDay) problems += "rule date: $log"
                        if (s.isPaidOff != r.hasEnded) problems += "ended ${s.isPaidOff} ${r.hasEnded}: $log"
                        if (!s.isPaidOff && r.amount.compareTo(s.next!!.total) != 0) problems += "rule amount: $log"
                    }
                    assertBalancesExplained()
                }
                useCase.delete(id, clock).getOrThrow()
                assertBalancesExplained()
            }
        } finally {
            java.util.TimeZone.setDefault(zoneBefore)
        }
        val groups = problems.groupBy { it.substringBefore(':').take(60) }.map { (k, v) -> "$k x${v.size}: ${v.minBy { it.length }.take(1500)}" }
        if (groups.isNotEmpty()) throw AssertionError("expected none\n" + groups.joinToString("\n") { "e: " + it.replace("\n", " ## ") })
    }

}
