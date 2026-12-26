package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.presentation.circles.CircleActions
import com.youssefsolh.personalwallet.presentation.circles.CircleContent
import com.youssefsolh.personalwallet.presentation.circles.CircleFormActions
import com.youssefsolh.personalwallet.presentation.circles.CircleFormContent
import com.youssefsolh.personalwallet.presentation.circles.CircleFormUiState
import com.youssefsolh.personalwallet.presentation.circles.CircleNavigation
import com.youssefsolh.personalwallet.presentation.circles.CirclePaymentActions
import com.youssefsolh.personalwallet.presentation.circles.CirclePaymentContent
import com.youssefsolh.personalwallet.presentation.circles.CirclePaymentUiState
import com.youssefsolh.personalwallet.presentation.circles.CircleUiState
import com.youssefsolh.personalwallet.presentation.circles.CirclesContent
import com.youssefsolh.personalwallet.presentation.circles.CirclesSummary
import com.youssefsolh.personalwallet.presentation.circles.CirclesUiState
import com.youssefsolh.personalwallet.presentation.circles.CorrectDialog
import com.youssefsolh.personalwallet.presentation.circles.MessageDialog
import com.youssefsolh.personalwallet.presentation.circles.MoveDialog
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsActions
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsContent
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsContent
import org.junit.Test
import org.robolectric.annotation.Config

/** The screens of the savings circles. See [ScreenshotTest] for how the pictures are compared and accepted. */
class CirclePicturesTest : ScreenPictures() {

    private fun list(state: CirclesUiState): @Composable () -> Unit = {
        CirclesContent(state, onNavigateBack = {}, onAdd = {}, onOpen = {}, onRetry = {})
    }

    private fun circle(state: CircleUiState): @Composable () -> Unit = { CircleContent(state, CircleActions(), CircleNavigation()) }

    private fun form(state: CircleFormUiState): @Composable () -> Unit = {
        CircleFormContent(state, CircleFormActions(), onChooseCurrency = {}, onNavigateBack = {})
    }

    private fun payment(state: CirclePaymentUiState): @Composable () -> Unit = { CirclePaymentContent(state, CirclePaymentActions(), onNavigateBack = {}) }

    @Test
    fun list() = capture("circles", list(CircleSampleData.list))

    @Test
    fun listInArabic() = captureArabic("circles", list(CircleSampleData.listInArabic))

    @Test
    fun listWithLargeText() = captureLargeText("circles", list(CircleSampleData.list))

    @Test
    fun empty() = capture("circles_empty", list(CircleSampleData.empty))

    /** As the Planning tab shows them: with circles, and with the invitation to add the first one. */
    @Test
    fun summary() = capture("circles_summary") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CirclesSummary(CircleSampleData.list, onOpen = {}, onOpenAll = {}, onAdd = {})
            CirclesSummary(CircleSampleData.empty, onOpen = {}, onOpenAll = {}, onAdd = {})
        }
    }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun own() = capture("circle", circle(CircleSampleData.own))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun ownInArabic() = captureArabic("circle", circle(CircleSampleData.ownInArabic))

    @Test
    @Config(qualifiers = "+h1600dp")
    fun ownWithLargeText() = captureLargeText("circle", circle(CircleSampleData.own))

    /** Tall enough to show the whole list. */
    @Test
    @Config(qualifiers = "+h2000dp")
    fun organised() = capture("circle_list", circle(CircleSampleData.organised))

    @Test
    @Config(qualifiers = "+h2000dp")
    fun organisedInArabic() = captureArabic("circle_list", circle(CircleSampleData.organisedInArabic))

    @Test
    @Config(qualifiers = "+h3000dp")
    fun organisedWithLargeText() = captureLargeText("circle_list", circle(CircleSampleData.organised))

    @Test
    @Config(qualifiers = "+w1280dp-h800dp-land-mdpi")
    fun organisedOnTablet() = capture("circle_list_tablet", circle(CircleSampleData.organised))

    @Test
    fun stopped() = capture("circle_stopped", circle(CircleSampleData.stopped))

    @Test
    @Config(qualifiers = "+h1000dp")
    fun newForm() = capture("circle_form_new", form(CircleSampleData.newForm))

    @Test
    @Config(qualifiers = "+h1700dp")
    fun form() = capture("circle_form", form(CircleSampleData.form))

    @Test
    @Config(qualifiers = "+h1700dp")
    fun formInArabic() = captureArabic("circle_form", form(CircleSampleData.formInArabic))

    @Test
    @Config(qualifiers = "+h2600dp")
    fun formWithLargeText() = captureLargeText("circle_form", form(CircleSampleData.form))

    @Test
    fun payIn() = capture("circle_pay_in", payment(CircleSampleData.payIn))

    @Test
    fun getPot() = capture("circle_get_pot", payment(CircleSampleData.getPot))

    @Test
    fun getPotInArabic() = captureArabic("circle_get_pot", payment(CircleSampleData.getPot))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun getPotWithLargeText() = captureLargeText("circle_get_pot", payment(CircleSampleData.getPot))

    // The dialogs

    private val book = CircleSampleData.organised.book!!
    private val arabicBook = CircleSampleData.organisedInArabic.book!!

    private fun move(book: CircleBook): @Composable () -> Unit = {
        MoveDialog(book, book.members.first { it.id == "c" }, CircleSampleData.organised.today, onMove = {}, onDismiss = {})
    }

    private fun correct(book: CircleBook): @Composable () -> Unit = {
        CorrectDialog(book.payments.filter { it.memberId == "c" && it.round == 4 }, CircleActions(), onClose = {})
    }

    private fun message(book: CircleBook): @Composable () -> Unit = { MessageDialog(book, round = 4, CircleSampleData.organised.unit, onClose = {}) }

    @Test
    fun move() = capture("circle_move", move(book))

    @Test
    fun moveInArabic() = captureArabic("circle_move", move(arabicBook))

    @Test
    fun moveWithLargeText() = captureLargeText("circle_move", move(book))

    @Test
    fun correct() = capture("circle_how_paid", correct(book))

    @Test
    fun correctInArabic() = captureArabic("circle_how_paid", correct(arabicBook))

    @Test
    fun correctWithLargeText() = captureLargeText("circle_how_paid", correct(book))

    @Test
    fun message() = capture("circle_message", message(book))

    @Test
    fun messageInArabic() = captureArabic("circle_message", message(arabicBook))

    @Test
    fun messageWithLargeText() = captureLargeText("circle_message", message(book))

    // Where other pages speak of savings groups

    @Test
    fun reminders() = capture("circle_reminders") {
        ReminderSettingsContent(PlanningSampleData.reminders.copy(hasCircles = true), ReminderSettingsActions(), onNavigateBack = {})
    }

    @Test
    fun nextWeeks() = capture("circle_next_weeks") { ShortfallsContent(SoonSamples.noShortfalls.copy(hasCircles = true), onNavigateBack = {}, onOpen = {}, onRetry = {}) }
}
