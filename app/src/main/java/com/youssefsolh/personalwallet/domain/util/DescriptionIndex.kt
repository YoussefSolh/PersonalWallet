package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.PastEntry
import kotlin.math.pow

/**
 * The descriptions someone has used, ready to be looked through with every letter that is typed.
 *
 * [entries] has each description with the entry it was used for last. Descriptions that differ
 * only in capitals or accents are one, written the way they were written last.
 */
class DescriptionIndex(entries: List<PastEntry>, now: Long) {

    private class Known(val text: String, val entry: PastEntry)

    /** The most used ones first; a use of long ago counts for less. */
    private val known: List<Known> = entries
        .groupBy { it.description.forSearch() }
        .filterKeys { it.isNotEmpty() }
        .map { (text, alike) -> Known(text, alike.maxBy { it.timestamp }.copy(uses = alike.sumOf { it.uses })) }
        .sortedByDescending { (now - it.entry.timestamp).coerceAtLeast(0).let { age -> it.entry.uses * 0.5.pow(age / HALF_LIFE_MILLIS) } }

    /**
     * Up to [count] descriptions that contain [typed]: first those that begin with it, then those
     * with a word that begins with it, then the others.
     */
    fun find(typed: String, count: Int = MATCHES): List<PastEntry> {
        val wanted = typed.forSearch()
        if (wanted.isEmpty()) return emptyList()
        val atStart = mutableListOf<PastEntry>()
        val atWord = mutableListOf<PastEntry>()
        val inside = mutableListOf<PastEntry>()
        for (candidate in known) {
            when {
                candidate.text.startsWith(wanted) -> atStart += candidate.entry
                candidate.text.contains(" $wanted") -> atWord += candidate.entry
                candidate.text.contains(wanted) -> inside += candidate.entry
            }
            // They are in order, so the rest can't be better
            if (atStart.size == count) break
        }
        return (atStart + atWord + inside).take(count)
    }

    companion object {
        const val MATCHES = 4
        private const val HALF_LIFE_MILLIS = 180.0 * 24 * 60 * 60 * 1000
    }
}
