package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextRange
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale

/** The amount field with a keyboard in front of it. What the keys mean is tested in AmountInputTest. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
class AmountFieldTest {

    @get:Rule
    val rule = createComposeRule()

    private val previousLocale = Locale.getDefault()
    private var value by mutableStateOf("")
    private var unit by mutableStateOf<MoneyUnit?>(MoneyUnit("$"))
    private var done = 0
    private lateinit var clipboard: Clipboard

    @After
    fun restoreLocale() = Locale.setDefault(previousLocale)

    private fun open(language: String = "en-rUS", initial: String = "", unit: MoneyUnit? = MoneyUnit("$"), allowNegative: Boolean = false) {
        RuntimeEnvironment.setQualifiers("+$language")
        Locale.setDefault(Locale.forLanguageTag(language.replace("-r", "-").substringBefore("-ldrtl")))
        value = initial
        this.unit = unit
        rule.setContent {
            clipboard = LocalClipboard.current
            Column {
                AmountField(
                    value = value,
                    onValueChange = { value = it },
                    label = "Amount",
                    unit = this@AmountFieldTest.unit,
                    allowNegative = allowNegative,
                    onDone = { done++ }
                )
            }
        }
    }

    private val input get() = rule.onNode(hasSetTextAction())
    private val shown: String get() = input.fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    private fun type(text: String) = text.forEach { input.performTextInput(it.toString()) }
    private fun erase(count: Int = 1) = input.performKeyInput { repeat(count) { pressKey(Key.Backspace) } }

    @Test
    fun `thousands are separated while one types, and the form gets plain text`() {
        open()
        type("1234567")
        assertThat(shown).isEqualTo("1,234,567")
        assertThat(value).isEqualTo("1234567")

        type(".5")
        assertThat(shown).isEqualTo("1,234,567.5")
        assertThat(value).isEqualTo("1234567.5")

        erase(5)
        assertThat(shown).isEqualTo("1,234")
        assertThat(value).isEqualTo("1234")
    }

    @Test
    fun `whoever types the separators too gets what they mean`() {
        open()
        type("1,500")
        assertThat(shown).isEqualTo("1,500")
        assertThat(value).isEqualTo("1500")

        input.performTextReplacement("")
        type("1.500,25")
        assertThat(shown).isEqualTo("1,500.25")
        assertThat(value).isEqualTo("1500.25")
    }

    @Test
    fun `the cursor stays where one types and deletes`() {
        open(initial = "1234567")
        // Between 3 and 4
        input.performTextInputSelection(TextRange(3))
        type("9")
        assertThat(value).isEqualTo("12394567")
        assertThat(shown).isEqualTo("12,394,567")
        type("8")
        assertThat(value).isEqualTo("123984567")
        erase(3)
        assertThat(value).isEqualTo("124567")
        assertThat(shown).isEqualTo("124,567")
    }

    @Test
    fun `a pasted price is understood, and what is no number stays to be seen`() {
        open()
        input.performTextReplacement("EGP 1,500.00")
        assertThat(value).isEqualTo("1500.00")
        assertThat(shown).isEqualTo("1,500.00")

        input.performTextReplacement("lots")
        assertThat(value).isEqualTo("lots")
        assertThat(shown).isEqualTo("lots")
        // The first digit takes its place
        type("5")
        assertThat(shown).isEqualTo("5")
        assertThat(value).isEqualTo("5")
    }

    @Test
    fun `keys that mean nothing here do nothing`() {
        open(initial = "12")
        type("x-")
        assertThat(value).isEqualTo("12")
        assertThat(shown).isEqualTo("12")
        type("3")
        assertThat(value).isEqualTo("123")
    }

    @Test
    fun `a language with its own digits and from right to left`() {
        open("ar-rEG-ldrtl", unit = MoneyUnit("ج.م"))
        type("١٥٠٠٫٥")
        assertThat(value).isEqualTo("1500.5")
        assertThat(shown).isEqualTo("١٬٥٠٠٫٥")
        // The digits of another keyboard
        erase(2)
        type("7")
        assertThat(value).isEqualTo("15007")
        assertThat(shown).isEqualTo("١٥٬٠٠٧")
        rule.onNodeWithText("ج.م", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `another currency changes the symbol and never the number`() {
        open(initial = "1.234", unit = MoneyUnit("KD", decimals = 3))
        assertThat(shown).isEqualTo("1.234")
        unit = MoneyUnit("¥", decimals = 0)
        rule.waitForIdle()
        assertThat(value).isEqualTo("1.234")
        assertThat(shown).isEqualTo("1.234")
        rule.onNodeWithText("¥", useUnmergedTree = true).assertIsDisplayed()
    }

    /** A form is there before the wallets have been read, and its first field has the cursor right away. */
    @Test
    fun `a currency that becomes known while one types is shown as well`() {
        open(unit = null)
        rule.onNode(hasSetTextAction()).performClick()
        rule.onNode(hasSetTextAction()).performTextInput("45")
        rule.onNodeWithText("$", useUnmergedTree = true).assertDoesNotExist()

        unit = MoneyUnit("$")
        rule.onNodeWithText("$", useUnmergedTree = true).assertIsDisplayed()
        assertThat(value).isEqualTo("45")
    }

    @Test
    fun `a currency that becomes known before one types is shown as well`() {
        open(unit = null)
        rule.onNode(hasSetTextAction()).performClick()

        unit = MoneyUnit("$")
        rule.onNodeWithText("$", useUnmergedTree = true).assertIsDisplayed()
        rule.onNode(hasSetTextAction()).performTextInput("45")
        rule.onNodeWithText("$", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `an amount that the form sets itself takes the place of the old one`() {
        open()
        type("12")
        value = "3500.75"
        rule.waitForIdle()
        assertThat(shown).isEqualTo("3,500.75")
        // The cursor is behind it
        erase()
        assertThat(value).isEqualTo("3500.7")
    }

    @Test
    fun `the sign has a button, because number keyboards often have none`() {
        open(initial = "1250", allowNegative = true)
        val sign = rule.onNodeWithContentDescription("Switch between plus and minus")
        sign.performClick()
        assertThat(value).isEqualTo("-1250")
        assertThat(shown).isEqualTo("-1,250")
        sign.performClick()
        assertThat(value).isEqualTo("1250")

        input.performTextInputSelection(TextRange(0))
        type("-")
        assertThat(value).isEqualTo("-1250")
    }

    @Test
    fun `the done key saves the form`() {
        open(initial = "5")
        input.performClick()
        input.performImeAction()
        assertThat(done).isEqualTo(1)
    }

    @Test
    fun `what is copied is what one sees, so it can be pasted anywhere`() {
        open("de-rDE", initial = "1234.5")
        assertThat(shown).isEqualTo("1.234,5")
        input.performClick()
        input.performTextInputSelection(TextRange(0, 6))
        input.performSemanticsAction(SemanticsActions.CopyText)
        rule.waitForIdle()
        val copied = runBlocking { clipboard.getClipEntry() }?.clipData?.getItemAt(0)?.text.toString()
        assertThat(copied).isEqualTo("1.234,5")

        input.performTextReplacement("")
        input.performSemanticsAction(SemanticsActions.PasteText)
        rule.waitForIdle()
        assertThat(value).isEqualTo("1234.5")
        // The menu of a long press asks the clipboard whether there is something to paste
        input.performTouchInput { longClick() }
        rule.waitForIdle()
        assertThat(value).isEqualTo("1234.5")
    }
}
