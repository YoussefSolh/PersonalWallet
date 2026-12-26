package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal

class InstalmentsUseCaseTest {

    @get:Rule
    val time = FixedTime()

    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val add = AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val instalments = InstalmentsUseCase(store.recurringRepository, store.transactionRepository, add, delete, store.runner)
    private val addDue = AddDueTransactionsUseCase(store.recurringRepository, store.walletRepository, add, store.runner, FakeDailyWork())
    private val save = SaveRecurringTransactionUseCase(store.recurringRepository, store.runner, updater)
    private val observe = ObserveCardUseCase(
        store.walletRepository, store.transactionRepository, store.recurringRepository,
        mockk { coEvery { getAllCategoriesIncludingDeleted() } returns flowOf(emptyList()) }
    )

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("card", "0")
        store.wallets["card"] = store.wallets.getValue("card").copy(kind = WalletKind.CARD, creditLimit = BigDecimal("1000"), statementDay = 5, dueDay = 20)
    }

    private fun purchase(price: String, on: String) = Transaction(
        id = "tv", amount = BigDecimal(price), type = TransactionType.EXPENSE, description = "TV", categoryId = "home", fromWalletId = "card",
        toWalletId = null, timestamp = time.at(on)
    )

    private suspend fun buy(price: String, months: Int, on: String, now: String = on) =
        instalments.buy(purchase(price, on), months, decimals = 2, now = time.at(now)).getOrThrow()

    private val rule: RecurringTransaction get() = store.recurring.values.single()
    private val booked get() = store.transactions.values.filter { !it.isDeleted }.sortedBy { it.timestamp }.map { it.amount.toPlainString() }
    private suspend fun available(now: String) = observe("card") { time.at(now) }.first()!!.available!!.toPlainString()

    private fun Result<*>.error() = (exceptionOrNull() as? DomainException)?.error

    @Test
    fun `the first one is booked at once, the others in their months, and together they are the price`() = runTest {
        buy("100.00", 3, on = "2026-01-31T10:00")
        assertThat(booked).containsExactly("33.33")
        assertThat(store.transactions).containsKey("tv")
        assertThat(rule.nextDate).isEqualTo(time.at("2026-02-28T10:00"))
        // The bank holds back the whole price
        assertThat(available("2026-01-31T12:00")).isEqualTo("900.00")

        addDue(time.at("2026-02-28T09:00")).getOrThrow()
        assertThat(booked).containsExactly("33.33", "33.33")
        addDue(time.at("2026-05-01T09:00")).getOrThrow()
        assertThat(booked).containsExactly("33.33", "33.33", "33.34").inOrder()
        assertThat(rule.hasEnded).isTrue()
        assertThat(store.balanceOf("card")).isEqualTo(BigDecimal("-100.00"))
        assertThat(available("2026-05-01T12:00")).isEqualTo("900.00")
    }

    @Test
    fun `a purchase of some months ago has its instalments up to today`() = runTest {
        val saved = buy("60", 6, on = "2026-01-15T18:00", now = "2026-03-15T09:00")
        assertThat(saved.booked).hasSize(3)
        assertThat(rule.nextIndex).isEqualTo(3)
        assertThat(addDue(time.at("2026-03-15T20:00")).getOrThrow()).isEqualTo(0)
    }

    @Test
    fun `one that is dated in the future is written down like any other expense`() = runTest {
        buy("60", 6, on = "2026-04-01T10:00", now = "2026-03-15T09:00")
        assertThat(booked).hasSize(1)
        assertThat(rule.nextDate).isEqualTo(time.at("2026-05-01T10:00"))
    }

    @Test
    fun `it can be undone until it has gone on`() = runTest {
        val saved = buy("60", 6, on = "2026-01-15T18:00", now = "2026-03-15T09:00")
        instalments.undoBuy(saved).getOrThrow()
        assertThat(store.recurring).isEmpty()
        assertThat(booked).isEmpty()
        assertThat(store.balanceOf("card").signum()).isEqualTo(0)

        val again = buy("60", 6, on = "2026-03-15T09:00")
        addDue(time.at("2026-04-15T09:00")).getOrThrow()
        assertThat(instalments.undoBuy(again).error()).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertThat(booked).hasSize(2)
    }

    @Test
    fun `nothing is written down when a part of it fails`() = runTest {
        store.failWalletUpdateAfter = 2
        assertThat(instalments.buy(purchase("60", "2026-01-15"), 6, 2, time.at("2026-03-15")).isFailure).isTrue()
        assertThat(store.transactions).isEmpty()
        assertThat(store.recurring).isEmpty()
        assertThat(store.balanceOf("card").signum()).isEqualTo(0)
    }

    @Test
    fun `the rest can be paid at once, and that can be undone`() = runTest {
        buy("100.00", 3, on = "2026-01-10T10:00")
        val paid = instalments.payOff(rule.id, time.at("2026-01-20T10:00")).getOrThrow()!!
        assertThat(paid.transaction.amount).isEqualTo(BigDecimal("66.67"))
        assertThat(store.balanceOf("card")).isEqualTo(BigDecimal("-100.00"))
        assertThat(rule.hasEnded).isTrue()
        assertThat(available("2026-01-20T12:00")).isEqualTo("900.00")
        assertThat(addDue(time.at("2026-05-20T10:00")).getOrThrow()).isEqualTo(0)
        // A second tap finds nothing left
        assertThat(instalments.payOff(rule.id, time.at("2026-01-20T10:00")).getOrThrow()).isNull()

        instalments.undoPayOff(paid, time.at("2026-01-20T10:01")).getOrThrow()
        assertThat(booked).containsExactly("33.33")
        assertThat(rule.nextIndex).isEqualTo(1)
        assertThat(instalments.undoPayOff(paid, time.at("2026-01-20T10:02")).error()).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertThat(booked).containsExactly("33.33")
    }

    @Test
    fun `it costs the same wherever somebody is when an instalment comes`() = runTest {
        time.moveTo("Asia/Beirut")
        // In New York that is still the day before, and so is its last instalment, on 28 February
        val home = time.at("2025-12-31T01:00")
        instalments.buy(purchase("100.00", "2025-12-31T01:00"), 3, decimals = 2, now = home).getOrThrow()
        time.moveTo("America/New_York")
        assertThat(rule.times).isEqualTo(3)
        assertThat(rule.amountToCome!!.toPlainString()).isEqualTo("66.67")
        addDue(time.at("2026-02-01T10:00")).getOrThrow()
        assertThat(booked).containsExactly("33.33", "33.33")
        time.moveTo("Asia/Beirut")
        addDue(time.at("2026-03-05T10:00")).getOrThrow()
        assertThat(booked).containsExactly("33.33", "33.33", "33.34")
        assertThat(store.balanceOf("card")).isEqualTo(BigDecimal("-100.00"))
    }

    @Test
    fun `after a pause on a journey nothing of the price is missing`() = runTest {
        time.moveTo("Asia/Beirut")
        instalments.buy(purchase("100.00", "2025-12-31T01:00"), 3, decimals = 2, now = time.at("2025-12-31T01:00")).getOrThrow()
        for (zone in listOf("America/New_York", "Pacific/Kiritimati")) {
            time.moveTo(zone)
            assertThat(rule.runsNumberOfTimes).isTrue()
            assertThat(rule.times).isEqualTo(3)
            assertThat(rule.copy(nextIndex = 2).openDates(until = time.at("2026-04-15"))).hasSize(1)
            assertThat(rule.copy(nextIndex = 3).hasEnded).isTrue()
        }
    }

    @Test
    fun `a tag of the purchase is on every instalment and on the rest`() = runTest {
        fun tags() = store.transactions.values.sortedBy { it.timestamp }.map { it.tags }
        val tagged = purchase("100.00", on = "2026-01-10T10:00").copy(tags = listOf("Holiday"))
        instalments.buy(tagged, 5, decimals = 2, now = time.at("2026-02-12T10:00")).getOrThrow()
        assertThat(tags()).containsExactly(listOf("Holiday"), listOf("Holiday"))

        addDue(time.at("2026-03-10T10:00")).getOrThrow()
        assertThat(tags()).hasSize(3)
        assertThat(tags().last()).containsExactly("Holiday")

        // What the user changes on the last one goes on
        val last = store.transactions.values.maxBy { it.timestamp }
        store.transactions[last.id] = last.copy(tags = listOf("Home"))
        instalments.payOff(rule.id, time.at("2026-03-20T10:00")).getOrThrow()
        assertThat(tags().last()).containsExactly("Home")
    }

    @Test
    fun `an ordinary recurring expense can't be paid off`() = runTest {
        buy("100.00", 3, on = "2026-01-10T10:00")
        store.recurring[rule.id] = rule.copy(instalmentTotal = null)
        assertThat(instalments.payOff(rule.id, time.at("2026-01-20T10:00")).getOrThrow()).isNull()
        assertThat(booked).hasSize(1)
    }

    @Test
    fun `after a pause the rest still adds up to the price`() = runTest {
        // From the 31st on there is no way to count back over February, so the count starts anew
        for (start in listOf("2026-01-31T10:00", "2026-01-10T10:00")) {
            store.recurring.clear()
            store.transactions.clear()
            buy("100.00", 7, on = start)
            store.recurring[rule.id] = rule.copy(isPaused = true)
            val form = rule.copy(isPaused = false, endDate = null, startDate = rule.nextDate)
            save.update(form, keepSchedule = true, now = time.at("2026-03-20T10:00"), times = 7, isDateKept = true).getOrThrow()
            assertThat(rule.amountToCome!!.toPlainString()).isEqualTo("85.72")
            addDue(time.at("2027-01-20T10:00")).getOrThrow()
            assertThat(booked).hasSize(7)
            assertThat(booked.map(::BigDecimal).reduce(BigDecimal::add)).isEqualTo(BigDecimal("100.00"))
            store.wallets["card"] = store.wallets.getValue("card").copy(balance = BigDecimal.ZERO)
        }
    }
}
