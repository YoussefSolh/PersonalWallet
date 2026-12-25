package com.youssefsolh.personalwallet.data.local

import android.content.Context
import androidx.core.app.LocaleManagerCompat
import androidx.core.text.util.LocalePreferences
import androidx.core.text.util.LocalePreferences.FirstDayOfWeek
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import com.youssefsolh.personalwallet.domain.util.Periods
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PeriodSettingsStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: DataStore<Preferences>
) : PeriodSettings {

    override val monthStartDay: Flow<Int> =
        settings.data.map { (it[MONTH_START_DAY] ?: 1).coerceIn(Periods.MONTH_START_DAYS) }.distinctUntilChanged()

    override val isMonthStartDayChosen: Flow<Boolean> = settings.data.map { it[MONTH_START_DAY] != null }.distinctUntilChanged()

    override suspend fun setMonthStartDay(day: Int) {
        settings.edit { it[MONTH_START_DAY] = day.coerceIn(Periods.MONTH_START_DAYS) }
    }

    /** From Android 14 on the user can choose it apart from the region. */
    override fun firstDayOfWeek(): Int {
        val phone = LocaleManagerCompat.getSystemLocales(context)[0] ?: Locale.getDefault()
        return when (LocalePreferences.getFirstDayOfWeek(phone)) {
            FirstDayOfWeek.MONDAY -> Calendar.MONDAY
            FirstDayOfWeek.TUESDAY -> Calendar.TUESDAY
            FirstDayOfWeek.WEDNESDAY -> Calendar.WEDNESDAY
            FirstDayOfWeek.THURSDAY -> Calendar.THURSDAY
            FirstDayOfWeek.FRIDAY -> Calendar.FRIDAY
            FirstDayOfWeek.SATURDAY -> Calendar.SATURDAY
            FirstDayOfWeek.SUNDAY -> Calendar.SUNDAY
            else -> Calendar.getInstance(phone).firstDayOfWeek
        }
    }

    private companion object {
        val MONTH_START_DAY = intPreferencesKey("month_start_day")
    }
}
