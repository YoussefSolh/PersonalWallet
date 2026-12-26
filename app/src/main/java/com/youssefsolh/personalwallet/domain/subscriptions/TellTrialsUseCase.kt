package com.youssefsolh.personalwallet.domain.subscriptions

import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.repository.RecurringTransactionRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Finds the free trials that end soon. Each is told of once, also when the phone was off on the right day or the trial was entered late. */
class TellTrialsUseCase @Inject constructor(private val recurringRepository: RecurringTransactionRepository, private val alerts: AlertStore) {

    /** [tell] returns whether it could be told. As long as it could not, or while [isOn] is false, it stays news. */
    suspend operator fun invoke(now: Long, isOn: Boolean, tell: suspend (List<RecurringTransaction>) -> Boolean) {
        val today = LocalDays.number(now)
        val ending = recurringRepository.getAll().first().filter { SubscriptionRules.isTrialEnding(it, today) }
        val marks = alerts.marks.first()
        val keys = ending.map(::keyOf)
        val told = marks.told.filterKeys { !it.startsWith(PREFIX) || it in keys }.toMutableMap()
        // Who has cleared it in the app knows about it
        val news = ending.filter { keyOf(it) !in told && keyOf(it) !in marks.cleared }
        if (isOn && news.isNotEmpty() && tell(news)) news.forEach { told[keyOf(it)] = today }
        if (told != marks.told) alerts.setTold(told)
    }

    companion object {
        private const val PREFIX = "trial/"

        /** Another last day is another trial. */
        fun keyOf(rule: RecurringTransaction) = "$PREFIX${rule.id}/${rule.trialEndsOn}"
    }
}
