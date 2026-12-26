package com.youssefsolh.personalwallet.presentation.accounts

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.Wallet

/** "Bank account – Visa debit", or just the wallet. */
@Composable
fun walletAndCard(wallet: String, card: String?): String =
    if (card == null) wallet else stringResource(R.string.debit_card_of_account, wallet, card)

/** A debit card in a menu of wallets. It stands a little to the side below its account, and is read out with it. */
@Composable
fun DebitCardItem(card: DebitCard, account: Wallet, isSelected: Boolean, onClick: () -> Unit) {
    val spoken = walletAndCard(account.name, card.name)
    DropdownMenuItem(
        text = { Text(card.name, Modifier.semantics { contentDescription = spoken }) },
        leadingIcon = {
            Icon(painterResource(R.drawable.symbol_payment_card), contentDescription = null, modifier = Modifier.padding(start = 12.dp).size(24.dp))
        },
        trailingIcon = if (isSelected) {
            { Icon(painterResource(R.drawable.symbol_check), contentDescription = null) }
        } else {
            null
        },
        onClick = onClick
    )
}
