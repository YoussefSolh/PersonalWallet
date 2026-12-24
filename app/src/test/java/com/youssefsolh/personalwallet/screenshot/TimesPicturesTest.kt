package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringContent
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListContent
import com.youssefsolh.personalwallet.presentation.viewmodel.EditRecurringUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** Recurring transactions that run a number of times. */
class TimesPicturesTest : ScreenPictures() {

    @Composable
    private fun Form(state: EditRecurringUiState) =
        EditRecurringContent(state = state, actions = EditRecurringActions(), onNavigateBack = {})

    @Test
    @Config(qualifiers = "+h1000dp")
    fun form() = capture("times_form") { Form(TimesSamples.edit) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun formInArabic() = captureArabic("times_form") { Form(TimesSamples.edit) }

    @Test
    @Config(qualifiers = "+h1800dp")
    fun formInLargeText() = captureLargeText("times_form") { Form(TimesSamples.edit) }

    @Test
    @Config(qualifiers = "+h1000dp")
    fun formWithALastDay() = capture("times_until_day") { Form(TimesSamples.untilDay) }

    @Composable
    private fun List() = RecurringListContent(state = TimesSamples.list, actions = RecurringListActions(), onNavigateBack = {})

    @Test
    fun list() = capture("times_list") { List() }

    @Test
    fun listInArabic() = captureArabic("times_list") { List() }

    @Test
    fun listInLargeText() = captureLargeText("times_list") { List() }
}
