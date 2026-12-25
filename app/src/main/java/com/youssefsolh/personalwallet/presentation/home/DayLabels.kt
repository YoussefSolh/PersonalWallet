package com.youssefsolh.personalwallet.presentation.home

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** "Today", "Yesterday" or "Tomorrow", seen from [today], or else the date with its weekday. */
@Composable
fun dayLabel(day: Long, today: Long): String = when (LocalDays.number(day) - LocalDays.number(today)) {
    0L -> stringResource(R.string.day_today)
    -1L -> stringResource(R.string.day_yesterday)
    1L -> stringResource(R.string.day_tomorrow)
    else -> formatDay(day, today)
}

/** A date like "Thu, Mar 12". The year is only there when it is not the one of [today]. */
fun formatDay(day: Long, today: Long, locale: Locale = Locale.getDefault(Locale.Category.FORMAT)): String {
    val parts = if (yearOf(day) == yearOf(today)) "EEEdMMM" else "EEEdMMMy"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, parts), locale).format(Date(day))
}

private fun yearOf(moment: Long): Int = Calendar.getInstance().apply { timeInMillis = moment }.get(Calendar.YEAR)
