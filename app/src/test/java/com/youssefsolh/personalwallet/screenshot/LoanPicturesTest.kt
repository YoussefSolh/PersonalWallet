package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.presentation.loans.Correction
import com.youssefsolh.personalwallet.presentation.loans.LoanActions
import com.youssefsolh.personalwallet.presentation.loans.LoanContent
import com.youssefsolh.personalwallet.presentation.loans.LoanFormActions
import com.youssefsolh.personalwallet.presentation.loans.LoanFormContent
import com.youssefsolh.personalwallet.presentation.loans.LoanFormUiState
import com.youssefsolh.personalwallet.presentation.loans.LoanPaymentActions
import com.youssefsolh.personalwallet.presentation.loans.LoanPaymentContent
import com.youssefsolh.personalwallet.presentation.loans.LoanPaymentUiState
import com.youssefsolh.personalwallet.presentation.loans.LoanUiState
import com.youssefsolh.personalwallet.presentation.loans.LoansContent
import com.youssefsolh.personalwallet.presentation.loans.LoansUiState
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.worth.BelongingActions
import com.youssefsolh.personalwallet.presentation.worth.BelongingContent
import com.youssefsolh.personalwallet.presentation.worth.BelongingFormActions
import com.youssefsolh.personalwallet.presentation.worth.BelongingFormContent
import com.youssefsolh.personalwallet.presentation.worth.BelongingFormUiState
import com.youssefsolh.personalwallet.presentation.worth.BelongingUiState
import com.youssefsolh.personalwallet.presentation.worth.LoansPart
import com.youssefsolh.personalwallet.presentation.worth.NewValue
import com.youssefsolh.personalwallet.presentation.worth.WorthContent
import com.youssefsolh.personalwallet.presentation.worth.WorthLine
import com.youssefsolh.personalwallet.presentation.worth.WorthUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** Loans, and everything the user has. */
class LoanPicturesTest : ScreenPictures() {

    private val samples = LoanSamples()
    private val arabic = LoanSamples(isArabic = true)

    private fun list(state: LoansUiState): @Composable () -> Unit = { LoansContent(state, onNavigateBack = {}, onAdd = {}, onOpen = {}, onRetry = {}) }
    private fun loan(state: LoanUiState, withPlan: Boolean = false): @Composable () -> Unit = { LoanContent(state, LoanActions(), startsWithPlan = withPlan) }
    private fun form(state: LoanFormUiState): @Composable () -> Unit = { LoanFormContent(state, LoanFormActions(), onChooseCurrency = {}, onNavigateBack = {}) }
    private fun payment(state: LoanPaymentUiState): @Composable () -> Unit = { LoanPaymentContent(state, LoanPaymentActions(), onNavigateBack = {}) }
    private fun worth(state: WorthUiState, asTable: Boolean = false): @Composable () -> Unit =
        { WorthContent(state, onNavigateBack = {}, onAdd = {}, onOpen = { _, _ -> }, onRetry = {}, startsWithTable = asTable) }
    private fun thing(state: BelongingUiState): @Composable () -> Unit = { BelongingContent(state, BelongingActions()) }
    private fun thingForm(state: BelongingFormUiState): @Composable () -> Unit =
        { BelongingFormContent(state, BelongingFormActions(), onChooseCurrency = {}, onNavigateBack = {}) }

    @Test
    fun loans() = capture("loans", list(samples.list))

    @Test
    fun loansInArabic() = captureArabic("loans", list(arabic.list))

    @Test
    fun loansInLargeText() = captureLargeText("loans", list(samples.list))

    @Test
    fun noLoans() = capture("loans_empty", list(LoansUiState(isLoading = false)))

    @Test
    @Config(qualifiers = "+h1700dp")
    fun loan() = capture("loan", loan(samples.pageWithMore))

    @Test
    @Config(qualifiers = "+h1700dp")
    fun loanInArabic() = captureArabic("loan", loan(arabic.pageWithMore))

    @Test
    @Config(qualifiers = "+h2900dp")
    fun loanInLargeText() = captureLargeText("loan", loan(samples.page))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun loanWithPlan() = capture("loan_plan", loan(samples.page, withPlan = true))

    @Test
    fun newLoan() = capture("loan_new", loan(samples.new))

    @Test
    fun newLoanInArabic() = captureArabic("loan_new", loan(arabic.new))

    @Test
    fun loanPaidOff() = capture("loan_paid_off", loan(samples.paidOff))

    @Test
    fun loanCorrection() = capture("loan_correction", loan(samples.page.copy(correction = Correction("10700"))))

    @Test
    @Config(qualifiers = "+w900dp-h700dp-land")
    fun loanOnATablet() = capture("loan_tablet", loan(samples.page))

    @Test
    @Config(qualifiers = "+h1500dp")
    fun form() = capture("loan_form", form(samples.form))

    @Test
    @Config(qualifiers = "+h1500dp")
    fun formInArabic() = captureArabic("loan_form", form(arabic.form))

    @Test
    @Config(qualifiers = "+h2900dp")
    fun formInLargeText() = captureLargeText("loan_form", form(samples.form))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun formWithSmallerPayments() = capture("loan_form_principal", form(samples.form.copy(kind = LoanKind.EQUAL_PRINCIPAL, preview = null, walletId = null)))

    @Test
    fun payment() = capture("loan_payment", payment(samples.payment))

    @Test
    fun paymentInArabic() = captureArabic("loan_payment", payment(arabic.payment))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun paymentInLargeText() = captureLargeText("loan_payment", payment(samples.payment))

    @Test
    fun extraPayment() = capture("loan_payment_extra", payment(samples.payment.copy(isExtra = true, amount = "500", dueDay = null)))

    @Test
    fun answeredPayment() = capture("loan_payment_answered", payment(samples.payment.copy(dueDay = 1)))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun loanWithoutAWallet() = capture("loan_left_out", loan(samples.withoutWallet))

    @Test
    @Config(qualifiers = "+h1500dp")
    fun worth() = capture("worth", worth(samples.worth))

    @Test
    @Config(qualifiers = "+h1500dp")
    fun worthInArabic() = captureArabic("worth", worth(arabic.worth))

    @Test
    @Config(qualifiers = "+h2500dp")
    fun worthInLargeText() = captureLargeText("worth", worth(samples.worth))

    @Test
    @Config(qualifiers = "+h1500dp")
    fun worthAsTable() = capture("worth_table", worth(samples.worth, asTable = true))

    @Test
    @Config(qualifiers = "+w900dp-h700dp-land")
    fun worthOnATablet() = capture("worth_tablet", worth(samples.worth))

    @Test
    fun worthHidden() = hidden { capture("worth_hidden", worth(samples.worth)) }

    /** HiddenAmountsTest walks through the pages. A dialog with a field in it never comes to rest there, so these two are drawn. */
    @Test
    fun correctionHidden() = hidden { capture("loan_correction_hidden", loan(samples.page.copy(correction = Correction("")))) }

    @Test
    fun newValueHidden() =
        hidden { capture("belonging_value_hidden", thing(samples.belonging.copy(newValue = NewValue(text = "1310", day = samples.belonging.today)))) }

    private fun hidden(draw: () -> Unit) {
        areAmountsHidden = true
        try {
            draw()
        } finally {
            areAmountsHidden = false
        }
    }

    @Test
    fun belonging() = capture("belonging", thing(samples.belonging))

    @Test
    fun belongingInArabic() = captureArabic("belonging", thing(arabic.belonging))

    @Test
    fun belongingInLargeText() = captureLargeText("belonging", thing(samples.belonging))

    @Test
    fun newValue() = capture("belonging_value", thing(samples.belonging.copy(newValue = NewValue(text = "1310", day = samples.belonging.today))))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun belongingForm() = capture("belonging_form", thingForm(samples.belongingForm))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun belongingFormInArabic() = captureArabic("belonging_form", thingForm(arabic.belongingForm))

    @Test
    @Config(qualifiers = "+h1900dp")
    fun belongingFormInLargeText() = captureLargeText("belonging_form", thingForm(samples.belongingForm))

    /** Their part of the Planning tab: with loans, and for somebody without any. */
    @Test
    fun planningParts() = capture("loans_planning") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LoansPart(samples.list, onOpen = {})
            LoansPart(LoansUiState(isLoading = false), onOpen = {})
            WorthLine(onOpen = {})
        }
    }
}
