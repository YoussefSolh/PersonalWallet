package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.presentation.people.PersonActions
import com.youssefsolh.personalwallet.presentation.people.PersonContent
import com.youssefsolh.personalwallet.presentation.people.PersonNavigation
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentActions
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentContent
import com.youssefsolh.personalwallet.presentation.people.PersonPaymentUiState
import com.youssefsolh.personalwallet.presentation.people.PersonUiState
import com.youssefsolh.personalwallet.presentation.people.RenameDialogs
import com.youssefsolh.personalwallet.presentation.people.RenameFields
import com.youssefsolh.personalwallet.presentation.people.RenameForm
import com.youssefsolh.personalwallet.presentation.people.StatementActions
import com.youssefsolh.personalwallet.presentation.people.StatementContent
import com.youssefsolh.personalwallet.presentation.people.StatementPainter
import com.youssefsolh.personalwallet.presentation.people.StatementPicture
import com.youssefsolh.personalwallet.presentation.people.StatementUiState
import com.youssefsolh.personalwallet.presentation.people.StatementWords
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtContent
import com.youssefsolh.personalwallet.presentation.viewmodel.DebtUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** The page of a person, paying several debts at once, settling up, and the summary that is sent. */
class PeoplePicturesTest : ScreenPictures() {

    // The list. Without the debts between the user's own wallets, which are in ScreenshotTest

    @Test
    fun listInLargeText() = captureLargeText("people") {
        DebtListContent(
            state = DebtUiState(isLoading = false),
            people = PeopleSamples.list,
            actions = DebtListActions(),
            onNavigateBack = {},
            onAddDebt = {},
            onOpenPerson = {}
        )
    }

    // One person

    @Composable
    private fun Person(state: PersonUiState) = PersonContent(state = state, actions = PersonActions(), navigation = PersonNavigation())

    /** Tall enough for every debt with its payments. */
    @Test
    @Config(qualifiers = "+h1500dp")
    fun person() = capture("person") { Person(PeopleSamples.person) }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun personInArabic() = captureArabic("person") { Person(PeopleSamples.personInArabic) }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun personInLargeText() = captureLargeText("person") { Person(PeopleSamples.person) }

    @Test
    fun personWithOneDebt() = capture("person_one_debt") { Person(PeopleSamples.personOneDebt) }

    @Test
    @Config(qualifiers = "+h900dp")
    fun personWithSeveralCurrencies() = capture("person_currencies") { Person(PeopleSamples.personSeveralCurrencies) }

    @Test
    @Config(qualifiers = "+h900dp")
    fun personWithSeveralCurrenciesInArabic() = captureArabic("person_currencies") { Person(PeopleSamples.personSeveralCurrencies) }

    @Test
    fun personWithNothingOpen() = capture("person_settled") { Person(PeopleSamples.personSettled) }

    @Test
    fun personWithoutDebts() = capture("person_gone") { Person(PeopleSamples.personGone) }

    // Correcting the name

    /** What is in the dialog. In a window of its own the field has the focus in one run and not in the next. */
    @Composable
    private fun Rename(form: RenameForm) = Column(
        modifier = Modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { RenameFields(form, PersonActions()) }

    @Composable
    private fun Join() = RenameDialogs(PeopleSamples.renameJoins, hasNewName = true, isBusy = false, actions = PersonActions())

    @Test
    fun rename() = capture("person_rename") { Rename(PeopleSamples.rename) }

    @Test
    fun renameInArabic() = captureArabic("person_rename") { Rename(PeopleSamples.rename) }

    @Test
    fun renameWithoutName() = captureLargeText("person_rename_wrong") { Rename(PeopleSamples.renameWrong) }

    @Test
    fun join() = capture("person_join") { Join() }

    @Test
    fun joinInArabic() = captureArabic("person_join") { Join() }

    // One payment for several debts

    @Composable
    private fun Payment(state: PersonPaymentUiState) =
        PersonPaymentContent(state = state, actions = PersonPaymentActions(), onNavigateBack = {})

    @Test
    @Config(qualifiers = "+h1000dp")
    fun payment() = capture("person_payment") { Payment(PeopleSamples.payment) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun paymentInArabic() = captureArabic("person_payment") { Payment(PeopleSamples.paymentInArabic) }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun paymentInLargeText() = captureLargeText("person_payment") { Payment(PeopleSamples.payment) }

    @Test
    fun paymentTooLarge() = capture("person_payment_too_large") { Payment(PeopleSamples.paymentTooLarge) }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun settleUp() = capture("settle_up") { Payment(PeopleSamples.settleUp) }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun settleUpInArabic() = captureArabic("settle_up") { Payment(PeopleSamples.settleUpInArabic) }

    @Test
    @Config(qualifiers = "+h2300dp")
    fun settleUpInLargeText() = captureLargeText("settle_up") { Payment(PeopleSamples.settleUp) }

    @Test
    @Config(qualifiers = "+h900dp")
    fun settleUpWithNothingToPay() = capture("settle_up_even") { Payment(PeopleSamples.settleUpEven) }

    // The summary

    /** The picture in it is the one that is sent. */
    @Composable
    private fun Statement(state: StatementUiState) {
        val words = StatementWords(LocalContext.current, state.units)
        val lines = remember(state) { words.linesOf(state.statement!!) }
        StatementContent(
            state = state,
            text = words.textOf(lines),
            picture = remember(lines) { StatementPicture.Ready(StatementPainter.paint(lines, words.isRightToLeft).asImageBitmap()) },
            actions = StatementActions(),
            onNavigateBack = {}
        )
    }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun statementAsText() = capture("statement_text") { Statement(PeopleSamples.statement.copy(settledChoice = true)) }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun statementAsTextInArabic() = captureArabic("statement_text") {
        Statement(PeopleSamples.statementInArabic.copy(settledChoice = true))
    }

    @Test
    @Config(qualifiers = "+h2300dp")
    fun statementAsTextInLargeText() = captureLargeText("statement_text") { Statement(PeopleSamples.statement) }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun statementAsPicture() = capture("statement_picture") { Statement(PeopleSamples.statement.copy(asPicture = true)) }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun statementAsPictureInArabic() = captureArabic("statement_picture") {
        Statement(PeopleSamples.statementInArabic.copy(asPicture = true))
    }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun statementAsPictureInLargeText() = captureLargeText("statement_picture") {
        Statement(PeopleSamples.statement.copy(asPicture = true))
    }

    /** A name in another script than the language around it. */
    @Test
    @Config(qualifiers = "+h1200dp")
    fun statementForSomebodyElseInArabic() = captureArabic("statement_picture_latin_name") {
        Statement(PeopleSamples.statement.copy(asPicture = true))
    }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun statementWithArabicNameInEnglish() = capture("statement_picture_arabic_name") {
        Statement(PeopleSamples.statementInArabic.copy(asPicture = true, withDescriptions = false))
    }

    @Test
    fun statementWithNothingOpen() = capture("statement_settled") { Statement(PeopleSamples.statementSettled.copy(asPicture = true)) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun statementInSeveralCurrencies() = capture("statement_currencies") {
        Statement(PeopleSamples.statementSeveralCurrencies.copy(asPicture = true))
    }

    // The form for a debt suggests names

    @Composable
    private fun NewDebt(typed: String = "", known: List<String> = listOf("Sam", "Maya", "Omar", "Lena", "Kim")) = EditPersonDebtContent(
        state = SampleData.editPersonDebt.copy(person = typed, amount = "", knownPeople = known),
        actions = EditPersonDebtActions(),
        onNavigateBack = {},
        onChooseCurrency = {}
    )

    /** One that is there already: what the form can't change, and how to correct that. */
    @Test
    fun correctingADebt() = capture("edit_person_debt_existing") {
        EditPersonDebtContent(
            state = SampleData.editPersonDebt.copy(isEditMode = true),
            actions = EditPersonDebtActions(),
            onNavigateBack = {},
            onChooseCurrency = {}
        )
    }

    @Test
    fun namesToChoose() = capture("edit_person_debt_names") { NewDebt() }

    @Test
    fun namesToChooseInArabic() = captureArabic("edit_person_debt_names") {
        NewDebt(typed = "س", known = listOf("سامي", "Omar", "سارة", "يوسف", "حسن"))
    }

    @Test
    fun namesToChooseInLargeText() = captureLargeText("edit_person_debt_names") { NewDebt() }
}
