package com.youssefsolh.personalwallet.data.reminders

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.youssefsolh.personalwallet.R

/** The kinds of notifications. Each is a group of its own (Android calls it a channel) that the phone's settings can silence. */
enum class ReminderKind(val channel: String, @StringRes private val nameRes: Int, private val importance: Int) {
    BILLS("bills", R.string.notify_group_bills, NotificationManagerCompat.IMPORTANCE_DEFAULT),
    DEBTS("debts", R.string.notify_group_debts, NotificationManagerCompat.IMPORTANCE_DEFAULT),

    /** The bills of credit cards. */
    CARDS("cards", R.string.notify_group_cards, NotificationManagerCompat.IMPORTANCE_DEFAULT),

    /** Without a sound: it is only for information. */
    ADDED("added", R.string.notify_group_added, NotificationManagerCompat.IMPORTANCE_LOW),
    EVENING("evening", R.string.notify_group_evening, NotificationManagerCompat.IMPORTANCE_DEFAULT);

    companion object {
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
