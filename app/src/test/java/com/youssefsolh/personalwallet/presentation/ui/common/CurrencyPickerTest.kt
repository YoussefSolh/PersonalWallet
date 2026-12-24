package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class CurrencyPickerTest {

    @get:Rule
    val rule = createComposeRule()

    private val egp = Currency(code = "EGP", name = "Pound", symbol = "E£", isDefault = true)
    private val points = Currency(code = "PTS", name = "Bonus points", symbol = "pt", exchangeRateToDefault = BigDecimal("5"))

    private var chosen by mutableStateOf<CatalogCurrency?>(null)
    private var ownAsked = 0
    private lateinit var goBack: () -> Unit

    private val search get() = rule.onNode(hasSetTextAction())

    private fun open(restoration: StateRestorationTester? = null) {
        val screen = @androidx.compose.runtime.Composable {
            goBack = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher::onBackPressed
            WithCurrencyPicker(
                inApp = listOf(egp, points),
                selectedCode = chosen?.code ?: "EGP",
                onSelected = { chosen = it },
                onAddOwn = { ownAsked++ }
            ) { openPicker ->
                TextButton(onClick = openPicker) { Text("Form: ${chosen?.name}") }
            }
        }
        if (restoration != null) restoration.setContent(screen) else rule.setContent(screen)
        rule.onNodeWithText("Form", substring = true).performClick()
    }

    @Test
    fun `the search field is ready to type in, and the currencies of the app are at the top`() {
        open()
        search.assertIsFocused()
        rule.onNodeWithText("Your currencies").assertIsDisplayed()
        // By its name in the language of the app, not the one it was added with
        rule.onNode(hasText("Egyptian Pound") and isSelectable()).assertIsDisplayed().assertIsSelected()
        rule.onNodeWithText("Bonus points").assertIsDisplayed()
        rule.onNodeWithText("For your region").assertIsDisplayed()
        rule.onNodeWithText("US Dollar").assertIsDisplayed()
    }

    @Test
    fun `a currency is found, chosen, and shown in the form`() {
        open()
        search.performTextInput("kuw")
        rule.onAllNodes(isSelectable()).assertCountEquals(1)
        rule.onNodeWithText("KWD · KD").assertIsDisplayed()
        rule.onNodeWithText("Kuwaiti Dinar").performClick()

        rule.onNodeWithText("Form: Kuwaiti Dinar").assertIsDisplayed()
        assertThat(chosen?.decimals).isEqualTo(3)
    }

    @Test
    fun `one that is found by its country says so`() {
        open()
        search.performTextInput("germany")
        rule.onNodeWithText("EUR · € · Germany").assertIsDisplayed()
    }

    @Test
    fun `when nothing is found one can add a currency of one's own`() {
        open()
        search.performTextInput("bitcoin")
        rule.onNodeWithText("No currency found").assertIsDisplayed()
        rule.onNodeWithText("Add your own currency").performClick()
        assertThat(ownAsked).isEqualTo(1)
        // The form is back for when it has been added
        rule.onNodeWithText("Form", substring = true).assertIsDisplayed()
    }

    @Test
    fun `back leads to the form, and nothing has changed`() {
        open()
        rule.runOnIdle { goBack() }
        rule.onNodeWithText("Form: null").assertIsDisplayed()
        assertThat(chosen).isNull()
    }

    @Test
    fun `what was typed is still there after the phone was turned`() {
        val restoration = StateRestorationTester(rule)
        open(restoration)
        search.performTextInput("yen")
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Japanese Yen").assertIsDisplayed()
        rule.onNodeWithContentDescription("Clear search").performClick()
        rule.onAllNodesWithText("Your currencies").assertCountEquals(1)
    }
}
