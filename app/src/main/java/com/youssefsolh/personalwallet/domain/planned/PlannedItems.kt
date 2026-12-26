package com.youssefsolh.personalwallet.domain.planned

import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import java.math.BigDecimal
import javax.inject.Inject

/**
 * Money that is planned to go out or to come in on one day, from a part of the app that has a plan of its own.
 *
 * Recurring transactions, entries for a later day, debts with a due date and the bills of credit cards are known without
 * it. Whatever is booked by a recurring transaction must not be named here as well.
 */
data class PlannedItem(
    /** Tells it from every other one, as long as it is planned: "circle/12/3". */
    val key: String,
    /** The number of the day, see [LocalDays]. In the past for what has not been dealt with yet. */
    val day: Long,
    /** Above zero in both directions. */
    val amount: BigDecimal,
    val isIncome: Boolean,
    val currency: String,
    /** Null when nobody has said which wallet it goes through. */
    val walletId: String?,
    /** As the user has named it. */
    val name: String,
    /** The route that a tap on it opens, see Routes.kt. */
    val destination: Any,
    /** An emoji, as categories have one. */
    val icon: String = "📅"
)

/**
 * A part of the app that plans payments. Provided into the set of all of them with `@Binds @IntoSet`, and from then on
 * its plans count in the next twelve months, in what is left until pay day and in the warning before money runs short.
 */
interface PlannedSource {
    /** Everything that is open up to the day [until], and nothing that was paid already. Emits again after every change. */
    fun observe(now: () -> Long, until: Long): Flow<List<PlannedItem>>
}

/** What all parts of the app have planned. */
class PlannedItems @Inject constructor(private val sources: Set<@JvmSuppressWildcards PlannedSource>) {

    fun observe(now: () -> Long, until: Long): Flow<List<PlannedItem>> =
        if (sources.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(sources.map { it.observe(now, until) }) { all -> all.toList().flatten().filter { it.day <= until && it.amount.signum() > 0 } }
        }

    companion object {
        val NONE = PlannedItems(emptySet())
    }
}
