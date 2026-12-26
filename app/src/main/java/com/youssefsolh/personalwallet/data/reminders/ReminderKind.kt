package com.youssefsolh.personalwallet.data.reminders

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.AlertKind

/** The kinds of notifications. Each is a group of its own (Android calls it a channel) that the phone's settings can silence. */
enum class ReminderKind(val channel: String, @StringRes private val nameRes: Int, private val importance: Int) {
    BILLS("bills", R.string.notify_group_bills, NotificationManagerCompat.IMPORTANCE_DEFAULT),
    DEBTS("debts", R.string.notify_group_debts, NotificationManagerCompat.IMPORTANCE_DEFAULT),

    /**
     * The bills of credit cards, one group for each way to tell of them: how loud a group is, Android lets an app decide only
     * once. Who has silenced the first one in the phone's settings does not hear of these bills through another.
     */
    CARDS("cards", R.string.notify_group_cards, NotificationManagerCompat.IMPORTANCE_DEFAULT),
    CARDS_QUIET("cards_quiet", R.string.notify_group_cards_quiet, NotificationManagerCompat.IMPORTANCE_LOW),
    CARDS_URGENT("cards_urgent", R.string.notify_group_cards_urgent, NotificationManagerCompat.IMPORTANCE_HIGH),

    /** Without a sound: it is no surprise, and nothing has to be paid. */
    LOW_BALANCE("low_balance", R.string.notify_group_low_balance, NotificationManagerCompat.IMPORTANCE_LOW),

    /** Without a sound: it is about a day to come. */
    RUNS_SHORT("runs_short", R.string.short_title, NotificationManagerCompat.IMPORTANCE_LOW),

    /** Without a sound: it is only for information. */
    ADDED("added", R.string.notify_group_added, NotificationManagerCompat.IMPORTANCE_LOW),
    EVENING("evening", R.string.notify_group_evening, NotificationManagerCompat.IMPORTANCE_DEFAULT);

    /** For Android 7, which has no groups of notifications yet. */
    val priority: Int
        get() = when (importance) {
            NotificationManagerCompat.IMPORTANCE_HIGH -> NotificationCompat.PRIORITY_HIGH
            NotificationManagerCompat.IMPORTANCE_LOW -> NotificationCompat.PRIORITY_LOW
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

    companion object {
        /** The group for the bills of a card. Null when they are told of only in the app. */
        fun forCard(kind: AlertKind): ReminderKind? = when (kind) {
            AlertKind.IN_APP -> null
            AlertKind.QUIET -> CARDS_QUIET
            AlertKind.NORMAL -> CARDS
            AlertKind.URGENT -> CARDS_URGENT
        }

        /** Can be repeated at any time. It then only brings the names into the language of the app. */
        fun createChannels(context: Context) {
            val localized = ContextCompat.getContextForLanguage(context)
            NotificationManagerCompat.from(context).createNotificationChannelsCompat(
                entries.map { kind ->
                    NotificationChannelCompat.Builder(kind.channel, kind.importance)
                        .setName(localized.getString(kind.nameRes))
                        .build()
                }
            )
        }
    }
}
