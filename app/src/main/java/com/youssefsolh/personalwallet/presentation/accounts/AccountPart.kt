package com.youssefsolh.personalwallet.presentation.accounts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.usecase.AccountInterest
import com.youssefsolh.personalwallet.domain.usecase.CardOfAccount
import com.youssefsolh.personalwallet.domain.util.CardExpiry
import com.youssefsolh.personalwallet.domain.util.ExpectedInterest
import com.youssefsolh.personalwallet.domain.util.lastDay
import com.youssefsolh.personalwallet.presentation.cards.dayText
import com.youssefsolh.personalwallet.presentation.ui.common.SectionHeading
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountIcon

/** What the page of an account can ask for. */
class AccountActions(
    val onEnterInterest: (ExpectedInterest) -> Unit = {},
    /** The user has entered it under another name, or it is in the balance. */
    val onInterestIsThere: (AccountInterest, ExpectedInterest) -> Unit = { _, _ -> },
    val onOpenCard: (DebitCard) -> Unit = {},
    val onAddCard: () -> Unit = {},
    /** This wallet is a debit card in truth. */
    val onIsDebitCard: () -> Unit = {}
)

/** Between the balance of an account and its transactions: its interest and its debit cards, as far as there are any. */
@Composable
fun AccountPart(details: AccountDetails, unit: MoneyUnit, actions: AccountActions, modifier: Modifier = Modifier) {
    if (details.interest == null && details.cards.isEmpty()) return
    Column(
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        details.interest?.let { InterestCard(it, actions) }
        if (details.cards.isNotEmpty()) DebitCards(details, unit, actions)
    }
}

@Composable
private fun InterestCard(interest: AccountInterest, actions: AccountActions) {
    val unit = interest.account.unit
    val next = interest.outlook.next
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            interest.outlook.toEnter?.let { due ->
                Column(Modifier.semantics(mergeDescendants = true) {}) {
                    Text(stringResource(R.string.interest_due, dayText(due.day)), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.interest_about, formatMoney(due.amount, unit)), style = MaterialTheme.typography.titleLarge)
                }
                FilledTonalButton(
                    onClick = { actions.onEnterInterest(due) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.interest_enter)) }
                TextButton(
                    onClick = { actions.onInterestIsThere(interest, due) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) { Text(stringResource(R.string.interest_is_there)) }
            }
            Column(Modifier.semantics(mergeDescendants = true) {}) {
                Text(stringResource(R.string.interest_next, dayText(next.day)), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.interest_about, formatMoney(next.amount, unit)), style = MaterialTheme.typography.titleLarge)
            }
            QuietLine(stringResource(R.string.interest_explained))
        }
    }
}

@Composable
private fun DebitCards(details: AccountDetails, unit: MoneyUnit, actions: AccountActions) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            SectionHeading(stringResource(R.string.debit_cards_title), Modifier.padding(horizontal = 20.dp))
            details.cards.forEach { CardLine(it, details.today, unit) { actions.onOpenCard(it.card) } }
            TextButton(onClick = actions.onAddCard, modifier = Modifier.padding(horizontal = 8.dp)) { Text(stringResource(R.string.debit_card_add)) }
        }
    }
}

@Composable
private fun CardLine(line: CardOfAccount, today: Long, unit: MoneyUnit, onOpen: () -> Unit) {
    val card = line.card
    val isExpired = card.isExpired(today)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AccountAvatar(AccountIcon.DEBIT_CARD, size = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(card.name, style = MaterialTheme.typography.bodyLarge)
            QuietLine(stringResource(R.string.debit_card_month, formatMoney(line.spent, unit)))
            if (!card.isActive) QuietLine(stringResource(R.string.debit_card_not_used))
            card.expiry?.let {
                Text(
                    text = stringResource(if (isExpired) R.string.debit_card_expired else R.string.debit_card_expires, CardExpiry.toText(it)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

internal fun DebitCard.isExpired(today: Long): Boolean = lastDay?.let { it < today } == true

@Composable
internal fun QuietLine(text: String) =
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
