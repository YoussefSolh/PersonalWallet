package com.youssefsolh.personalwallet.presentation.worth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.loans.AddLoanRoute
import com.youssefsolh.personalwallet.presentation.loans.LoanCard
import com.youssefsolh.personalwallet.presentation.loans.LoanRoute
import com.youssefsolh.personalwallet.presentation.loans.LoansRoute
import com.youssefsolh.personalwallet.presentation.loans.LoansUiState
import com.youssefsolh.personalwallet.presentation.planning.PartHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening

private const val MOST_LOANS = 2

/** The loans on the Planning tab: those that are due next, or one line for somebody who has none. */
@Composable
fun LoansPart(state: LoansUiState, onOpen: (route: Any) -> Unit) {
    if (state.isLoading || state.loadError != null) return
    if (state.loans.isEmpty()) {
        LineCard(stringResource(R.string.loans_title), stringResource(R.string.loans_line), key = "loans", onOpen = { onOpen(AddLoanRoute) })
    } else if (state.open.isEmpty()) {
        LineCard(stringResource(R.string.loans_title), stringResource(R.string.loans_all_paid_off), key = "loans", onOpen = { onOpen(LoansRoute) })
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PartHeading(stringResource(R.string.loans_title), onShowAll = { onOpen(LoansRoute) })
            state.open.take(MOST_LOANS).forEach { LoanCard(it, state.today, onClick = { onOpen(LoanRoute(it.id)) }) }
        }
    }
}

/** The way to everything the user has. */
@Composable
fun WorthLine(onOpen: (route: Any) -> Unit) =
    LineCard(stringResource(R.string.worth_title), stringResource(R.string.worth_line), key = "worth", onOpen = { onOpen(WorthRoute) })

@Composable
private fun LineCard(title: String, line: String, key: String, onOpen: () -> Unit) =
    Card(onClick = opening(key, onOpen), modifier = Modifier.fillMaxWidth().asButton()) {
        Column(modifier = Modifier.fillMaxWidth().markedWhileOpen(key).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge)
            Text(text = line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
