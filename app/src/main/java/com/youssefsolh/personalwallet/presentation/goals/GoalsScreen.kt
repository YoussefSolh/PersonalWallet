package com.youssefsolh.personalwallet.presentation.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.GoalsOverview
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.WithoutRateNote
import com.youssefsolh.personalwallet.presentation.ui.common.asString

@Composable
fun GoalsScreen(
    onNavigateBack: () -> Unit,
    onAddGoal: () -> Unit,
    onOpenGoal: (goalId: String) -> Unit,
    viewModel: GoalsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    GoalsContent(
        state = state,
        onNavigateBack = onNavigateBack,
        onAddGoal = onAddGoal,
        onOpenGoal = onOpenGoal,
        onRetry = viewModel::refresh
    )
}

/** The savings goals, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalsContent(
    state: GoalsUiState,
    onNavigateBack: () -> Unit,
    onAddGoal: () -> Unit,
    onOpenGoal: (goalId: String) -> Unit,
    onRetry: () -> Unit
) {
    val overview = state.overview
    var showFinished by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.goals_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = {
            if (!state.isLoading && state.loadError == null) {
                AddButton(label = stringResource(R.string.goal_add), onClick = onAddGoal)
            }
        }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(
                message = state.loadError.asString(),
                modifier = Modifier.padding(padding),
                onRetry = onRetry
            )

            state.isLoading -> LoadingState(Modifier.padding(padding))

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (overview.open.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = Icons.Default.Savings,
                            title = stringResource(R.string.goals_empty_title),
                            message = stringResource(R.string.goals_empty_message)
                        )
                    }
                } else {
                    item(key = "sum") { PutAsideCard(overview) }
                    items(overview.open, key = { it.id }) { goal ->
                        GoalCard(goal, onClick = { onOpenGoal(goal.id) })
                    }
                }
                if (overview.finished.isNotEmpty()) {
                    item(key = "finished") {
                        // At the start, because the floating button is at the end
                        Box(modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { showFinished = !showFinished }) {
                                Text(
                                    if (showFinished) {
                                        stringResource(R.string.goals_hide_finished)
                                    } else {
                                        pluralStringResource(
                                            R.plurals.goals_show_finished, overview.finished.size, overview.finished.size
                                        )
                                    }
                                )
                            }
                        }
                    }
                    if (showFinished) {
                        items(overview.finished, key = { it.id }) { goal ->
                            GoalCard(goal, onClick = { onOpenGoal(goal.id) })
                        }
                    }
                }
            }
        }
    }
}

/** What is in all goals together. */
@Composable
private fun PutAsideCard(overview: GoalsOverview) {
    val currency = overview.defaultCurrency ?: return
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .semantics(mergeDescendants = true) { }
        ) {
            Text(text = stringResource(R.string.goals_put_aside), style = MaterialTheme.typography.titleSmall)
            Text(
                text = currency.money(overview.putAside),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            if (overview.isConverted) {
                Text(
                    text = stringResource(R.string.dashboard_total_balance_in, currency.code),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            WithoutRateNote(
                names = overview.leftOut.map { "${it.name} (${it.wallet.currency})" },
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}
