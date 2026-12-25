package com.youssefsolh.personalwallet.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.youssefsolh.personalwallet.domain.util.LocalDays
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Has the widgets drawn again when a new day begins: what is left until pay day and what a budget still
 * has change with the day, also when nobody opens the app. A phone that is asleep is not woken for it. It
 * does this first thing when it wakes up, before anyone can see the old number.
 */
class WidgetDays @Inject constructor(@ApplicationContext private val context: Context) {

    /** Plans the next midnight by the clock on the wall, in place of what was planned before. */
    fun planNext(now: Long = System.currentTimeMillis()) {
        val midnight = LocalDays.start(LocalDays.number(now) + 1)
        alarms()?.setWindow(AlarmManager.RTC, midnight, WINDOW_MS, newDay())
    }

    fun cancel() {
        alarms()?.cancel(newDay())
    }

    private fun alarms(): AlarmManager? = context.getSystemService(AlarmManager::class.java)

    private fun newDay(): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, WidgetDayReceiver::class.java).setAction(WidgetDayReceiver.NEW_DAY),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private companion object {
        /** The shortest that Android accepts without the permission for exact alarms. */
        val WINDOW_MS = TimeUnit.MINUTES.toMillis(10)
    }
}

/**
 * A new day has begun, or it may have: the clock or the time zone was changed. Android forgets what was
 * planned when the phone is restarted and when the app is updated, so both lead here too.
 */
class WidgetDayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            NEW_DAY, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                val pending = goAsync()
                EntryPointAccessors.fromApplication(context.applicationContext, WidgetProvider.Dependencies::class.java)
                    .updater()
                    .updateInBackground(onDone = pending::finish)
            }
        }
    }

    companion object {
        const val NEW_DAY = "com.youssefsolh.personalwallet.NEW_DAY"
    }
}
