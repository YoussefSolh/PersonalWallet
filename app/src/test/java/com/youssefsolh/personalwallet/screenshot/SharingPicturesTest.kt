package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsContent
import com.youssefsolh.personalwallet.presentation.home.TransactionRow
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** An expense that is split with friends. */
@Config(qualifiers = "+h1300dp")
class SharingPicturesTest : ScreenPictures() {

    @Composable
    private fun Form(state: AddTransactionUiState) =
        AddTransactionContent(state = state, actions = AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {})

    @Composable
    private fun Details(row: ListedTransaction) = TransactionDetailsContent(row, onEdit = {}, onRepeat = {}, onDelete = {}, onOpenDebts = {})

    @Test
    fun opened() = capture("sharing_opened") { Form(SharingSamples.opened) }

    @Test
    fun equally() = capture("sharing_equally") { Form(SharingSamples.equally) }

    @Test
    fun equallyInArabic() = captureArabic("sharing_equally") { Form(SharingSamples.equally) }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun sharesInLargeText() = captureLargeText("sharing_shares") { Form(SharingSamples.byShares) }

    @Test
    fun shares() = capture("sharing_shares") { Form(SharingSamples.byShares) }

    @Test
    fun amounts() = capture("sharing_amounts") { Form(SharingSamples.byAmounts) }

    @Test
    fun problem() = capture("sharing_problem") { Form(SharingSamples.withProblem) }

    @Test
    fun paidByOther() = capture("sharing_paid_by_other") { Form(SharingSamples.paidByOther) }

    @Test
    fun paidByOtherInArabic() = captureArabic("sharing_paid_by_other") { Form(SharingSamples.paidByOther) }

    @Test
    fun rows() = capture("sharing_rows") { Rows() }

    @Test
    fun rowsInArabic() = captureArabic("sharing_rows") { Rows() }

    @Test
    fun rowsInLargeText() = captureLargeText("sharing_rows") { Rows() }

    @Composable
    private fun Rows() = Column {
        TransactionRow(SharingSamples.listed, onClick = {})
        TransactionRow(SharingSamples.ownPart, onClick = {})
        TransactionRow(SharingSamples.listedPaidByOther, onClick = {})
        TransactionRow(SharingSamples.listed, onClick = {}, showWallet = false)
    }

    @Test
    fun details() = capture("sharing_details") { Details(SharingSamples.listed) }

    @Test
    fun detailsInArabic() = captureArabic("sharing_details") { Details(SharingSamples.listed) }

    @Test
    fun detailsPaidByOther() = capture("sharing_details_paid_by_other") { Details(SharingSamples.listedPaidByOther) }

    @Test
    fun debt() = capture("sharing_debt") {
        PersonDebtContent(state = SharingSamples.debtOfExpense, actions = PersonDebtActions(), onNavigateBack = {}, onEdit = {})
    }
}
