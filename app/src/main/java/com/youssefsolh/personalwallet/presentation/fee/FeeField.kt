package com.youssefsolh.personalwallet.presentation.fee

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.isGoal
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.displayName
import java.math.BigDecimal

/**
 * What a transfer out of [wallet] cost, for the forms with a transfer. Most cost nothing, so there
 * is only a button until somebody asks for the field. A savings goal pays no fees, because nothing
 * is spent from it.
 */
@Composable
fun FeeField(
    fee: String,
    onFeeChanged: (String) -> Unit,
    wallet: Wallet?,
    modifier: Modifier = Modifier,
    error: UiText? = null,
    /** With it the keyboard's action key is Done, and calls this. */
    onDone: (() -> Unit)? = null
) {
    if (!wallet.paysFees) return
    var isOpen by rememberSaveable { mutableStateOf(false) }
    // Emptied again, the field stays: whoever is typing in it is not finished
    SideEffect { if (fee.isNotEmpty()) isOpen = true }
    if (isOpen || fee.isNotEmpty()) {
        val field = remember { FocusRequester() }
        AmountField(
            value = fee,
            onValueChange = onFeeChanged,
            label = stringResource(R.string.fee_label),
            unit = wallet?.unit,
            modifier = modifier.focusRequester(field),
            error = error,
            hint = stringResource(R.string.fee_hint, wallet?.displayName().orEmpty()),
            onDone = onDone
        )
        LaunchedEffect(Unit) { if (fee.isEmpty()) field.requestFocus() }
    } else {
        TextButton(onClick = { isOpen = true }, modifier = modifier.heightIn(min = 48.dp)) {
            Icon(painterResource(R.drawable.symbol_add), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.fee_add))
        }
    }
}

/** Whether a transfer out of this wallet can have a fee. */
internal val Wallet?.paysFees: Boolean get() = this != null && !isGoal

/**
 * Reads the field of a transfer out of [wallet]. An empty one means that it cost nothing. As long as
 * it holds the [stored] fee, which is in the currency of [wallet], that is the answer, also if the
 * currency has fewer decimals by now.
 */
internal fun readFee(text: String, wallet: Wallet?, stored: BigDecimal? = null): MoneyParser.Result = when {
    wallet == null || !wallet.paysFees || text.isBlank() -> MoneyParser.Result.Ok(BigDecimal.ZERO)
    stored != null && text == MoneyFormatter.plain(stored, wallet.unit.decimals) -> MoneyParser.Result.Ok(stored)
    else -> MoneyParser.parsePlain(text, wallet.unit.decimals, allowZero = true)
}
