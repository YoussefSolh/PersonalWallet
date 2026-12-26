package com.youssefsolh.personalwallet.presentation.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.BackButton
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.ErrorState
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.PageList
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asString

@Composable
fun LoansScreen(onNavigateBack: () -> Unit, onAdd: () -> Unit, onOpen: (loanId: String) -> Unit, viewModel: LoansViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LoansContent(state, onNavigateBack, onAdd, onOpen, onRetry = viewModel::refresh)
}

/** All loans, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoansContent(state: LoansUiState, onNavigateBack: () -> Unit, onAdd: () -> Unit, onOpen: (loanId: String) -> Unit, onRetry: () -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.loans_title)) }, navigationIcon = { BackButton(onNavigateBack) }) },
        floatingActionButton = { if (state.loans.isNotEmpty()) AddButton(stringResource(R.string.loan_add), onAdd) }
    ) { padding ->
        val page = Modifier.padding(padding)
        when {
            state.loadError != null -> ErrorState(state.loadError.asString(), page, onRetry)

            state.isLoading -> LoadingState(page)

            state.loans.isEmpty() -> EmptyState(
                icon = R.drawable.symbol_account_balance,
                title = stringResource(R.string.loans_empty_title),
                message = stringResource(R.string.loans_empty_message),
                modifier = page,
                action = { Button(onClick = onAdd) { Text(stringResource(R.string.loan_add)) } }
            )

            else -> PageList(
                modifier = page,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.open, key = { it.id }) { LoanCard(it, state.today, onClick = { onOpen(it.id) }) }
                if (state.paidOff.isNotEmpty()) {
                    item(key = "paid_off") { SectionHeading(stringResource(R.string.loan_paid_off), Modifier.padding(top = 16.dp)) }
                    items(state.paidOff, key = { it.id }) { LoanCard(it, state.today, onClick = { onOpen(it.id) }) }
                }
            }
        }
    }
}
