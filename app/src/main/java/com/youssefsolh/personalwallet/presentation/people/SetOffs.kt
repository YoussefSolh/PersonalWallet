package com.youssefsolh.personalwallet.presentation.people

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebtPayment

/**
 * The [message] before something is deleted with these [payments], and what becomes of other debts that were settled up with
 * it. What was set off before the app remembered both halves looks like any payment without a wallet, so it can only say that.
 */
@Composable
internal fun withSetOffs(message: String, payments: List<DebtPayment>): String = listOfNotNull(
    message,
    if (payments.any { it.setOffId != null }) stringResource(R.string.share_set_off_linked) else null,
    if (payments.any { it.setOffId == null && it.transactionId == null }) stringResource(R.string.share_set_off_unknown) else null
).joinToString("\n\n")
