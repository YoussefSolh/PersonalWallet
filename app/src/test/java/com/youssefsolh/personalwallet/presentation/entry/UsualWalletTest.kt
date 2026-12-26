package com.youssefsolh.personalwallet.presentation.entry

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.ByHand
import com.youssefsolh.personalwallet.presentation.viewmodel.withLastWallet
import com.youssefsolh.personalwallet.presentation.viewmodel.withType
import org.junit.Test
import java.math.BigDecimal

/** What a new entry begins with, before the user has chosen anything: the wallet and the card of everyday life. */
class UsualWalletTest {

    private fun wallet(id: String, isEveryday: Boolean = true) = Wallet(id, id, BigDecimal.ZERO, isEveryday = isEveryday)

    private fun entry(wallet: String, at: Long, card: String? = null, type: TransactionType = TransactionType.EXPENSE) =
        PastEntry(type, "", "food", wallet, BigDecimal.TEN, timestamp = at, createdAt = at, debitCardId = card)

    private fun form(vararg entries: PastEntry, type: TransactionType = TransactionType.EXPENSE) = AddTransactionUiState(
        recordId = "new", type = type, allWallets = listOf(wallet("cash"), wallet("bank"), wallet("savings", isEveryday = false)), areWalletsLoaded = true,
        allDebitCards = listOf(DebitCard("v", "bank", "Visa")), habits = EntryHabits(entries.toList(), now = 10)
    )

    private val paidWithCard = entry("bank", at = 1, card = "v")
    private val AddTransactionUiState.start get() = sourceWalletId to debitCard?.id

    @Test
    fun `interest that was entered last does not put the next expense into savings`() {
        val interest = entry("savings", at = 2, type = TransactionType.INCOME)
        assertThat(form(paidWithCard, interest).withLastWallet().start).isEqualTo("bank" to "v")
        // Somebody who only ever writes about savings goes on there
        assertThat(form(interest).withLastWallet().sourceWalletId).isEqualTo("savings")
        assertThat(form().withLastWallet().sourceWalletId).isEqualTo("cash")
    }

    @Test
    fun `the card of the last expense is only for an expense`() {
        assertThat(form(paidWithCard).withLastWallet().start).isEqualTo("bank" to "v")
        for (type in listOf(TransactionType.INCOME, TransactionType.TRANSFER)) {
            assertThat(form(paidWithCard, type = type).withLastWallet().start).isEqualTo("bank" to null)
            val changed = form(paidWithCard).withLastWallet().withType(type)
            assertThat(changed.start).isEqualTo("bank" to null)
            assertThat(changed.debitCardToSave).isNull()
            assertThat(changed.withType(TransactionType.EXPENSE).start).isEqualTo("bank" to "v")
        }
    }

    @Test
    fun `a card that was chosen stays with every type`() {
        val chosen = form().copy(sourceWalletId = "bank", debitCardId = "v", byHand = ByHand(wallet = true, card = true))
        assertThat(TransactionType.entries.map { chosen.withType(it).debitCard?.id }.distinct()).containsExactly("v")
        assertThat(ByHand.fromText(chosen.byHand.toText())).isEqualTo(chosen.byHand)
    }

    @Test
    fun `a form that was opened from an account keeps it, without a card`() {
        val opened = form(paidWithCard).copy(sourceWalletId = "savings", byHand = ByHand(wallet = true))
        assertThat(opened.withType(TransactionType.INCOME).withType(TransactionType.EXPENSE).start).isEqualTo("savings" to null)
        assertThat(opened.copy(sourceWalletId = "bank").withType(TransactionType.INCOME).withType(TransactionType.EXPENSE).start).isEqualTo("bank" to null)
    }
}
