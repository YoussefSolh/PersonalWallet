package com.youssefsolh.personalwallet.presentation.cards

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.usecase.CardOverview
import com.youssefsolh.personalwallet.domain.usecase.CardPurchase
import com.youssefsolh.personalwallet.domain.util.CardBill
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.goals.money
import com.youssefsolh.personalwallet.presentation.home.FittingText
import com.youssefsolh.personalwallet.presentation.planning.dueText
import com.youssefsolh.personalwallet.presentation.planning.ruleName
import com.youssefsolh.personalwallet.presentation.times.timesLines
import com.youssefsolh.personalwallet.presentation.ui.common.ConfirmDialog
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate
import java.math.BigDecimal

/** What the page of a credit card can ask for. */
class CardActions(
    val onPay: () -> Unit = {},
    /** Opens the form of the wallet, where the days of the bills are. */
    val onEdit: () -> Unit = {},
    val onOpenPurchase: (ruleId: String) -> Unit = {},
    val onPayOff: (CardPurchase) -> Unit = {}
)

/** How the card stands, above the transactions on its page: what is owed, the bills, and the instalments. */
@Composable
fun CardPart(overview: CardOverview, actions: CardActions, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OwedCard(overview)
        Bills(overview, actions)
        if (overview.purchases.isNotEmpty()) Purchases(overview, actions)
    }
}

@Composable
private fun OwedCard(overview: CardOverview) {
    val card = overview.card
    val standing = overview.standing
    val hasCredit = standing.credit.signum() > 0
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .semantics(mergeDescendants = true) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(if (hasCredit) R.string.card_credit else R.string.debt_you_owe),
                style = MaterialTheme.typography.titleSmall
            )
            FittingText(
                text = card.money(if (hasCredit) standing.credit else standing.owed),
                style = MaterialTheme.typography.headlineLarge
            )
            Text(text = card.currency, style = MaterialTheme.typography.bodyMedium)
            availableText(overview)?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
            if (!card.isInTotal) {
                Text(text = stringResource(R.string.wallet_not_in_total), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun availableText(overview: CardOverview): String? {
    val limit = overview.card.creditLimit ?: return null
    val available = overview.available ?: return null
    val isOver = available.signum() < 0
    return stringResource(
        if (isOver) R.string.card_over_limit else R.string.card_available,
        overview.card.money(available.abs()),
        overview.card.money(limit)
    )
}

@Composable
private fun Bills(overview: CardOverview, actions: CardActions) {
    val standing = overview.standing
    val last = standing.last
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (last != null) LastBill(overview, last)
            standing.running?.let { running ->
                Part(stringResource(R.string.card_next_bill, dayText(running.closingDay)), overview.card.money(running.spent)) {
                    running.dueDay?.let { QuietText(stringResource(R.string.bill_due_on, dayText(it))) }
                }
            }
            if (overview.card.statementDay == null || overview.card.dueDay == null) {
                QuietText(stringResource(R.string.card_no_days))
                TextButton(onClick = actions.onEdit, contentPadding = PaddingValues(vertical = 8.dp)) { Text(stringResource(R.string.card_add_days)) }
            }
            if (standing.toPay.signum() > 0) {
                Button(
                    onClick = actions.onPay,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(stringResource(if (standing.due.signum() > 0) R.string.card_pay_bill else R.string.card_pay))
                }
            }
        }
    }
}

/** The last bill the bank has made: how much it was, what is still open, and until when. */
@Composable
private fun LastBill(overview: CardOverview, bill: CardBill) {
    val card = overview.card
    val today = overview.standing.today
    Part(stringResource(R.string.card_bill_of, dayText(bill.closingDay)), card.money(bill.spent)) {
        when {
            bill.isPaid -> if (bill.spent.signum() > 0) QuietText(stringResource(R.string.card_bill_paid))
            else -> {
                if (bill.open < bill.spent) QuietText(stringResource(R.string.card_bill_open, card.money(bill.open)))
                bill.dueDay?.let { due ->
                    Text(
                        text = dueText(LocalDays.start(due), (due - today).toInt()).asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (bill.isOverdue(today)) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        val before = overview.standing.older.fold(BigDecimal.ZERO) { sum, older -> sum + older.open }
        if (before.signum() > 0) {
            Text(
                text = stringResource(R.string.card_older_open, card.money(before)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

/** A title with its amount, and below it what there is to say about it. Read out as one. */
@Composable
private fun Part(title: String, amount: String, details: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
    ) {
        Text(text = title, style = MaterialTheme.typography.titleSmall)
        Text(text = amount, style = MaterialTheme.typography.titleLarge)
        details()
    }
}

@Composable
private fun Purchases(overview: CardOverview, actions: CardActions) {
    var payingOff by rememberSaveable { mutableStateOf<String?>(null) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            SectionHeading(stringResource(R.string.card_instalments), Modifier.padding(horizontal = 20.dp))
            overview.purchases.forEach { purchase ->
                val name = ruleName(purchase.rule, purchase.category, toWallet = null).asString()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { actions.onOpenPurchase(purchase.rule.id) }
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    Text(text = name, style = MaterialTheme.typography.bodyLarge)
                    timesLines(purchase.rule, overview.card.unit).forEach { QuietText(it) }
                    QuietText(
                        if (purchase.rule.isPaused) {
                            stringResource(R.string.recurring_paused)
                        } else {
                            stringResource(R.string.recurring_next, formatDate(purchase.rule.nextDate))
                        }
                    )
                }
                val payOff = stringResource(R.string.card_pay_off)
                TextButton(
                    onClick = { payingOff = purchase.rule.id },
                    // Several of them would all be called the same
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .semantics { contentDescription = "$payOff: $name" }
                ) { Text(payOff) }
            }
        }
    }
    overview.purchases.firstOrNull { it.rule.id == payingOff }?.let { purchase ->
        ConfirmDialog(
            title = stringResource(R.string.card_pay_off),
            message = stringResource(R.string.card_pay_off_message, overview.card.money(purchase.toCome)),
            confirmLabel = stringResource(R.string.action_add),
            onConfirm = {
                payingOff = null
                actions.onPayOff(purchase)
            },
            onDismiss = { payingOff = null }
        )
    }
}

@Composable
private fun QuietText(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

internal fun dayText(day: Long): String = formatDate(LocalDays.start(day))
