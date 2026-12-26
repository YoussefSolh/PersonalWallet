package com.youssefsolh.personalwallet.domain.review

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.InterestPeriod
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.sentence.SentenceReader
import com.youssefsolh.personalwallet.domain.usecase.ObserveInterestUseCase
import com.youssefsolh.personalwallet.domain.util.CardBills
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.entry.SentenceWording
import com.youssefsolh.personalwallet.presentation.entry.filledWith
import com.youssefsolh.personalwallet.presentation.entry.readSentence
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.withLastWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet
import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountsReviewTest {
    private fun moment(date: String) = LocalDate.parse(date).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun bills(onBill: String, since: String, today: String): List<String> {
        val card = Wallet(
            id = "card", name = "Card", balance = BigDecimal("-200"), openingBalance = BigDecimal("-200"), kind = WalletKind.CARD,
            statementDay = 5, dueDay = 20, createdAt = moment(since), openingOnBill = BigDecimal(onBill)
        )
        return CardBills.of(card, emptyList(), LocalDate.parse(today).toEpochDay()).bills
            .map { "${LocalDate.ofEpochDay(it.closingDay)}: ${it.open.toPlainString()}" }
    }

    @Test
    fun `a day after the statement`() {
        assertThat(bills("0", "2026-03-06", "2026-03-06")).containsExactly("2026-04-05: 200")
    }

    @Test
    fun `statement day, nothing on the bill`() {
        assertThat(bills("0", "2026-03-05", "2026-03-06")).containsExactly("2026-04-05: 200")
    }

    @Test
    fun `statement day, a part on the bill`() {
        assertThat(bills("50", "2026-03-05", "2026-03-06")).containsExactly("2026-03-05: 50", "2026-04-05: 150")
    }

    private fun wallet(id: String, name: String, kind: WalletKind = WalletKind.NORMAL) = Wallet(id, name, BigDecimal.ZERO, kind = kind)

    private fun form(vararg wallets: Wallet, cards: List<DebitCard>, habits: EntryHabits = EntryHabits.NONE) = AddTransactionUiState(
        recordId = "new", allWallets = wallets.toList(), areWalletsLoaded = true, sourceWalletId = wallets.first().id, allDebitCards = cards, habits = habits
    )

    private fun AddTransactionUiState.read(text: String): AddTransactionUiState {
        val said = copy(sentence = text)
        return said.filledWith(said.readSentence(SentenceReader(), SentenceWording("en"), emptyList(), now = 0), categoryId = null)
    }

    @Test
    fun `a card made in place of a wallet`() {
        val read = form(wallet("cash", "Cash"), wallet("old", "Visa"), wallet("bank", "Bank"), cards = listOf(DebitCard("v", "bank", "Visa")))
            .read("lunch 12.50 with my visa")
        assertThat(read.sourceWalletId to read.debitCard?.id).isEqualTo("bank" to "v")
    }

    @Test
    fun `the form for income after a payment with a card`() {
        val last = PastEntry(TransactionType.EXPENSE, "Lunch", "food", "bank", BigDecimal.TEN, timestamp = 1, createdAt = 1, debitCardId = "v")
        val state = form(wallet("bank", "Bank"), wallet("cash", "Cash"), cards = listOf(DebitCard("v", "bank", "Visa")), habits = EntryHabits(listOf(last), 2))
        assertThat(state.copy(type = TransactionType.INCOME).withLastWallet().debitCardToSave).isNull()
    }

    @Test
    fun `the form for a transfer after a payment with a card`() {
        val last = PastEntry(TransactionType.EXPENSE, "Lunch", "food", "bank", BigDecimal.TEN, timestamp = 1, createdAt = 1, debitCardId = "v")
        val state = form(wallet("bank", "Bank"), wallet("cash", "Cash"), cards = listOf(DebitCard("v", "bank", "Visa")), habits = EntryHabits(listOf(last), 2))
        assertThat(state.copy(type = TransactionType.TRANSFER).withLastWallet().debitCardToSave).isNull()
    }

    private fun interestAfter(every: InterestPeriod, category: String?): String? = runBlocking {
        RoomWallet().use { room ->
            room.setUp()
            room.wallets.insertWallet(
                Wallet(
                    id = "s", name = "Savings", balance = BigDecimal("1000"), openingBalance = BigDecimal("1000"), createdAt = moment("2024-06-01"),
                    accountType = AccountType.SAVINGS_ACCOUNT, interestRate = BigDecimal("5"), interestEvery = every, interestDay = 31, interestMonth = 12
                )
            )
            if (category != null) {
                room.add(
                    Transaction(
                        id = "i", amount = BigDecimal("50.00"), type = TransactionType.INCOME, description = "Interest", categoryId = category,
                        fromWalletId = null, toWalletId = "s", timestamp = moment("2025-12-31")
                    )
                ).getOrThrow()
            }
            ObserveInterestUseCase(room.wallets, room.transactions)("s") { moment("2026-01-20") }.first()!!.outlook.toEnter
                ?.let { "${LocalDate.ofEpochDay(it.day)}: ${it.amount.toPlainString()}" }
        }
    }

    @Test
    fun `interest entered as interest`() {
        assertThat(interestAfter(InterestPeriod.YEAR, "income_interest")).isNull()
    }

    @Test
    fun `interest entered as income from investments`() {
        assertThat(interestAfter(InterestPeriod.YEAR, "income_investment")).isNull()
    }

    @Test
    fun `an old account that has just got a rate`() {
        assertThat(interestAfter(InterestPeriod.YEAR, null)).isNull()
    }
}
