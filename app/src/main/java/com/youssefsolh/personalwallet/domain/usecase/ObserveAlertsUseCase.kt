package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.circles.CircleBook
import com.youssefsolh.personalwallet.domain.circles.CircleNews
import com.youssefsolh.personalwallet.domain.model.BackupWarning
import com.youssefsolh.personalwallet.domain.model.BudgetStatus
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PersonDebtWithPayments
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.Reminder
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.repository.AlertMarks
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.shortfall.Shortfall
import com.youssefsolh.personalwallet.domain.util.ExpectedInterest
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformWhile
import javax.inject.Inject

/** Something the app has to tell. It is worked out from the data, and gone as soon as there is no reason for it any more. */
data class Alert(
    /** Tells it from every other one. It changes when there is a new reason, and what was cleared then comes back. */
    val key: String,
    /** The number of the day it belongs to, see [LocalDays]. What holds right now belongs to today. */
    val day: Long,
    val subject: Subject,
    /** It was not on the screen yet. */
    val isNew: Boolean = true
) {
    /** What it is about. */
    sealed interface Subject {
        data class CardBill(val bill: Reminder.CardBill) : Subject
        data class Bill(val entry: UpcomingEntry) : Subject
        data class Debt(val debt: PersonDebtWithPayments, val unit: MoneyUnit, val date: Long, val daysLeft: Int) : Subject
        data class Circle(val book: CircleBook, val news: CircleNews, val unit: MoneyUnit, val daysLeft: Int) : Subject
        data class Budget(val status: BudgetStatus, val unit: MoneyUnit) : Subject
        data class LowBalance(val account: Wallet) : Subject
        data class RunsShort(val shortfall: Shortfall) : Subject

        /** The free trial of the subscription [rule] ends. */
        data class Trial(val rule: RecurringTransaction, val lastDay: Long, val unit: MoneyUnit) : Subject
        data class Interest(val account: Wallet, val toEnter: ExpectedInterest) : Subject
        data class CardExpiry(val card: DebitCard, val isOver: Boolean) : Subject
        data class Backup(val warning: BackupWarning) : Subject
    }
}

/** All alerts, the newest day first. */
data class Alerts(
    val list: List<Alert> = emptyList(),
    /** Some part of the app is still looking. */
    val isLoading: Boolean = true,
    /** The number of the day it was worked out for. On another one it can be wrong. */
    val day: Long? = null,
    /** Every part has said what it has to tell. Otherwise nobody can say that something is not there any more. */
    val isComplete: Boolean = false
)

/** A part of the app that has something to tell. Provided into the set of all of them, so that the list does not have to know them. */
interface AlertSource {
    /** All that holds at the moment, whether it was seen before or not. */
    fun observe(now: () -> Long): Flow<List<Alert>>
}

/** Everything the app has to tell, without what the user has cleared. */
class ObserveAlertsUseCase @Inject constructor(
    private val sources: Set<@JvmSuppressWildcards AlertSource>,
    private val store: AlertStore
) {
    /** Follows every change, and looks at everything anew on another day. A source that fails is told to [onFailure], and nobody waits for a slow one. */
    operator fun invoke(now: () -> Long = System::currentTimeMillis, onFailure: (Throwable) -> Unit = {}): Flow<Alerts> {
        val today = { LocalDays.number(now()) }
        return flow {
            do {
                val day = today()
                var isOver = false
                // What the sources have said about yesterday must not be mixed with what has changed since
                emitAll(on(day, now, onFailure).transformWhile {
                    isOver = today() != day
                    if (!isOver) emit(it)
                    !isOver
                })
            } while (isOver)
        }.distinctUntilChanged()
    }

    private fun on(day: Long, now: () -> Long, onFailure: (Throwable) -> Unit): Flow<Alerts> {
        val parts: Flow<List<Part>> = if (sources.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(
                sources.map { source ->
                    source.observe(now)
                        .map { Part(it) }
                        .onStart { emit(Part(emptyList(), isLoading = true)) }
                        .catch {
                            onFailure(it)
                            emit(Part(emptyList(), hasFailed = true))
                        }
                }
            ) { it.toList() }
        }
        return combine(parts, store.marks) { all, marks ->
            Alerts(
                list = all.flatMap { it.alerts }.markedBy(marks),
                isLoading = all.any { it.isLoading },
                day = day,
                isComplete = all.none { it.isLoading || it.hasFailed }
            )
        }
    }

    private class Part(val alerts: List<Alert>, val isLoading: Boolean = false, val hasFailed: Boolean = false)

    /** Forgets what was seen and cleared of what is no more. It fails with a source: what that one has must not come back. */
    suspend fun tidyUp(now: Long) {
        val current = sources.flatMap { source -> source.observe { now }.first() }
        store.forgetOthers(current.mapTo(mutableSetOf()) { it.key }, today = LocalDays.number(now))
    }

    private fun List<Alert>.markedBy(marks: AlertMarks): List<Alert> =
        filter { it.key !in marks.cleared }
            .map { it.copy(isNew = it.key !in marks.seen) }
            .sortedWith(compareByDescending<Alert> { it.day }.thenBy { it.subject.rank }.thenBy { it.key })

    private val Alert.Subject.rank: Int
        get() = when (this) {
            is Alert.Subject.CardBill -> 0
            is Alert.Subject.Bill -> 1
            is Alert.Subject.Debt, is Alert.Subject.Circle -> 2
            is Alert.Subject.RunsShort -> 3
            is Alert.Subject.LowBalance -> 4
            is Alert.Subject.Trial -> 5
            is Alert.Subject.Backup -> 6
            is Alert.Subject.Budget -> 7
            is Alert.Subject.Interest -> 8
            is Alert.Subject.CardExpiry -> 9
        }
}
