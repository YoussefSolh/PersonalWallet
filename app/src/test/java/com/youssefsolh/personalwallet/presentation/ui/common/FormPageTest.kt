package com.youssefsolh.personalwallet.presentation.ui.common

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The page around every form: where its button is, how wide it gets, and how one goes through it with a keyboard. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h640dp")
class FormPageTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var tries = 0
    private var problems by mutableStateOf(emptySet<Int>())

    /** What saving finds wrong: the numbers of the fields. */
    private var found = emptySet<Int>()

    /** A long form. The last field saves, as the last one of a form does. */
    private fun open() {
        rule.setContent {
            var texts by remember { mutableStateOf(List(FIELDS) { "" }) }
            FormPage(
                title = "Form",
                onNavigateBack = {},
                button = FormButton("Add it", onClick = {
                    tries++
                    problems = found
                }),
                messages = remember { SnackbarHostState() }
            ) {
                texts.forEachIndexed { index, value ->
                    FormTextField(
                        value = value,
                        onValueChange = { new -> texts = texts.toMutableList().also { it[index] = new } },
                        label = "Field $index",
                        error = if (index in problems) UiText.Plain("Problem $index") else null,
                        onDone = onSave.takeIf { index == FIELDS - 1 }
                    )
                    if (index == 0) PickerField("Choice", value = null, placeholder = "None", onClick = {})
                }
            }
        }
        rule.waitForIdle()
    }

    private fun field(index: Int) = rule.onNode(hasText("Field $index") and hasSetTextAction())
    private val buttonAtTheEnd get() = rule.onNode(hasText("Add it") and hasClickAction())
    private val buttonAtTheTop get() = rule.onNode(hasText(context.getString(R.string.action_save)) and hasClickAction())

    @Test
    fun `the button follows the last field`() {
        open()
        buttonAtTheTop.assertDoesNotExist()
        buttonAtTheEnd.performScrollTo().assertIsDisplayed().performClick()
        assertThat(tries).isEqualTo(1)
    }

    /** A small phone held sideways, and what its keyboard leaves of it. */
    @Test
    @Config(qualifiers = "w640dp-h160dp-land")
    fun `where the keyboard leaves room for one field, that field and the button are in sight`() {
        open()
        field(3).performScrollTo().performClick().performTextInput("a")
        rule.waitForIdle()
        field(3).assertIsDisplayed()
        buttonAtTheEnd.assertDoesNotExist()
        buttonAtTheTop.assertIsDisplayed().performClick()
        assertThat(tries).isEqualTo(1)
    }

    @Test
    fun `the first field with a problem comes into view`() {
        open()
        found = setOf(1, 6)
        buttonAtTheEnd.performScrollTo()
        field(1).assertIsNotDisplayed()
        buttonAtTheEnd.performClick()
        rule.waitForIdle()
        field(1).assertIsDisplayed()

        // The same problem a second time: the user must see it again
        buttonAtTheEnd.performScrollTo().performClick()
        rule.waitForIdle()
        field(1).assertIsDisplayed()

        // Scrolling away from it is left to the user
        field(7).performScrollTo()
        rule.waitForIdle()
        field(7).assertIsDisplayed()
    }

    @Test
    fun `a field that opens a chooser is as wide and as high as one to type into`() {
        open()
        val typed = field(0).getUnclippedBoundsInRoot()
        val chosen = rule.onNode(hasText("Choice") and hasClickAction()).getUnclippedBoundsInRoot()
        assertThat(chosen.width).isEqualTo(typed.width)
        // Without real letters, as here, a text to type into is measured a little differently
        assertThat(chosen.height.value).isWithin(3f).of(typed.height.value)
        // The frame itself, too: what is in it has all the room up to the arrow
        val shown = rule.onNodeWithText("None", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertThat(shown.width).isGreaterThan(typed.width * 0.7f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `on a tablet the fields stay together in the middle`() {
        open()
        field(0).assertWidthIsEqualTo(FORM_WIDTH - 32.dp).assertLeftPositionInRootIsEqualTo((1280.dp - FORM_WIDTH) / 2 + 16.dp)
    }

    @Test
    fun `Enter goes from field to field, and saves in the last one`() {
        open()
        field(0).performClick().performKeyInput { pressKey(Key.Enter) }
        // What is chosen from a list is a part of the form too
        val choice = rule.onNode(hasText("Choice") and hasClickAction())
        choice.assertIsFocused()
        choice.performKeyInput { pressKey(Key.Tab) }
        field(1).assertIsFocused()
        for (index in 1 until FIELDS - 1) {
            field(index).performKeyInput { pressKey(Key.Enter) }
            field(index + 1).assertIsFocused().assertIsDisplayed()
        }
        assertThat(tries).isEqualTo(0)
        field(FIELDS - 1).performKeyInput { pressKey(Key.Enter) }
        assertThat(tries).isEqualTo(1)
    }

    @Test
    fun `an error is read out when it appears`() {
        open()
        found = setOf(0)
        buttonAtTheEnd.performScrollTo().performClick()
        val announced = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        rule.onNode(announced and hasText("Problem 0"), useUnmergedTree = true).assertIsDisplayed()
    }

    private companion object {
        const val FIELDS = 9
    }
}
