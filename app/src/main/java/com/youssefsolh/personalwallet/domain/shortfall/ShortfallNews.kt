package com.youssefsolh.personalwallet.domain.shortfall

import kotlin.math.abs

/**
 * Tells what is news from what was told already. Somebody buys something every day, so the day on which money runs short
 * moves, and that is still the same event.
 *
 * It is another one when it is more than [SAME_DAYS] days earlier or later than what was told, or when an
 * account that should only get low falls below zero. All of that is read from keys, see [Shortfall.keyOf]: they name nothing.
 */
object ShortfallNews {
    /** So far the day may move. The rent and the salary of one month are further from those of the next. */
    const val SAME_DAYS = 7L

    /** Somebody who was told so many days ago or less still knows, also when it was put right for a day in between. */
    const val REMEMBERED_DAYS = 7L

    private class Known(val subjectId: String, val level: Shortfall.Level, val day: Long)

    private fun read(key: String): Known? {
        if (!key.startsWith(Shortfall.PREFIX)) return null
        val parts = key.removePrefix(Shortfall.PREFIX).split('/')
        val level = Shortfall.Level.entries.find { it.name == parts.getOrNull(parts.size - 2) } ?: return null
        val day = parts.last().toLongOrNull() ?: return null
        return Known(parts.dropLast(2).joinToString("/"), level, day)
    }

    private fun Known.isAbout(shortfall: Shortfall): Boolean =
        subjectId == shortfall.subject.id && level >= shortfall.level && abs(day - shortfall.day) <= SAME_DAYS

    /** The one of [keys] that is about the same event, the nearest one. */
    fun known(shortfall: Shortfall, keys: Collection<String>): String? =
        keys.mapNotNull { key -> read(key)?.takeIf { it.isAbout(shortfall) }?.let { key to abs(it.day - shortfall.day) } }.minByOrNull { it.second }?.first

    /** What to remember of [told], keys with the day they were told on: what still holds, and what was told a short time ago. What is about something else stays. */
    fun remembered(told: Map<String, Long>, current: List<Shortfall>, today: Long): Map<String, Long> =
        told.filter { (key, day) -> !key.startsWith(Shortfall.PREFIX) || today - day in 0 until REMEMBERED_DAYS || current.any { known(it, listOf(key)) != null } }
}
