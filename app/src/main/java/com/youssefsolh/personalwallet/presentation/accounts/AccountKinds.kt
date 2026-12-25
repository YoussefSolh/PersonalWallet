package com.youssefsolh.personalwallet.presentation.accounts

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.AccountType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.isCard
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountAvatar
import com.youssefsolh.personalwallet.presentation.ui.icons.AccountIcon

/** What a new wallet can be, in the order in which it is offered. A debit card is none: it leads to a form of its own. */
enum class AccountKind(val icon: AccountIcon, val type: AccountType?, @param:StringRes val title: Int, @param:StringRes val about: Int) {
    CASH(AccountIcon.CASH, AccountType.CASH, R.string.account_cash, R.string.account_cash_about),
    BANK(AccountIcon.BANK, AccountType.BANK, R.string.account_bank, R.string.account_bank_about),
    DEBIT_CARD(AccountIcon.DEBIT_CARD, null, R.string.debit_card_title, R.string.debit_card_about),
    CREDIT_CARD(AccountIcon.CREDIT_CARD, null, R.string.card_title, R.string.account_credit_card_about),
    SAVINGS_ACCOUNT(AccountIcon.SAVINGS_ACCOUNT, AccountType.SAVINGS_ACCOUNT, R.string.account_savings, R.string.account_savings_about),
    PREPAID_CARD(AccountIcon.PREPAID_CARD, AccountType.PREPAID_CARD, R.string.account_prepaid, R.string.account_prepaid_about),
    E_WALLET(AccountIcon.E_WALLET, AccountType.E_WALLET, R.string.account_e_wallet, R.string.account_e_wallet_about),
    OTHER(AccountIcon.OTHER, AccountType.OTHER, R.string.account_other, R.string.account_other_about);

    companion object {
        fun of(type: AccountType?): AccountKind? = if (type == null) null else entries.first { it.type == type }

        /** Null for a savings goal, and as long as the user has not said it. */
        fun of(wallet: Wallet): AccountKind? = when {
            wallet.isGoal -> null
            wallet.isCard -> CREDIT_CARD
            else -> of(wallet.accountType)
        }
    }
}

/** The icon of a wallet in a list. */
val Wallet.accountIcon: AccountIcon get() = if (isGoal) AccountIcon.GOAL else AccountKind.of(this)?.icon ?: AccountIcon.OTHER

/** All kinds with a sentence about each. */
@Composable
fun KindChoice(selected: AccountKind?, onChosen: (AccountKind) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    AccountKind.entries.forEach { kind ->
        val isSelected = kind == selected
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(selected = isSelected, role = Role.Button, onClick = { onChosen(kind) }),
            colors = if (isSelected) {
                CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
            } else {
                CardDefaults.cardColors()
            }
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                AccountAvatar(kind.icon)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(kind.title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(kind.about), style = MaterialTheme.typography.bodyMedium)
                }
                if (isSelected) Icon(painterResource(R.drawable.symbol_check), contentDescription = null)
            }
        }
    }
}
