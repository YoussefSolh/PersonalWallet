package com.youssefsolh.personalwallet.domain.receipt

import kotlinx.coroutines.flow.Flow

/** Whether the app looks at photos of receipts for the amount and the day. It does unless the user has turned it off. */
interface ReceiptReading {
    val isOn: Flow<Boolean>
    suspend fun setOn(isOn: Boolean)
}
