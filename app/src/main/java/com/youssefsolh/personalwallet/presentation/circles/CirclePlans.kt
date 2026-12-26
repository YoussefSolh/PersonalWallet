package com.youssefsolh.personalwallet.presentation.circles

import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.planned.PlannedItem
import com.youssefsolh.personalwallet.domain.planned.PlannedSource
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * What the user will pay into savings circles and get from them. Late payments of the user are still to come. A pot that
 * should have come by now is not counted, because nobody knows when it does.
 */
class CirclePlans @Inject constructor(private val circles: CircleRepository) : PlannedSource {
    override fun observe(now: () -> Long, until: Long): Flow<List<PlannedItem>> = circles.observeAll().map { all ->
        val today = LocalDays.number(now())
        all.map { it.book() }.flatMap { book ->
            book.planned(until)
                .filter { it.direction == CirclePaymentDirection.PAID_IN || it.day >= today }
                .map { plan ->
                    PlannedItem(
                        key = "circle/${book.circle.id}/${plan.direction}/${plan.round}",
                        day = plan.day,
                        amount = plan.amount,
                        isIncome = plan.direction == CirclePaymentDirection.GOT_POT,
                        currency = book.circle.currency,
                        walletId = book.circle.walletId,
                        name = book.circle.name,
                        destination = CircleRoute(book.circle.id),
                        icon = "🤝"
                    )
                }
        }
    }
}
