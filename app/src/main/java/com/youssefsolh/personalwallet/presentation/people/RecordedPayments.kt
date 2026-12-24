package com.youssefsolh.personalwallet.presentation.people

import com.youssefsolh.personalwallet.domain.model.DebtPayment
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** A payment for the debts with a [person], as the parts it was recorded in, and what to say about it. */
data class RecordedPayment(val person: String, val parts: List<DebtPayment>, val text: UiText)

/**
 * What the form for a payment has recorded last. The form is gone by then: the page of the person
 * says what happened and offers to take it back.
 */
@Singleton
class RecordedPayments @Inject constructor() {
    private val _latest = MutableStateFlow<RecordedPayment?>(null)
    val latest: StateFlow<RecordedPayment?> = _latest.asStateFlow()

    fun announce(payment: RecordedPayment) {
        _latest.value = payment
    }

    /** The message about [payment] was shown. A newer one stays. */
    fun onShown(payment: RecordedPayment) = _latest.update { if (it == payment) null else it }
}
