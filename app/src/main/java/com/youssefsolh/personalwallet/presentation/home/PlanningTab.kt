package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.presentation.circles.AddCircleRoute
import com.youssefsolh.personalwallet.presentation.circles.CircleRoute
import com.youssefsolh.personalwallet.presentation.circles.CirclesRoute
import com.youssefsolh.personalwallet.presentation.circles.CirclesSummary
import com.youssefsolh.personalwallet.presentation.circles.CirclesViewModel
import com.youssefsolh.personalwallet.presentation.goals.AddGoalRoute
import com.youssefsolh.personalwallet.presentation.goals.GoalRoute
import com.youssefsolh.personalwallet.presentation.goals.GoalsRoute
import com.youssefsolh.personalwallet.presentation.goals.GoalsSummary
import com.youssefsolh.personalwallet.presentation.goals.GoalsViewModel
import com.youssefsolh.personalwallet.presentation.loans.LoansViewModel
import com.youssefsolh.personalwallet.presentation.planning.PlanningScreen
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsLine
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsRoute
import com.youssefsolh.personalwallet.presentation.subscriptions.SubscriptionsViewModel

import com.youssefsolh.personalwallet.presentation.worth.LoansPart
import com.youssefsolh.personalwallet.presentation.worth.WorthLine

/** The Planning tab with everything on it that belongs to other parts of the app. They don't know each other. */
@Composable
fun PlanningTab(
    onOpen: (route: Any) -> Unit,
    goalsViewModel: GoalsViewModel = hiltViewModel(),
    circlesViewModel: CirclesViewModel = hiltViewModel(),
    loansViewModel: LoansViewModel = hiltViewModel(),
    subscriptionsViewModel: SubscriptionsViewModel = hiltViewModel()
) {
    val subscriptions by subscriptionsViewModel.uiState.collectAsStateWithLifecycle()
    val goals by goalsViewModel.uiState.collectAsStateWithLifecycle()
    val circles by circlesViewModel.uiState.collectAsStateWithLifecycle()
    val loans by loansViewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        goalsViewModel.refresh()
        circlesViewModel.refresh()
        loansViewModel.refresh()
    }
    PlanningScreen(
        onOpen = onOpen,
        goals = {
            // The invitation to add a first goal is only for someone who has none
            if (!goals.isLoading && goals.loadError == null) {
                GoalsSummary(
                    overview = goals.overview,
                    onOpenGoal = { goalId -> onOpen(GoalRoute(goalId)) },
                    onOpenGoals = { onOpen(GoalsRoute) },
                    onAddGoal = { onOpen(AddGoalRoute) }
                )
            }
            CirclesSummary(
                state = circles,
                onOpen = { circleId -> onOpen(CircleRoute(circleId)) },
                onOpenAll = { onOpen(CirclesRoute) },
                onAdd = { onOpen(AddCircleRoute) }
            )
        },
        more = {
            LoansPart(loans, onOpen)
            WorthLine(onOpen)
        },
        subscriptions = { subscriptions.subscriptions?.let { SubscriptionsLine(it, onOpen = { onOpen(SubscriptionsRoute) }) } }
    )
}
