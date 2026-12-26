package com.youssefsolh.personalwallet.presentation.worth

import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.common.formatDate

/** Loans and things count in days, while dates are written from moments. Noon is on the same day in every case. */
internal fun momentOf(day: Long): Long = LocalDays.start(day) + LocalDays.DAY_MILLIS / 2

/** The day that was picked: the calendar counts in days of UTC. */
internal fun dayOfPicker(pickerMillis: Long): Long = pickerMillis.floorDiv(LocalDays.DAY_MILLIS)

internal fun formatDay(day: Long): String = formatDate(momentOf(day))
