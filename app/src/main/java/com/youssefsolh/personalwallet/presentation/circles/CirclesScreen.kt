package com.youssefsolh.personalwallet.presentation.circles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.circles.CircleNews
import com.youssefsolh.personalwallet.domain.circles.newsOn
import com.youssefsolh.personalwallet.presentation.planning.PartHeading
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney

@Composable
fun CirclesScreen(
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (circleId: String) -> Unit,
    viewModel: CirclesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    CirclesContent(state, onNavigateBack, onAdd, onOpen, onRetry = viewModel::refresh)
}

/** The savings circles, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CirclesContent(
    state: CirclesUiState,
    onNavigateBack: () -> Unit,
    onAdd: () -> Unit,
    onOpen: (circleId: String) -> Unit,
    onRetry: () -> Unit
) {
    var showEnded by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.circles_title)) },
                navigationIcon = { BackButton(onNavigateBack) }
            )
        },
        floatingActionButton = {
            if (!state.isLoading && state.loadError == null) AddButton(label = stringResource(R.string.circle_add), onClick = onAdd)
        }
    ) { padding ->
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), Modifier.padding(padding), onRetry)

            state.isLoading -> LoadingState(Modifier.padding(padding))

            else -> PageList(
                modifier = Modifier.padding(padding),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.running.isEmpty()) {
                    item(key = "empty") {
                        EmptyState(
                            icon = R.drawable.symbol_autorenew,
                            title = stringResource(R.string.circles_empty_title),
                            message = stringResource(R.string.circles_empty_message)
                        )
                    }
                }
                items(state.running, key = { it.book.circle.id }) { CircleCard(it, state.today, onOpen) }
                if (state.ended.isNotEmpty()) {
                    item(key = "ended") {
                        // At the start, because the floating button is at the end
                        Box(modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { showEnded = !showEnded }) {
                                Text(stringResource(if (showEnded) R.string.circles_hide_ended else R.string.circles_show_ended))
                            }
                        }
                    }
                    if (showEnded) items(state.ended, key = { it.book.circle.id }) { CircleCard(it, state.today, onOpen) }
                }
            }
        }
    }
}

/** The savings circles as a part of the Planning tab. Without any there is one line and one button. */
@Composable
fun CirclesSummary(state: CirclesUiState, onOpen: (circleId: String) -> Unit, onOpenAll: () -> Unit, onAdd: () -> Unit) {
    if (state.isLoading || state.loadError != null) return
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PartHeading(stringResource(R.string.circles_title), onOpenAll.takeUnless { state.running.isEmpty() && state.ended.isEmpty() })
        if (state.running.isEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = stringResource(R.string.circles_empty_message), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onAdd, modifier = Modifier.align(Alignment.End)) { Text(stringResource(R.string.circle_add)) }
                }
            }
        }
        state.running.take(MOST).forEach { CircleCard(it, state.today, onOpen) }
    }
}

private const val MOST = 3

@Composable
private fun CircleCard(row: CircleRow, today: Long, onOpen: (circleId: String) -> Unit) {
    val book = row.book
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Card(onClick = { onOpen(book.circle.id) }, modifier = Modifier.asButton().fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(book.circle.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(book.standText(today).asString(), style = MaterialTheme.typography.bodyMedium, color = quiet)
            // What needs the user comes before what is only good to know
            val news = book.newsOn(today).firstOrNull()
            if (news != null) {
                val amount = formatMoney(news.amount, row.unit)
                Text(
                    text = when (news.kind) {
                        CircleNews.Kind.PAY_IN -> stringResource(R.string.circle_to_pay, amount)
                        CircleNews.Kind.GET_POT -> stringResource(R.string.circle_to_get, amount)
                        CircleNews.Kind.LIST -> stringResource(R.string.circle_list_open, amount)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.tertiary
                )
            } else {
                (book.turnText() ?: book.worthText(row.unit))?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}
