package com.youssefsolh.personalwallet.domain.shortfall

import com.youssefsolh.personalwallet.domain.repository.AlertStore
import com.youssefsolh.personalwallet.domain.util.LocalDays
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Finds what to tell of because money will run short. Each event is told of once, see [ShortfallNews]. */
class TellShortfallsUseCase @Inject constructor(
    private val observeShortfalls: ObserveShortfallsUseCase,
    private val alerts: AlertStore
) {
    /** [tell] returns whether it could be told. As long as it could not, or while [isOn] is false, it stays news. */
    suspend operator fun invoke(now: Long, isOn: Boolean, tell: suspend (List<Shortfall>) -> Boolean) {
        val today = LocalDays.number(now)
        // What is doubtful waits in the app, where there is room to say why
        val current = observeShortfalls { now }.first().filterNot { it.isDoubtful }
        val marks = alerts.marks.first()
        val told = ShortfallNews.remembered(marks.toldShort, current, today).toMutableMap()
        // Who has cleared it in the app knows about it
        val news = current.filter { ShortfallNews.known(it, told.keys + marks.cleared) == null }
        if (isOn && news.isNotEmpty() && tell(news)) news.forEach { told[it.key] = today }
        if (told != marks.toldShort) alerts.setToldShort(told)
    }
}
