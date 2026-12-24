package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.GoalsOverview
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading

private const val MOST = 3

/**
 * The savings goals as a part of another screen: up to three of them, the one to look at first on
 * top. Without any goals there is an invitation to add one, or nothing when [onAddGoal] is null.
 */
@Composable
fun GoalsSummary(
    overview: GoalsOverview,
    onOpenGoal: (goalId: String) -> Unit,
    onOpenGoals: () -> Unit,
    modifier: Modifier = Modifier,
    onAddGoal: (() -> Unit)? = null
) {
    if (overview.open.isEmpty() && onAddGoal == null) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeading(stringResource(R.string.goals_title))
        if (overview.open.isEmpty() && onAddGoal != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.goals_empty_message), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onAddGoal, modifier = Modifier.align(Alignment.End)) {
                        Text(stringResource(R.string.goal_add))
                    }
                }
            }
        }
        overview.open.take(MOST).forEach { goal ->
            GoalCard(goal, onClick = { onOpenGoal(goal.id) })
        }
        if (!overview.isEmpty) {
            TextButton(onClick = onOpenGoals, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.goals_show_all))
            }
        }
    }
}
