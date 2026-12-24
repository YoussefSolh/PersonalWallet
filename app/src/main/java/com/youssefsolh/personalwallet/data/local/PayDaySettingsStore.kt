package com.youssefsolh.personalwallet.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.youssefsolh.personalwallet.domain.left.PayDay
import com.youssefsolh.personalwallet.domain.left.PayDaySettings
import com.youssefsolh.personalwallet.domain.util.Periods
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PayDaySettingsStore @Inject constructor(private val settings: DataStore<Preferences>) : PayDaySettings {

    override val payDay: Flow<PayDay?> = settings.data.map { it[PAY_DAY]?.let(::read) }.distinctUntilChanged()

    override val isOnHome: Flow<Boolean> = settings.data.map { it[ON_HOME] ?: true }.distinctUntilChanged()

    override suspend fun setPayDay(payDay: PayDay) {
        settings.edit { it[PAY_DAY] = write(payDay) }
    }

    override suspend fun setOnHome(isOnHome: Boolean) {
        settings.edit { it[ON_HOME] = isOnHome }
    }

    private fun write(payDay: PayDay): String = when (payDay) {
        PayDay.MonthStart -> MONTH_START
        PayDay.NextIncome -> NEXT_INCOME
        is PayDay.DayOfMonth -> "$DAY_OF_MONTH${payDay.day}"
        is PayDay.EveryWeeks -> "$WEEKS${payDay.weeks}:${payDay.countedFrom}"
        is PayDay.Income -> "$INCOME${payDay.ruleId}"
    }

    /** What nobody can read, from a later version for example, is as good as nothing. */
    private fun read(text: String): PayDay? = when {
        text == MONTH_START -> PayDay.MonthStart
        text == NEXT_INCOME -> PayDay.NextIncome
        text.startsWith(INCOME) -> PayDay.Income(text.removePrefix(INCOME))
        text.startsWith(DAY_OF_MONTH) ->
            text.removePrefix(DAY_OF_MONTH).toIntOrNull()?.takeIf { it in Periods.MONTH_START_DAYS }?.let { PayDay.DayOfMonth(it) }
        text.startsWith(WEEKS) -> {
            val weeks = text.removePrefix(WEEKS).substringBefore(':').toIntOrNull()?.takeIf { it in 1..2 }
            val countedFrom = text.substringAfterLast(':').toLongOrNull()
            if (weeks == null || countedFrom == null) null else PayDay.EveryWeeks(weeks, countedFrom)
        }
        else -> null
    }

    private companion object {
        val PAY_DAY = stringPreferencesKey("pay_day")
        val ON_HOME = booleanPreferencesKey("left_on_home")
        const val MONTH_START = "month_start"
        const val NEXT_INCOME = "next_income"
        const val INCOME = "income:"
        const val DAY_OF_MONTH = "day:"
        const val WEEKS = "weeks:"
    }
}
