package com.youssefsolh.personalwallet.presentation.entry

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.sentence.OtherKind
import com.youssefsolh.personalwallet.domain.sentence.ReadSentence
import com.youssefsolh.personalwallet.domain.sentence.SentenceReader
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.ByHand
import java.math.BigDecimal
import org.junit.Test

/** What becomes of the form when a sentence has been read. */
class SentenceFormTest {

    private fun wallet(id: String, currency: String, decimals: Int = 2, kind: WalletKind = WalletKind.NORMAL) =
        Wallet(id = id, name = id, balance = BigDecimal.ZERO, currency = currency, currencyDecimals = decimals, kind = kind)

    private val form = AddTransactionUiState(
        recordId = "new",
        allWallets = listOf(wallet("cash", "USD"), wallet("euros", "EUR"), wallet("yen", "JPY", decimals = 0), wallet("goal", "USD", kind = WalletKind.SAVINGS)),
        areWalletsLoaded = true,
        sourceWalletId = "cash",
        sentence = "a sentence"
    )

    private fun entry(description: String, category: String) =
        PastEntry(TransactionType.EXPENSE, description, category, "cash", BigDecimal.ONE, timestamp = 1, createdAt = 1)

    @Test
    fun `what the sentence does not say stays as it was`() {
        val before = form.copy(categoryId = "food", tags = listOf("trip"), timestamp = 5L, byHand = ByHand(category = true, wallet = true))
        val filled = before.filledWith(ReadSentence(amount = BigDecimal("3.50"), tags = listOf("Trip", "fun")), categoryId = null)
        assertThat(filled.amount).isEqualTo("3.50")
        assertThat(filled.categoryId).isEqualTo("food")
        assertThat(filled.tags).containsExactly("trip", "fun").inOrder()
        assertThat(filled.timestamp).isEqualTo(5L)
        assertThat(filled.sentence).isNull()
        assertThat(filled.filledIn!!.parts).containsExactly(SentencePart.AMOUNT, SentencePart.TAGS)
        assertThat(filled.filledIn!!.before).isEqualTo(before)
    }

    @Test
    fun `a currency chooses a wallet that has it`() {
        val filled = form.filledWith(ReadSentence(amount = BigDecimal("5.00"), currency = "EUR"), categoryId = null)
        assertThat(filled.sourceWalletId).isEqualTo("euros")
        assertThat(filled.amount).isEqualTo("5.00")
        assertThat(filled.filledIn!!.parts).contains(SentencePart.WALLET)
    }

    @Test
    fun `an amount in a currency the wallet has not is left open`() {
        val unknown = form.filledWith(ReadSentence(amount = BigDecimal("5.00"), currency = "GBP"), categoryId = null)
        assertThat(unknown.amount).isEmpty()
        assertThat(unknown.filledIn!!.notesFor(unknown)).containsExactly(uiText(R.string.sentence_other_currency, "GBP"))
        val named = form.filledWith(ReadSentence(amount = BigDecimal("5.00"), currency = "EUR", walletId = "cash"), categoryId = null)
        assertThat(named.sourceWalletId).isEqualTo("cash")
        assertThat(named.amount).isEmpty()
        val dinars = form.filledWith(ReadSentence(amount = BigDecimal("5.00"), isCurrencyUnclear = true), categoryId = null)
        assertThat(dinars.amount).isEmpty()
        assertThat(dinars.sourceWalletId).isEqualTo(form.sourceWalletId)
        assertThat(dinars.filledIn!!.notesFor(dinars)).containsExactly(uiText(R.string.sentence_unclear_currency))
        val yen = form.filledWith(ReadSentence(amount = BigDecimal("5.50"), walletId = "yen"), categoryId = null)
        assertThat(yen.amount).isEmpty()
    }

    @Test
    fun `a form for income stays one unless the sentence says something else`() {
        val income = form.copy(type = TransactionType.INCOME)
        assertThat(income.typeFor(ReadSentence())).isEqualTo(TransactionType.INCOME)
        assertThat(income.typeFor(ReadSentence(type = TransactionType.EXPENSE))).isEqualTo(TransactionType.EXPENSE)
        assertThat(form.typeFor(ReadSentence())).isEqualTo(TransactionType.EXPENSE)
        // Categories belong to a type
        val changed = income.copy(categoryId = "salary", byHand = ByHand(category = true)).filledWith(ReadSentence(type = TransactionType.EXPENSE), categoryId = null)
        assertThat(changed.categoryId).isNull()
    }

    @Test
    fun `transfers, debts and savings are told apart`() {
        assertThat(form.whatElse(ReadSentence(otherKind = OtherKind.DEBT))).isEqualTo(uiText(R.string.sentence_is_debt, uiText(R.string.debts_title)))
        val transfer = uiText(R.string.sentence_is_transfer, uiText(R.string.type_transfer))
        assertThat(form.whatElse(ReadSentence(otherKind = OtherKind.TRANSFER))).isEqualTo(transfer)
        assertThat(form.whatElse(ReadSentence(walletId = "goal"))).isEqualTo(transfer)
        assertThat(form.whatElse(ReadSentence(walletId = "euros"))).isNull()
    }

    @Test
    fun `earlier entries give the category only when they agree`() {
        val coffee = entry("Coffee", "coffee")
        assertThat(categoryFrom(listOf(coffee, entry("Coffee machine", "home")), "coffee")).isEqualTo("coffee")
        assertThat(categoryFrom(listOf(entry("Coffee at work", "coffee"), entry("Coffee machine", "home")), "coffee")).isNull()
        assertThat(categoryFrom(listOf(entry("Coffee at work", "coffee")), "coffee")).isEqualTo("coffee")
        assertThat(categoryFrom(emptyList(), "coffee")).isNull()
    }

    @Test
    fun `going back is offered until something is changed`() {
        val filled = form.filledWith(ReadSentence(amount = BigDecimal("3.50")), categoryId = null)
        assertThat(filled.filledIn!!.canBeUndone(filled)).isTrue()
        assertThat(filled.filledIn!!.canBeUndone(filled.copy(timestamp = 1L))).isTrue()
        assertThat(filled.filledIn!!.canBeUndone(filled.copy(description = "x"))).isFalse()
    }

    @Test
    fun `a debit card is named like a wallet, and the money leaves its account`() {
        val visa = DebitCard("v", "euros", "Visa")
        val withCards = form.copy(allDebitCards = listOf(visa, DebitCard("old", "cash", "Maestro", isActive = false)))
        fun read(sentence: String, state: AddTransactionUiState = withCards): AddTransactionUiState {
            val said = state.copy(sentence = sentence)
            return said.filledWith(said.readSentence(SentenceReader(), SentenceWording("en"), emptyList(), now = 0), categoryId = null)
        }
        with(read("lunch 12.50 with my visa")) {
            assertThat(sourceWalletId to debitCard).isEqualTo("euros" to visa)
            assertThat(amount).isEqualTo("12.50")
            assertThat(description).isEqualTo("lunch")
        }
        // One that is not used any more is only a word
        assertThat(read("lunch 12.50 with maestro").debitCard).isNull()
        // Without a word about it nothing changes, and another wallet has none of these cards
        val chosen = withCards.copy(sourceWalletId = "euros", debitCardId = "v", byHand = ByHand(wallet = true))
        assertThat(read("lunch 12.50", chosen).debitCard).isEqualTo(visa)
        assertThat(read("lunch 12.50 cash", chosen).run { sourceWalletId to debitCard }).isEqualTo("cash" to null)
        // The same card pays from two accounts
        val both = withCards.copy(allDebitCards = listOf(visa, DebitCard("v2", "cash", "Visa")))
        assertThat(read("lunch 12.50 with my visa", both).debitCard!!.id).isEqualTo("v2")
        assertThat(read("lunch 12.50 euros with my visa", both).debitCard!!.id).isEqualTo("v")
    }

    @Test
    fun `a card made in place of a wallet wins over that wallet, and a credit card of the same name leaves it open`() {
        val card = DebitCard("v", "euros", "Visa")
        val old = wallet("old", "USD").copy(name = "Visa")
        fun read(vararg more: Wallet): AddTransactionUiState {
            val said = form.copy(allWallets = form.allWallets + more, allDebitCards = listOf(card), sentence = "lunch 12.50 with my visa")
            val read = said.readSentence(SentenceReader(), SentenceWording("en"), emptyList(), now = 0)
            assertThat(said.whatElse(read)).isNull()
            return said.filledWith(read, categoryId = null)
        }
        assertThat(read(old).run { sourceWalletId to debitCard }).isEqualTo("euros" to card)
        with(read(old, old.copy(id = "credit", kind = WalletKind.CARD))) {
            assertThat(sourceWalletId to debitCard).isEqualTo("cash" to null)
            assertThat(filledIn!!.parts).doesNotContain(SentencePart.WALLET)
        }
    }
}
