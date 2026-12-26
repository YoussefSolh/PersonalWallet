package com.youssefsolh.personalwallet.presentation.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.loans.LoanOverview
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.ui.common.asButton
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.common.formatNumber
import com.youssefsolh.personalwallet.presentation.ui.common.markedWhileOpen
import com.youssefsolh.personalwallet.presentation.ui.common.opening
import com.youssefsolh.personalwallet.presentation.worth.momentOf
import java.math.BigDecimal
import java.math.RoundingMode

/** One loan in a list: what is left of it, and when the next payment is due. */
@Composable
internal fun LoanCard(loan: LoanOverview, today: Long, onClick: () -> Unit) {
    Card(onClick = opening(loan.id, onClick), modifier = Modifier.fillMaxWidth().asButton()) {
        Column(
            modifier = Modifier.fillMaxWidth().markedWhileOpen(loan.id).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val quiet = MaterialTheme.colorScheme.onSurfaceVariant
            Text(text = loan.standing.loan.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (loan.standing.isPaidOff) {
                Text(text = stringResource(R.string.loan_paid_off), style = MaterialTheme.typography.bodyMedium, color = quiet)
            } else {
                Text(text = stringResource(R.string.loan_left, formatMoney(loan.standing.owed, loan.unit)), style = MaterialTheme.typography.bodyLarge)
                LoanBar(loan, modifier = Modifier.padding(vertical = 4.dp))
                NextPayment(loan, today)
            }
        }
    }
}

/** "Due on Jan 31, 2026 · about $172.55" */
@Composable
internal fun NextPayment(loan: LoanOverview, today: Long) {
    val next = loan.standing.next ?: return
    val daysLeft = (next.day - today).toInt()
    Text(
        text = listOf(dueText(momentOf(next.day), daysLeft).asString(), about(next.total, loan)).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium,
        color = when {
            daysLeft < 0 -> MaterialTheme.colorScheme.error
            daysLeft == 0 -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    )
}

@Composable
internal fun about(amount: BigDecimal, loan: LoanOverview): String = stringResource(R.string.forecast_about, formatMoney(amount, loan.unit))

@Composable
internal fun LoanBar(loan: LoanOverview, modifier: Modifier = Modifier) = LinearProgressIndicator(
    progress = { loan.standing.progress },
    // The text next to it says the same in words
    modifier = modifier.fillMaxWidth().height(8.dp).clearAndSetSemantics { },
    drawStopIndicator = {}
)

/** A yearly rate. One that [isEstimated] has more decimals than anybody needs to read. */
internal fun formatRateOf(percent: BigDecimal, isEstimated: Boolean): String =
    formatNumber(if (isEstimated) percent.setScale(2, RoundingMode.HALF_UP) else percent)
