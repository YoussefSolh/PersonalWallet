package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.domain.usecase.GoalsOverview
import com.youssefsolh.personalwallet.presentation.goals.GoalActions
import com.youssefsolh.personalwallet.presentation.goals.GoalContent
import com.youssefsolh.personalwallet.presentation.goals.GoalFormActions
import com.youssefsolh.personalwallet.presentation.goals.GoalFormContent
import com.youssefsolh.personalwallet.presentation.goals.GoalFormUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyActions
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyContent
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalNavigation
import com.youssefsolh.personalwallet.presentation.goals.GoalUiState
import com.youssefsolh.personalwallet.presentation.goals.GoalsContent
import com.youssefsolh.personalwallet.presentation.goals.GoalsSummary
import com.youssefsolh.personalwallet.presentation.goals.GoalsUiState
import com.youssefsolh.personalwallet.screenshot.GoalSampleData.inArabic
import com.youssefsolh.personalwallet.ui.theme.LocalDrawnIcons
import org.junit.Test
import org.robolectric.annotation.Config

/** The screens of the savings goals. See [ScreenshotTest] for how the pictures are compared and accepted. */
class GoalPicturesTest : ScreenPictures() {

    private fun list(state: GoalsUiState): @Composable () -> Unit = {
        GoalsContent(state = state, onNavigateBack = {}, onAddGoal = {}, onOpenGoal = {}, onRetry = {})
    }

    private fun goal(state: GoalUiState): @Composable () -> Unit = {
        GoalContent(state = state, actions = GoalActions(), navigation = GoalNavigation())
    }

    private fun form(state: GoalFormUiState): @Composable () -> Unit = {
        GoalFormContent(state = state, actions = GoalFormActions(), onChooseCurrency = {}, onNavigateBack = {})
    }

    private fun money(state: GoalMoneyUiState): @Composable () -> Unit = {
        GoalMoneyContent(state = state, actions = GoalMoneyActions(), onNavigateBack = {}, onAddWallet = {})
    }

    @Test
    fun list() = capture("goals", list(GoalSampleData.list))

    @Test
    fun listInArabic() = captureArabic("goals", list(GoalSampleData.list.inArabic()))

    @Test
    fun listWithLargeText() = captureLargeText("goals", list(GoalSampleData.list))

    @Test
    fun empty() = capture("goals_empty", list(GoalSampleData.empty))

    @Test
    fun emptyInArabic() = captureArabic("goals_empty", list(GoalSampleData.empty))

    @Test
    fun emptyWithLargeText() = captureLargeText("goals_empty", list(GoalSampleData.empty))

    /** Tall enough to show the whole history. */
    @Test
    @Config(qualifiers = "+h1100dp")
    fun goal() = capture("goal", goal(GoalSampleData.detail))

    @Test
    @Config(qualifiers = "+h1100dp")
    fun goalInArabic() = captureArabic("goal", goal(GoalSampleData.detail.inArabic()))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun goalWithLargeText() = captureLargeText("goal", goal(GoalSampleData.detail))

    @Test
    @Config(qualifiers = "+h1100dp")
    fun goalWithEmoji() = capture("goal_emoji") {
        CompositionLocalProvider(LocalDrawnIcons provides false) { goal(GoalSampleData.detail)() }
    }

    @Test
    fun reached() = capture("goal_reached", goal(GoalSampleData.reached))

    @Test
    fun reachedInArabic() = captureArabic("goal_reached", goal(GoalSampleData.reached.inArabic()))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun reachedWithLargeText() = captureLargeText("goal_reached", goal(GoalSampleData.reached))

    @Test
    fun finished() = capture("goal_finished", goal(GoalSampleData.finished))

    @Test
    fun form() = capture("goal_form", form(GoalSampleData.form))

    @Test
    fun formInArabic() = captureArabic("goal_form", form(GoalSampleData.form))

    @Test
    @Config(qualifiers = "+h1300dp")
    fun formWithLargeText() = captureLargeText("goal_form", form(GoalSampleData.form))

    @Test
    fun putAside() = capture("goal_put_aside", money(GoalSampleData.putAside))

    @Test
    fun regularly() = capture("goal_regularly", money(GoalSampleData.regularly))

    /** As another screen shows them: with goals, and with the invitation to add the first one. */
    @Test
    @Config(qualifiers = "+h1000dp")
    fun summary() = capture("goals_summary") {
        Column(modifier = Modifier.padding(16.dp)) {
            GoalsSummary(GoalSampleData.overview, onOpenGoal = {}, onOpenGoals = {})
            GoalsSummary(GoalsOverview(), onOpenGoal = {}, onOpenGoals = {}, onAddGoal = {})
        }
    }
}
