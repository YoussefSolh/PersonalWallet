package com.youssefsolh.personalwallet.presentation.entry

import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute

/** What is known already of a transaction that the app suggests, such as interest that is due. All of it can be changed. */
data class PreparedEntry(
    val amount: String? = null,
    val categoryId: String? = null,
    /** The number of the day, see [LocalDays]. */
    val day: Long? = null,
    val toWalletId: String? = null,
    val debitCardId: String? = null,
    /** See [AddTransactionRoute.isInterest]. */
    val isInterest: Boolean = false,
    /** See [AddTransactionRoute.hasReceipt]. */
    val hasReceipt: Boolean = false
) {
    internal fun momentOn(day: Long, now: Long): Long = PickerDates.fromPickerMillis(day * LocalDays.DAY_MILLIS, timeOfDayFrom = now)

    companion object {
        fun of(route: AddTransactionRoute): PreparedEntry? =
            PreparedEntry(route.amount, route.categoryId, route.day, route.toWalletId, route.debitCardId, route.isInterest, route.hasReceipt).takeIf { it != PreparedEntry() }
    }
}
