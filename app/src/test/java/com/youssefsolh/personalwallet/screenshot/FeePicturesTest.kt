package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.presentation.fee.FeeFactContent
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsContent
import com.youssefsolh.personalwallet.presentation.home.TransactionRow
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferActions
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferContent
import org.junit.Test

/** What a transfer cost: in the form, in lists and in the details of both. */
class FeePicturesTest : ScreenPictures() {

    private val transfer = HomeSamples.listed("saved")
    private val fee = DeletedSamples.fee

    @Composable
    private fun Form() =
        TransferContent(state = SampleData.transfer.copy(fee = "1.50"), actions = TransferActions(), onNavigateBack = {}, onAddWallet = {})

    @Test
    fun form() = capture("fee_form") { Form() }

    @Test
    fun formInArabic() = captureArabic("fee_form") { Form() }

    @Test
    fun formInLargeText() = captureLargeText("fee_form") { Form() }

    /** The form for all transactions, where a transfer is edited. */
    @Composable
    private fun Entry() = AddTransactionContent(
        state = EntrySampleData.transfer.copy(fee = "1.50"),
        actions = AddTransactionActions(),
        onNavigateBack = {},
        onNavigateToAddCategory = {}
    )

    @Test
    fun entry() = capture("fee_entry") { Entry() }

    @Test
    fun entryInArabic() = captureArabic("fee_entry") { Entry() }

    @Test
    fun entryInLargeText() = captureLargeText("fee_entry") { Entry() }

    @Test
    fun list() = capture("fee_list") {
        Column { listOf(transfer, fee).forEach { TransactionRow(it, onClick = {}) } }
    }

    @Composable
    private fun Details(of: ListedTransaction, other: ListedTransaction) =
        TransactionDetailsContent(row = of, onEdit = {}, onRepeat = {}, onDelete = {}, onOpenDebts = {}, fee = { FeeFactContent(other) })

    @Test
    fun transferDetails() = capture("fee_details_transfer") { Details(transfer, other = fee) }

    @Test
    fun feeDetails() = capture("fee_details") { Details(fee, other = transfer) }

    @Test
    fun feeDetailsInArabic() = captureArabic("fee_details") { Details(fee, other = transfer) }

    @Test
    fun feeDetailsInLargeText() = captureLargeText("fee_details") { Details(fee, other = transfer) }
}
