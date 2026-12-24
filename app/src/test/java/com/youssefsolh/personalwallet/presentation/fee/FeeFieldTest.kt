package com.youssefsolh.personalwallet.presentation.fee

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.util.Locale

/** The field stays out of the way until somebody wants it. */
@RunWith(RobolectricTestRunner::class)
class FeeFieldTest {

    @get:Rule
    val rule = createComposeRule()

    @get:Rule
    val region = FixedTime(locale = Locale.US)

    private val bank = Wallet(id = "bank", name = "Bank", balance = BigDecimal("100"), currency = "USD", currencySymbol = "$")
    private var wallet by mutableStateOf<Wallet?>(bank)
    private var fee by mutableStateOf("")

    private val field = hasSetTextAction()

    private fun show() = StateRestorationTester(rule).apply { setContent { FeeField(fee, { fee = it }, wallet) } }

    @Test
    fun `it opens when asked for, ready to be typed into, and stays open when it is emptied`() {
        val restoration = show()
        rule.onNode(field).assertDoesNotExist()

        rule.onNodeWithText("Add a fee").performClick()
        rule.onNode(field).assertIsFocused().performTextInput("2.5")
        assertThat(fee).isEqualTo("2.5")
        rule.onNodeWithText("Paid from Bank on top of the amount. It counts as an expense.").assertExists()

        rule.onNode(field).performTextClearance()
        rule.onNode(field).assertExists()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNode(field).assertExists()
    }

    @Test
    fun `one that is there already is shown, without taking the keyboard`() {
        fee = "1.20"
        show()
        rule.onNodeWithText("Add a fee").assertDoesNotExist()
        rule.onNode(field).assertIsNotFocused().performTextClearance()
        rule.onNode(field).assertExists()
    }

    @Test
    fun `a savings goal pays no fee`() {
        fee = "1.20"
        wallet = bank.copy(kind = WalletKind.SAVINGS)
        show()
        rule.onNode(field).assertDoesNotExist()
        rule.onNodeWithText("Add a fee").assertDoesNotExist()

        wallet = null
        rule.waitForIdle()
        rule.onNodeWithText("Add a fee").assertDoesNotExist()
    }

    @Test
    fun `an empty field means that the transfer was free`() {
        assertThat(readFee(" ", bank)).isEqualTo(MoneyParser.Result.Ok(BigDecimal.ZERO))
        assertThat(readFee("1.5", bank)).isEqualTo(MoneyParser.Result.Ok(BigDecimal("1.50")))
        assertThat(readFee("1.505", bank)).isInstanceOf(MoneyParser.Result.Error::class.java)
        assertThat(readFee("-1", bank)).isInstanceOf(MoneyParser.Result.Error::class.java)
        assertThat(readFee("1.5", bank.copy(kind = WalletKind.SAVINGS))).isEqualTo(MoneyParser.Result.Ok(BigDecimal.ZERO))
    }

    @Test
    fun `one that nobody has touched stays what it is, also with more decimals than its currency has by now`() {
        val stored = BigDecimal("1.505")
        val shown = MoneyFormatter.plain(stored, bank.unit.decimals)
        assertThat(readFee(shown, bank, stored)).isEqualTo(MoneyParser.Result.Ok(stored))
        assertThat(readFee("2", bank, stored)).isEqualTo(MoneyParser.Result.Ok(BigDecimal("2.00")))
        assertThat(readFee("", bank, stored)).isEqualTo(MoneyParser.Result.Ok(BigDecimal.ZERO))
    }
}
