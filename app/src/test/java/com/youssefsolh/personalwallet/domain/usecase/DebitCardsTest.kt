package com.youssefsolh.personalwallet.domain.usecase

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.AccountTerms
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.CardTerms
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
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
    private val delete = DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner)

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
}
