package com.youssefsolh.personalwallet.presentation.goals

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.ObserveGoalsUseCase
import com.youssefsolh.personalwallet.presentation.home.HomeNotice
import com.youssefsolh.personalwallet.presentation.home.HomeNoticeSource
import com.youssefsolh.personalwallet.presentation.ui.common.nameText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * Tells on Home that a goal has been reached, once for each goal: a recurring transfer may have
 * brought the last part while nobody was looking.
 */
class GoalReachedNotice @Inject constructor(
    private val observeGoals: ObserveGoalsUseCase,
    private val settings: DataStore<Preferences>
) : HomeNoticeSource {

    override fun observe(): Flow<HomeNotice?> = combine(observeGoals(withPlans = false), settings.data) { overview, preferences ->
        val told = preferences[TOLD].orEmpty()
        overview.open.firstOrNull { it.isReached && it.id !in told }?.let { goal ->
            HomeNotice(
                importance = HomeNotice.Importance.HINT,
                title = uiText(R.string.goal_reached),
                text = uiText(R.string.goal_notice_text, goal.wallet.nameText),
                actionLabel = uiText(R.string.goal_notice_action),
                destination = GoalRoute(goal.id)
            )
        }
    }.distinctUntilChanged()

    /** Only what is reached now is kept, so a goal that needs money again can be told about again. */
    override suspend fun onDismissed() {
        val reached = observeGoals(withPlans = false).first().open.filter { it.isReached }.map { it.id }.toSet()
        settings.edit { preferences ->
            val told = preferences[TOLD].orEmpty()
            // One notice at a time is shown, so one at a time is told
            val shown = reached.firstOrNull { it !in told }
            preferences[TOLD] = told.intersect(reached) + setOfNotNull(shown)
        }
    }

    private companion object {
        val TOLD = stringSetPreferencesKey("goals_told_as_reached")
    }
}
