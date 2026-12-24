package com.youssefsolh.personalwallet.presentation.fee

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.isTransferFee
import com.youssefsolh.personalwallet.domain.usecase.FindFeeOrTransferUseCase
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.home.Fact
import com.youssefsolh.personalwallet.presentation.home.transferRoute
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class FeeViewModel @Inject constructor(private val findFeeOrTransfer: FindFeeOrTransferUseCase) : ViewModel() {
    suspend fun findFor(transaction: Transaction): ListedTransaction? = resultOf { findFeeOrTransfer(transaction) }
        .onFailure { Log.w("FeeViewModel", "Looking for a fee failed", it) }
        .getOrNull()
}

/** In the details of a transfer what it cost, and in those of a fee what it was for. */
@Composable
fun FeeFact(transaction: Transaction, viewModel: FeeViewModel = hiltViewModel()) {
    val other by produceState<ListedTransaction?>(null, transaction) { value = viewModel.findFor(transaction) }
    other?.let { FeeFactContent(it) }
}

/** [other] is the fee or the transfer, whichever the details are not about. */
@Composable
fun FeeFactContent(other: ListedTransaction) {
    val amount = formatMoney(other.item.amountInWallet, other.item.unit)
    if (other.item.transaction.isTransferFee) {
        Fact(stringResource(R.string.fee_label), amount)
    } else {
        Fact(
            stringResource(R.string.type_transfer),
            listOf(transferRoute(other), amount).joinToString(stringResource(R.string.list_separator))
        )
    }
}
