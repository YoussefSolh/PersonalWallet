package com.youssefsolh.personalwallet.presentation.circles

import android.util.Log
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.domain.circles.book
import com.youssefsolh.personalwallet.domain.circles.newsOn
import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.repository.CircleRepository
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.resultOf
import javax.inject.Inject

/** Takes away the notifications of a savings circle that were dealt with in the app. */
class CircleNotifications @Inject constructor(private val circles: CircleRepository, private val notifier: ReminderNotifier) {

    /** To be called after every change of the circle, also when it was deleted. */
    suspend fun tidyUp(circleId: String) {
        resultOf {
            val today = LocalDays.number(System.currentTimeMillis())
            // Whatever was told of in advance is still open too
            val open = circles.getById(circleId)?.book()?.newsOn(today, daysBefore = ReminderSettings.DAYS_BEFORE.max()).orEmpty()
            notifier.keepOfCircle(circleId, open.mapTo(HashSet()) { it.idIn(circleId) })
        }.onFailure { Log.w("CircleNotifications", "Taking away notifications failed", it) }
    }
}
