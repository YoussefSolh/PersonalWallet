package com.youssefsolh.personalwallet.presentation.fee

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.home.CategoryNames
import com.youssefsolh.personalwallet.presentation.planning.entryName
import com.youssefsolh.personalwallet.presentation.ui.common.transactionTitle
import com.youssefsolh.personalwallet.screenshot.DeletedSamples
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** Nobody writes anything for a fee, so the app has to call it something, and the same everywhere. */
@RunWith(RobolectricTestRunner::class)
class FeeNameTest {

    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val region = FixedTime(locale = Locale.US)

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val fee = DeletedSamples.fee.item

    @Test
    fun `a list, a search and a plan call it the same`() {
        rule.setContent { Text(transactionTitle(fee)) }
        rule.onNodeWithText("Transfer fee").assertExists()
        assertThat(CategoryNames(context).ofFees()).isEqualTo("Transfer fee")
        assertThat(entryName(fee.transaction, fee.category, toWallet = null).asString(context, drawnIcons = true)).isEqualTo("Transfer fee")
    }

    @Test
    fun `unless somebody has written something`() {
        val written = fee.transaction.copy(description = "Express")
        assertThat(entryName(written, fee.category, toWallet = null).asString(context, drawnIcons = true)).isEqualTo("Express")
    }
}
