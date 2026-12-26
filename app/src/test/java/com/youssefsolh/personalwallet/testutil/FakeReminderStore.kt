package com.youssefsolh.personalwallet.testutil

import com.youssefsolh.personalwallet.domain.model.ReminderSettings
import com.youssefsolh.personalwallet.domain.repository.ReminderStore
import kotlinx.coroutines.flow.MutableStateFlow

class FakeReminderStore(initial: ReminderSettings = ReminderSettings()) : ReminderStore {
    override val settings = MutableStateFlow(initial)
    var dailyRun: Long? = null
    var told: Long? = null
    var evening: Long? = null
    override suspend fun update(change: (ReminderSettings) -> ReminderSettings) { settings.value = change(settings.value) }
    override suspend fun lastDailyRun(): Long? = dailyRun
    override suspend fun setLastDailyRun(day: Long) { dailyRun = day }
    override suspend fun lastTold(): Long? = told
    override suspend fun setLastTold(day: Long) { told = day }
    /** The note of what was told can't be read or written. */
    var isNoteBroken = false
    private fun useNote() = check(!isNoteBroken) { "The note can't be used" }
    var toldContents: Pair<Long, Set<String>>? = null
    override suspend fun toldOn(day: Long): Set<String> {
        useNote()
        return toldContents?.takeIf { it.first == day }?.second.orEmpty()
    }
    override suspend fun setToldOn(day: Long, contents: Set<String>) {
        useNote()
        toldContents = day to contents
    }
    override suspend fun forgetTold(today: Long) {
        useNote()
        toldContents = toldContents?.takeIf { it.first == today }
    }
    override suspend fun lastEvening(): Long? = evening
    override suspend fun setLastEvening(day: Long) { evening = day }
}
