package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.testutil.FakeDailyWork
import com.youssefsolh.personalwallet.testutil.FakePeriodSettings
import com.youssefsolh.personalwallet.testutil.RoomWallet
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A debit card has no money of its own, whatever happens to it. On a real database. */
@RunWith(RobolectricTestRunner::class)
class DebitCardsTest {

    private val room = RoomWallet()
    private val cards = DebitCardsUseCase(room.debitCards, room.wallets, room.runner)
    private val ofAccount = ObserveAccountCardsUseCase(cards, room.transactions, GetPeriodsUseCase(FakePeriodSettings()))
    private val edit = EditWalletUseCase(room.wallets, room.transactions, room.add, room.runner)
    private val delete = DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)

    @Before
    fun setUp() = runBlocking { room.setUp() }

    @After
    fun tearDown() = room.close()

    private suspend fun visa() = cards.add("bank", "Visa", 202811).getOrThrow()

    private fun lunch(id: String, card: String?, amount: String = "12.50", from: String = "bank") = Transaction(
        id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = "Lunch", categoryId = "expense_food",
        fromWalletId = from, toWalletId = null, debitCardId = card
    )

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

    @Test
    fun `what is paid with a card leaves its account and nothing else`() = runBlocking<Unit> {
        val card = visa()
        room.add(lunch("lunch", card.id)).getOrThrow()
        room.assertBalances("cash" to "100.00", "bank" to "987.50")
        assertThat(room.stored("lunch").debitCardId).isEqualTo(card.id)
        assertThat(ofAccount("bank").first().single().spent).isEqualTo(BigDecimal("12.50"))
        assertThat(ofAccount("cash").first()).isEmpty()
        assertThat(room.transactions.search(TransactionFilter(debitCardId = card.id)).first().map { it.id }).containsExactly("lunch")
    }

    @Test
    fun `cash that is taken out is moved, and only the fee is spent`() = runBlocking<Unit> {
        val card = visa()
        val taken = Transaction(
            id = "cash", amount = BigDecimal("50.00"), type = TransactionType.TRANSFER, description = "", categoryId = SystemCategories.TRANSFER,
            fromWalletId = "bank", toWalletId = "cash", debitCardId = card.id
        )
        room.add(taken, fee = BigDecimal("2.00")).getOrThrow()
        room.assertBalances("cash" to "150.00", "bank" to "948.00")
        assertThat(room.transactions.findFeeOf("cash")!!.debitCardId).isEqualTo(card.id)
        assertThat(ofAccount("bank").first().single().spent).isEqualTo(BigDecimal("2.00"))

        // It was taken from the counter after all
        room.update(room.stored("cash"), room.stored("cash").copy(debitCardId = null), fee = BigDecimal("2.00")).getOrThrow()
        assertThat(room.transactions.findFeeOf("cash")!!.debitCardId).isNull()
    }

    @Test
    fun `an entry that moves to another wallet leaves the card behind`() = runBlocking<Unit> {
        val card = visa()
        room.add(lunch("lunch", card.id)).getOrThrow()
        room.update(room.stored("lunch"), room.stored("lunch").copy(amount = BigDecimal("10.00"))).getOrThrow()
        assertThat(room.stored("lunch").debitCardId).isEqualTo(card.id)
        room.update(room.stored("lunch"), room.stored("lunch").copy(fromWalletId = "cash")).getOrThrow()
        assertThat(room.stored("lunch").debitCardId).isNull()
        room.assertBalances("cash" to "90.00", "bank" to "1000.00")
    }

    @Test
    fun `deleting a card changes no transaction, and it can come back`() = runBlocking<Unit> {
        val card = visa()
        room.add(lunch("lunch", card.id)).getOrThrow()
        cards.delete(card.id).getOrThrow()
        assertThat(cards.observe().first()).isEmpty()
        assertThat(cards.find(card.id)).isNull()
        assertThat(errorOf(cards.edit(card.id, "Other", null, isActive = true))).isEqualTo(DomainError.DEBIT_CARD_NOT_FOUND)
        room.assertBalances("cash" to "100.00", "bank" to "987.50")
        assertThat(room.debitCards.getEvenIfDeleted(room.stored("lunch").debitCardId!!)!!.name).isEqualTo("Visa")

        cards.putBack(card.id).getOrThrow()
        assertThat(cards.observe().first().map { it.name }).containsExactly("Visa")
    }

    @Test
    fun `a card goes with its account, and does not come back without it`() = runBlocking<Unit> {
        val card = visa()
        delete("bank").getOrThrow()
        assertThat(cards.observe().first()).isEmpty()
        assertThat(errorOf(cards.putBack(card.id))).isEqualTo(DomainError.WALLET_NOT_FOUND)
    }

    @Test
    fun `only an account can have debit cards`() = runBlocking<Unit> {
        fun terms(type: AccountType) = WalletUse.Account(AccountTerms(type))
        edit("cash", "Cash", null, "USD", use = terms(AccountType.CASH)).getOrThrow()
        assertThat(errorOf(cards.add("cash", "Visa", null))).isEqualTo(DomainError.WALLET_NOT_FOUND)
        assertThat(errorOf(cards.add("gone", "Visa", null))).isEqualTo(DomainError.WALLET_NOT_FOUND)

        // It waits while its account is something else
        visa()
        edit("bank", "Bank", null, "USD", use = WalletUse.Card(CardTerms())).getOrThrow()
        assertThat(cards.observe().first()).isEmpty()
        edit("bank", "Bank", null, "USD", use = WalletUse.Everyday).getOrThrow()
        assertThat(cards.observe().first()).hasSize(1)
    }

    @Test
    fun `one card can pay from two accounts`() = runBlocking<Unit> {
        room.addWallet("euros", "200.00", "EUR")
        visa()
        cards.add("euros", "Visa", null).getOrThrow()
        assertThat(cards.observe().first().map { it.walletId to it.name }).containsExactly("bank" to "Visa", "euros" to "Visa")
    }

    // A recurring transaction with a card. There is nobody to look at it when its day comes

    private val now = 1_773_570_600_000L
    private val due = AddDueTransactionsUseCase(room.recurring, room.wallets, room.add, room.runner, FakeDailyWork())
    private val answer = AnswerBillUseCase(room.recurring, room.wallets, room.add, room.runner)

    private suspend fun phoneBill(card: String?, asksFirst: Boolean = false) = room.recurring.insert(
        RecurringTransaction(
            id = "phone", amount = BigDecimal("10.00"), type = TransactionType.EXPENSE, description = "Phone", categoryId = "expense_bills",
            fromWalletId = "bank", toWalletId = null, frequency = RecurrenceFrequency.DAILY, startDate = now, asksFirst = asksFirst, debitCardId = card
        )
    )

    /** The cards of what was added on the days so far, the first day first. */
    private suspend fun cardsAfter(days: Int): List<String?> {
        due(now + days * DAY).getOrThrow()
        return room.transactions.getAllTransactions().first().sortedBy { it.timestamp }.map { it.debitCardId }
    }

    @Test
    fun `what recurs is paid with its card, as long as somebody can pay with that`() = runBlocking<Unit> {
        val card = visa()
        phoneBill(card.id)
        assertThat(cardsAfter(days = 0)).containsExactly(card.id)

        cards.delete(card.id).getOrThrow()
        assertThat(cardsAfter(days = 1)).containsExactly(card.id, null).inOrder()
        cards.putBack(card.id).getOrThrow()
        assertThat(cardsAfter(days = 2)).containsExactly(card.id, null, card.id).inOrder()

        cards.edit(card.id, "Visa", null, isActive = false).getOrThrow()
        assertThat(cardsAfter(days = 3).last()).isNull()
        cards.edit(card.id, "Visa", null, isActive = true).getOrThrow()
        // Its account is a credit card for a while
        edit("bank", "Bank", null, "USD", use = WalletUse.Card(CardTerms())).getOrThrow()
        assertThat(cardsAfter(days = 4).last()).isNull()
        // Whatever happens to the card, the money leaves the account
        room.assertBalances("cash" to "100.00", "bank" to "950.00")
    }

    @Test
    fun `the card of another account is not taken`() = runBlocking<Unit> {
        room.addWallet("other", "50.00", "USD")
        phoneBill(cards.add("other", "Visa", null).getOrThrow().id)
        assertThat(cardsAfter(days = 0)).containsExactly(null)
        room.assertBalances("cash" to "100.00", "bank" to "990.00", "other" to "50.00")
    }

    @Test
    fun `a bill that asks first is paid with its card too`() = runBlocking<Unit> {
        val card = visa()
        phoneBill(card.id, asksFirst = true)
        assertThat(answer.add("phone", index = 0, now = now).getOrThrow()).isTrue()
        cards.delete(card.id).getOrThrow()
        assertThat(answer.add("phone", index = 1, now = now + DAY).getOrThrow()).isTrue()
        assertThat(cardsAfter(days = 1)).containsExactly(card.id, null).inOrder()
    }

    @Test
    fun `a deleted card is kept as long as something recurring names it`() = runBlocking<Unit> {
        val card = visa()
        phoneBill(card.id)
        cards.delete(card.id).getOrThrow()
        val later = System.currentTimeMillis() + 400 * DAY
        room.database.debitCardDao().deleteForGood(later)
        assertThat(room.debitCards.getEvenIfDeleted(card.id)).isNotNull()
        room.recurring.delete("phone")
        room.database.debitCardDao().deleteForGood(later)
        assertThat(room.debitCards.getEvenIfDeleted(card.id)).isNull()
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
