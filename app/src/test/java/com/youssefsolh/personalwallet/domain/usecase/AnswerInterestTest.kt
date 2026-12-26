package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.InterestTerms
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.RoomWallet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** Nobody is asked for interest that is in the account already. On a real database. */
@RunWith(RobolectricTestRunner::class)
class AnswerInterestTest {

    private val room = RoomWallet()
    private val observe = ObserveInterestUseCase(room.wallets, room.transactions)
    private val answer = AnswerInterestUseCase(room.wallets, room.runner)
    private val edit = EditWalletUseCase(room.wallets, room.transactions, room.add, room.runner)
    private val now = System.currentTimeMillis()

    @Before
    fun setUp() = runBlocking {
        room.setUp()
        room.wallets.insertWallet(
            Wallet(
                id = "savings", name = "Savings", balance = BigDecimal("1000.00"), openingBalance = BigDecimal("1000.00"), createdAt = now - 800 * DAY,
                accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("5"), interestEvery = InterestPeriod.YEAR, interestDay = 31, interestMonth = 12
            )
        )
    }

    @After
    fun tearDown() = room.close()

    private suspend fun waiting(at: Long = now) = observe("savings") { at }.first()?.outlook?.toEnter
    private suspend fun savings() = room.wallets.getWalletById("savings")!!

    private suspend fun say(rate: String?) = edit(
        "savings", "Savings", null, "USD",
        use = WalletUse.Account(AccountTerms(AccountType.SAVINGS_ACCOUNT, rate?.let { InterestTerms(BigDecimal(it), InterestPeriod.YEAR, 31, 12) }))
    ).getOrThrow()

    private fun income(category: String) = Transaction(
        id = "i", amount = BigDecimal("48.00"), type = TransactionType.INCOME, description = "Interest", categoryId = category, fromWalletId = null,
        toWalletId = "savings", timestamp = now
    )

    @Test
    fun `an old account that has just got a rate is not asked for what came before`() = runBlocking<Unit> {
        room.add(income("income_investment")).getOrThrow()
        say(null)
        say("5")
        assertThat(waiting()).isNull()
        assertThat(savings().interestSettledUntil).isEqualTo(LocalDays.number(now) - 1)
        // The next time it is
        assertThat(waiting(at = now + 370 * DAY)).isNotNull()
        // Another rate is no reason to begin anew
        say("4")
        assertThat(savings().interestSettledUntil).isEqualTo(LocalDays.number(now) - 1)
    }

    @Test
    fun `a new account with a rate is watched from its first day`() = runBlocking<Unit> {
        CreateWalletUseCase(room.wallets)(
            "New", BigDecimal("10"), "USD",
            account = AccountTerms(AccountType.SAVINGS_ACCOUNT, InterestTerms(BigDecimal("5"), InterestPeriod.MONTH, 31, 12))
        )
        assertThat(room.wallets.getAllWallets().first().single { it.name == "New" }.interestSettledUntil).isEqualTo(LocalDays.number(now) - 1)
    }

    @Test
    fun `the form settles it, whatever the category, and undoing asks again`() = runBlocking<Unit> {
        val due = waiting()!!
        val answered = AnsweredInterest.of(savings(), due.day)
        room.add(income("income_other"), answers = answered).getOrThrow()
        assertThat(waiting()).isNull()
        room.assertBalances("savings" to "1048.00")
        room.undoSaved(SavedEntry(room.stored("i"), answered = answered)).getOrThrow()
        assertThat(waiting()).isEqualTo(due)
        room.assertBalances("savings" to "1000.00")
    }

    @Test
    fun `it can be said that it is there, which books nothing and can be undone`() = runBlocking<Unit> {
        val due = waiting()!!
        val answered = answer(savings(), due.day).getOrThrow()
        assertThat(waiting()).isNull()
        assertThat(room.transactions.getAllTransactions().first()).isEmpty()
        answer.undo(answered).getOrThrow()
        assertThat(waiting()).isEqualTo(due)
        // A later answer stays
        answer(savings(), due.day).getOrThrow()
        answer(savings(), due.day + 365).getOrThrow()
        answer.undo(answered).getOrThrow()
        assertThat(savings().interestSettledUntil).isEqualTo(due.day + 365)
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
