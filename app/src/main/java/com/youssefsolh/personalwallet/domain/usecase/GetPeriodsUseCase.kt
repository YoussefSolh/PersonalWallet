package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.repository.PeriodSettings
import com.youssefsolh.personalwallet.domain.util.Periods
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.TimeZone
import javax.inject.Inject

/**
 * The periods as the user counts them now. Ask again for each calculation instead of keeping
 * them: the phone may have moved to another time zone.
 */
class GetPeriodsUseCase @Inject constructor(private val settings: PeriodSettings) {

    suspend operator fun invoke(): Periods = observe().first()

    /** Emits again when the user chooses another day. */
    fun observe(): Flow<Periods> = settings.monthStartDay.map { day ->
        Periods(monthStartDay = day, zone = TimeZone.getDefault(), firstDayOfWeek = settings.firstDayOfWeek())
    }
}
