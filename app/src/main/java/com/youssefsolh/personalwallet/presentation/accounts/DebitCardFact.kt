package com.youssefsolh.personalwallet.presentation.accounts

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.repository.DebitCardRepository
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.home.Fact
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class DebitCardFactViewModel @Inject constructor(private val debitCards: DebitCardRepository) : ViewModel() {
    suspend fun cardOf(transaction: Transaction): DebitCard? = transaction.debitCardId?.let { id ->
        resultOf { debitCards.getEvenIfDeleted(id) }.onFailure { Log.w("DebitCardFact", "Looking for a card failed", it) }.getOrNull()
    }
}

/** In the details of a transaction the debit card it was paid with, also one that was deleted since. */
@Composable
fun DebitCardFact(transaction: Transaction, viewModel: DebitCardFactViewModel = hiltViewModel()) {
    if (transaction.debitCardId == null) return
    val card by produceState<DebitCard?>(null, transaction) { value = viewModel.cardOf(transaction) }
    card?.let { Fact(stringResource(R.string.debit_card_title), it.name) }
}
