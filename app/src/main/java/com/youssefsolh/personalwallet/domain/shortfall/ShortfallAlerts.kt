package com.youssefsolh.personalwallet.domain.shortfall

import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.usecase.Alert
import com.youssefsolh.personalwallet.domain.usecase.AlertSource
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

/**
 * Where money will run short. When the day moves a little it stays the same alert, so what was seen or cleared does not
 * come back for that.
 */
class ShortfallAlerts @Inject constructor(private val observeShortfalls: ObserveShortfallsUseCase, private val store: AlertStore) : AlertSource {
    override fun observe(now: () -> Long): Flow<List<Alert>> = combine(observeShortfalls(now), store.marks) { shortfalls, marks ->
        shortfalls.map { shortfall ->
            val known = ShortfallNews.known(shortfall, marks.cleared) ?: ShortfallNews.known(shortfall, marks.seen + marks.told.keys)
            Alert(known ?: shortfall.key, LocalDays.number(now()), Alert.Subject.RunsShort(shortfall))
        }
    }
}
