package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.receipt.ReadReceipt
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.entry.ReceiptOnForm
import com.youssefsolh.personalwallet.presentation.entry.ReceiptReadingRow
import com.youssefsolh.personalwallet.presentation.entry.withReceiptTaken
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosActions
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosContent
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosUiState
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionUiState
import org.junit.Test
import org.robolectric.annotation.Config
import java.math.BigDecimal

/** What a receipt says, on the form for an expense: offered below its photo, and filled in from its text. */
class ReceiptPicturesTest : ScreenPictures() {
    private val form = EntrySampleData.withSuggestions.copy(timestamp = SampleData.NOW)
    private val currency = form.sourceWallet!!.currency
    private val photo = RecordPhotosUiState(photos = PhotoSamples.three.photos.take(1), isLoading = false)

    private fun read(isProven: Boolean) =
        ReadReceipt(BigDecimal("37.50"), currency, isProven, day = LocalDays.number(SampleData.NOW) - 2)

    private val offered = form.copy(receipt = ReceiptOnForm(read(isProven = true), isPicture = true))
    private val unsure = form.copy(receipt = ReceiptOnForm(read(isProven = false), isPicture = false))
    private val taken = form.copy(receipt = ReceiptOnForm(read(isProven = true), isPicture = false)).withReceiptTaken()

    @Composable
    private fun Form(state: AddTransactionUiState) = AddTransactionContent(
        state = state,
        actions = AddTransactionActions(),
        onNavigateBack = {},
        onNavigateToAddCategory = {},
        photos = {
            if (state.receipt?.isPicture == true) {
                RecordPhotosContent(photo, RecordPhotosActions(), {}, { PhotoSamples.picture(it) }, Modifier.padding(horizontal = 16.dp))
            }
        }
    )

    @Test
    @Config(qualifiers = "+h1100dp")
    fun offered() = capture("receipt_offered") { Form(offered) }

    @Test
    @Config(qualifiers = "+h1100dp")
    fun offeredInArabic() = captureArabic("receipt_offered") { Form(offered) }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun offeredWithLargeText() = captureLargeText("receipt_offered") { Form(offered) }

    @Test
    fun unsure() = capture("receipt_unsure") { Form(unsure) }

    @Test
    fun unsureInArabic() = captureArabic("receipt_unsure") { Form(unsure) }

    @Test
    @Config(qualifiers = "h200dp")
    fun setting() = capture("receipt_setting") { ReceiptReadingRow(isOn = true, onChange = {}) }

    @Test
    fun taken() = capture("receipt_taken") { Form(taken) }
}
