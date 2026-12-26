package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.DailyWorkTimes
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class AnswerBillUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val addTransaction = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val answer = AnswerBillUseCase(store.recurringRepository, store.walletRepository, addTransaction, store.runner)
    private val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, addTransaction, store.runner, FakeDailyWork())

    private val now get() = time.at("2026-03-15T09:00")

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("bank", "1000.00")
        store.recurring["power"] = RecurringTransaction(
            id = "power", amount = BigDecimal("80.00"), type = TransactionType.EXPENSE, description = "Power",
            categoryId = "utilities", fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.MONTHLY,
            startDate = time.at("2026-03-10T18:00"), asksFirst = true
        )
    }

    private val rule get() = store.recurring.getValue("power")

    @Test
    fun `a bill is not added by itself`() = runTest {
        assertThat(addDue(now).getOrThrow()).isEqualTo(0)
        assertThat(store.transactions).isEmpty()
        assertThat(rule.isWaiting(now, from = null, work = DailyWorkTimes())).isTrue()
    }

    @Test
    fun `it is added on the day it was due, with the usual amount`() = runTest {
        assertThat(answer.add("power", index = 0, now = now).getOrThrow()).isTrue()

        val added = store.transactions.values.single()
        assertThat(added.timestamp).isEqualTo(time.at("2026-03-10T18:00"))
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo(BigDecimal("920"))
        assertThat(rule.nextDate).isEqualTo(time.at("2026-04-10T18:00"))
        assertThat(rule.isWaiting(now, from = null, work = DailyWorkTimes())).isFalse()
    }

    @Test
    fun `another amount and another day count for this time only`() = runTest {
        val paid = time.at("2026-03-12T12:00")
        answer.add("power", index = 0, now = now, amount = BigDecimal("93.45"), date = paid).getOrThrow()

        val added = store.transactions.values.single()
        assertThat(added.amount).isEqualTo(BigDecimal("93.45"))
        assertThat(added.timestamp).isEqualTo(paid)
        assertThat(rule.amount).isEqualTo(BigDecimal("80.00"))
        assertThat(store.balanceOf("bank")).isEquivalentAccordingToCompareTo(BigDecimal("906.55"))
    }

    @Test
    fun `one that is paid before its day counts from today`() = runTest {
        val early = time.at("2026-03-08T09:00")
        answer.add("power", index = 0, now = early).getOrThrow()
        assertThat(store.transactions.values.single().timestamp).isEqualTo(early)
    }

    @Test
    fun `answering twice adds once`() = runTest {
        assertThat(answer.add("power", index = 0, now = now).getOrThrow()).isTrue()
        assertThat(answer.add("power", index = 0, now = now).getOrThrow()).isFalse()
        assertThat(answer.skip("power", index = 0, now = now).getOrThrow()).isFalse()
        assertThat(store.transactions).hasSize(1)
        assertThat(rule.nextIndex).isEqualTo(1)
    }

    @Test
    fun `skipping leaves out this date and goes on with the next`() = runTest {
        assertThat(answer.skip("power", index = 0, now = now).getOrThrow()).isTrue()
        assertThat(store.transactions).isEmpty()
        assertThat(rule.nextDate).isEqualTo(time.at("2026-04-10T18:00"))

        assertThat(answer.undoSkip("power", index = 0, now = now).getOrThrow()).isTrue()
        assertThat(rule.isWaiting(now, from = null, work = DailyWorkTimes())).isTrue()
    }

    @Test
    fun `a skipped date does not come back once the next one was answered`() = runTest {
        answer.skip("power", index = 0, now = now).getOrThrow()
        answer.add("power", index = 1, now = now).getOrThrow()
        assertThat(answer.undoSkip("power", index = 0, now = now).getOrThrow()).isFalse()
        assertThat(rule.nextIndex).isEqualTo(2)
    }

    @Test
    fun `nothing happens to a bill that was deleted, paused or has ended meanwhile`() = runTest {
        store.recurring["power"] = rule.copy(isPaused = true)
        assertThat(answer.add("power", index = 0, now = now).getOrThrow()).isFalse()
        store.recurring["power"] = rule.copy(isPaused = false, endDate = time.at("2026-03-01"))
        assertThat(answer.add("power", index = 0, now = now).getOrThrow()).isFalse()
        store.recurring.clear()
        assertThat(answer.add("power", index = 0, now = now).getOrThrow()).isFalse()
        assertThat(store.transactions).isEmpty()
    }

    @Test
    fun `without its wallet it stays due and says why`() = runTest {
        store.walletRepository.deleteWallet("bank")
        val failure = answer.add("power", index = 0, now = now).exceptionOrNull()
        assertThat((failure as DomainException).error).isEqualTo(DomainError.WALLET_NOT_FOUND)
        assertThat(rule.nextIndex).isEqualTo(0)
    }

    @Test
    fun `when adding fails the bill is still due`() = runTest {
        store.failNextWalletUpdate = true
        assertThat(answer.add("power", index = 0, now = now).isFailure).isTrue()
        assertThat(store.transactions).isEmpty()
        assertThat(rule.nextIndex).isEqualTo(0)
    }
}
