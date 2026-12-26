package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsContent
import com.youssefsolh.personalwallet.presentation.shortfall.ShortfallsUiState
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsActions
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsContent
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsLine
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsUiState
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringContent
import org.junit.Test
import org.robolectric.annotation.Config

/** Money that runs short, and the subscriptions. */
class SoonPicturesTest : ScreenPictures() {

    @Composable
    private fun Shortfalls(state: ShortfallsUiState = SoonSamples.shortfalls) = ShortfallsContent(state, onNavigateBack = {}, onOpen = {}, onRetry = {})

    @Test
    @Config(qualifiers = "+h1300dp")
    fun shortfalls() = capture("shortfalls") { Shortfalls() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun shortfallsInArabic() = captureArabic("shortfalls") { Shortfalls() }

    @Test
    @Config(qualifiers = "+h2600dp")
    fun shortfallsInLargeText() = captureLargeText("shortfalls") { Shortfalls() }

    @Test
    fun noShortfalls() = capture("shortfalls_none") { Shortfalls(SoonSamples.noShortfalls) }

    @Test
    fun belowZeroAlready() = capture("shortfalls_below_zero") { Shortfalls(SoonSamples.belowZero) }

    @Test
    fun belowZeroAlreadyInArabic() = captureArabic("shortfalls_below_zero") { Shortfalls(SoonSamples.belowZero) }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun belowZeroAlreadyInLargeText() = captureLargeText("shortfalls_below_zero") { Shortfalls(SoonSamples.belowZero) }

    @Test
    fun afterLongTime() = capture("shortfalls_unknown") { Shortfalls(SoonSamples.unknown) }

    @Test
    fun afterLongTimeInArabic() = captureArabic("shortfalls_unknown") { Shortfalls(SoonSamples.unknown) }

    @Test
    @Config(qualifiers = "+h1500dp")
    fun afterLongTimeInLargeText() = captureLargeText("shortfalls_unknown") { Shortfalls(SoonSamples.unknown) }

    @Composable
    private fun Subscriptions(state: SubscriptionsUiState = SoonSamples.subscriptions) =
        SubscriptionsContent(state, SubscriptionsActions(), onNavigateBack = {})

    @Test
    @Config(qualifiers = "+h1600dp")
    fun subscriptions() = capture("subscriptions") { Subscriptions() }

    @Test
    @Config(qualifiers = "+h1600dp")
    fun subscriptionsInArabic() = captureArabic("subscriptions") { Subscriptions() }

    @Test
    @Config(qualifiers = "+h3200dp")
    fun subscriptionsInLargeText() = captureLargeText("subscriptions") { Subscriptions() }

    @Test
    @Config(qualifiers = "+w840dp-h1100dp")
    fun subscriptionsOnATablet() = capture("subscriptions_tablet") { Subscriptions() }

    @Test
    fun noSubscriptions() = capture("subscriptions_none") { Subscriptions(SoonSamples.noSubscriptions) }

    @Test
    fun hidden() {
        areAmountsHidden = true
        try {
            capture("shortfalls_hidden") { Shortfalls() }
        } finally {
            areAmountsHidden = false
        }
    }

    @Composable
    private fun Form() = EditRecurringContent(
        state = PlanningSampleData.editRecurring.copy(isSubscription = true, trialEndsOn = SoonSamples.trial.trialEndsOn),
        actions = EditRecurringActions(), onNavigateBack = {}
    )

    @Test
    @Config(qualifiers = "+h1200dp")
    fun form() = capture("edit_recurring_subscription") { Form() }

    @Test
    @Config(qualifiers = "+h1200dp")
    fun formInArabic() = captureArabic("edit_recurring_subscription") { Form() }

    @Test
    @Config(qualifiers = "+h2200dp")
    fun formInLargeText() = captureLargeText("edit_recurring_subscription") { Form() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun planning() = capture("planning_subscriptions") {
        PlanningContent(
            state = PlanningSampleData.planning, onOpen = {},
            subscriptions = { SubscriptionsLine(checkNotNull(SoonSamples.subscriptions.subscriptions), onOpen = {}) }
        )
    }
}
