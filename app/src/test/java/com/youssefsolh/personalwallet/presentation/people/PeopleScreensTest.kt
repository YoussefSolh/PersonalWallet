package com.youssefsolh.personalwallet.presentation.people

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtContent
import com.youssefsolh.personalwallet.screenshot.PeopleSamples
import com.youssefsolh.personalwallet.screenshot.SampleData
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

/** Where a tap on the page of a person leads, and what the forms around it do. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h1800dp")
class PeopleScreensTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    @get:Rule
    val rule = createComposeRule()

    private val log = mutableListOf<String>()

    private fun showPerson(state: PersonUiState) = rule.setContent {
        PersonContent(
            state = state,
            actions = PersonActions(onStartRenaming = { log += "rename" }),
            navigation = PersonNavigation(
                onOpenDebt = { log += "open $it" },
                onAddDebt = { log += "add $it" },
                onPay = { log += "pay $it" },
                onSettleUp = { log += "settle $it" },
                onSendStatement = { log += "send $it" }
            )
        )
    }

    @Test
    fun `everything that can be done with a person is one tap away`() {
        showPerson(PeopleSamples.person)
        rule.onNodeWithText("Record payment").performClick()
        rule.onNodeWithText("Settle up").performClick()
        rule.onNodeWithText("Send summary").performClick()
        rule.onNodeWithContentDescription("Add debt").performClick()
        rule.onNodeWithContentDescription("Correct name").performClick()
        rule.onNodeWithText("Concert tickets").performClick()

        val tickets = PeopleSamples.person.person!!.open.first { it.debt.description == "Concert tickets" }.debt.id
        assertThat(log).containsExactly("pay Sam", "settle Sam", "send Sam", "add Sam", "rename", "open $tickets").inOrder()
    }

    @Test
    fun `with one debt there is nothing to set off, and with none open nothing to pay`() {
        showPerson(PeopleSamples.personSettled)
        rule.onNodeWithText("Nothing open").assertIsDisplayed()
        rule.onNodeWithText("Record payment").assertDoesNotExist()
        rule.onNodeWithText("Settle up").assertDoesNotExist()
        rule.onNodeWithText("Send summary").assertIsDisplayed()
    }

    @Test
    fun `older payments are summed up in the list`() {
        showPerson(PeopleSamples.person)
        rule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("2 earlier payments"))
        rule.onNodeWithText("2 earlier payments", useUnmergedTree = true).assertIsDisplayed()
        rule.onAllNodesWithText("$30.00", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun `the initial of a name is what people call its first letter`() {
        assertThat(initialOf("sam")).isEqualTo("S")
        assertThat(initialOf(" émile")).isEqualTo("É")
        assertThat(initialOf("e\u0301mile")).isEqualTo("E\u0301")
        assertThat(initialOf("سامي")).isEqualTo("س")
        assertThat(initialOf("王小明")).isEqualTo("王")
        assertThat(initialOf("\uD83D\uDC69\u200D\uD83C\uDF73 Anna")).isEqualTo("\uD83D\uDC69\u200D\uD83C\uDF73")
        assertThat(initialOf(" ")).isEmpty()
    }

    @Test
    fun `the payment shows what it settles and what stays open`() {
        val actions = PersonPaymentActions(onSave = { log += "save" })
        rule.setContent { PersonPaymentContent(PeopleSamples.payment, actions, onNavigateBack = {}) }
        // 75.00 for the tickets, which are due first, and 25.00 of 110.00 for what is due next
        rule.onNodeWithText("$75.00", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("$25.00", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("$85.00 stays open", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("$15.50 stays open", useUnmergedTree = true).assertIsDisplayed()
        rule.onAllNodesWithText("Settled", useUnmergedTree = true).assertCountEquals(1)
        rule.onNode(hasText("Record payment") and hasClickAction()).performScrollTo().performClick()
        assertThat(log).containsExactly("save")
    }

    @Test
    fun `settling up shows the difference before anything else`() {
        rule.setContent { PersonPaymentContent(PeopleSamples.settleUp, PersonPaymentActions(), onNavigateBack = {}) }
        rule.onNodeWithText("Sam pays you $176.50.").assertIsDisplayed()
        rule.onNodeWithText("Amount").assertDoesNotExist()
        rule.onNodeWithText("To wallet").assertIsDisplayed()
        rule.onAllNodesWithText("Settled", useUnmergedTree = true).assertCountEquals(4)
    }

    @Test
    fun `when both owe the same no wallet is asked for`() {
        rule.setContent { PersonPaymentContent(PeopleSamples.settleUpEven, PersonPaymentActions(), onNavigateBack = {}) }
        rule.onNodeWithText("You both owe the same, so nobody has to pay.").assertIsDisplayed()
        rule.onNodeWithText("To wallet").assertDoesNotExist()
        rule.onNodeWithText("You owe: €35.50").assertIsDisplayed()
    }

    @Test
    fun `a picture can only be sent when it is there`() {
        val state = PeopleSamples.statement.copy(asPicture = true)
        rule.setContent {
            StatementContent(state, "text", StatementPicture.Failed, StatementActions(onSend = { log += "send" }), onNavigateBack = {})
        }
        rule.onNodeWithText("Couldn't make the picture.").assertIsDisplayed()
        rule.onNodeWithText("Send").assertIsNotEnabled()
    }

    @Test
    fun `the text is on the screen before it is sent`() {
        val actions = StatementActions(onSend = { log += "send" })
        rule.setContent {
            StatementContent(PeopleSamples.statement, "Sam\nOpen: $5.00", StatementPicture.Painting, actions, onNavigateBack = {})
        }
        rule.onNodeWithText("Sam\nOpen: $5.00").assertIsDisplayed()
        rule.onNodeWithText("Send").assertIsEnabled().performClick()
        assertThat(log).containsExactly("send")
    }

    @Test
    fun `a name that was used before is one tap away in the form`() {
        rule.setContent {
            EditPersonDebtContent(
                state = SampleData.editPersonDebt.copy(person = "s", knownPeople = listOf("Maya", "Sam", "Samira")),
                actions = EditPersonDebtActions(onPersonChanged = { log += it }),
                onNavigateBack = {},
                onChooseCurrency = {}
            )
        }
        rule.onNodeWithText("Maya").assertDoesNotExist()
        rule.onNodeWithText("Samira").performClick()
        assertThat(log).containsExactly("Samira")
    }

    @Test
    fun `the form for a debt that exists says how to correct what is not in it`() {
        val hint = "To correct the amount, the wallet or the date, delete the debt and add it again."
        var isEditMode by mutableStateOf(false)
        rule.setContent {
            EditPersonDebtContent(
                state = SampleData.editPersonDebt.copy(isEditMode = isEditMode),
                actions = EditPersonDebtActions(),
                onNavigateBack = {},
                onChooseCurrency = {}
            )
        }
        rule.onNodeWithText("Amount").assertExists()
        rule.onNodeWithText(hint).assertDoesNotExist()
        isEditMode = true
        rule.onNodeWithText("Amount").assertDoesNotExist()
        rule.onNodeWithText(hint).assertIsDisplayed()
    }

    /** Without the dialog around it: with a text field in one the rule never comes to rest on Robolectric. */
    @Test
    fun `the name is typed into one field`() {
        rule.setContent { Column { RenameFields(PeopleSamples.rename, PersonActions(onNewNameChanged = { log += it })) } }
        rule.onNode(hasSetTextAction()).performTextReplacement("Sami")
        assertThat(log).containsExactly("Sami")
    }

    @Test
    fun `putting two people together is a question of its own`() {
        val actions = PersonActions(onJoin = { log += "join" }, onDontJoin = { log += "back" })
        rule.setContent { RenameDialogs(PeopleSamples.renameJoins, hasNewName = true, isBusy = false, actions) }
        rule.onNodeWithText("There are debts with Samuel already.", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Put together").performClick()
        assertThat(log).containsExactly("back", "join").inOrder()
    }
}
