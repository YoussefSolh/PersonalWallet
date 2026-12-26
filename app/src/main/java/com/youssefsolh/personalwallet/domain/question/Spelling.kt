package com.youssefsolh.personalwallet.domain.question

/** Finds the one word that a word with a small typing error was meant to be. */
internal object Spelling {

    /** Shorter words are too much like others. Two letters that have changed places are clear sooner. */
    private const val SHORTEST_SWAPPED = 4
    private const val SHORTEST = 6

    /** The only one of [known] that is one slip away from [word], or null when there is none, or more than one. */
    fun correct(word: String, known: Collection<String>): String? {
        if (word.length < SHORTEST_SWAPPED || word in known) return null
        val swapped = known.filter { it.length == word.length && isSwapped(word, it) }
        if (swapped.isNotEmpty()) return swapped.singleOrNull()
        if (word.length < SHORTEST) return null
        return known.filter { it.length >= SHORTEST - 1 && it[0] == word[0] && isOneOff(word, it) }.singleOrNull()
    }

    /** "Quato" for "quanto": hardly anything else looks like a word that asks. */
    fun correctAsking(word: String, asking: Collection<String>): String? =
        if (word.length != SHORTEST - 1) null else asking.filter { it.length >= SHORTEST - 1 && it[0] == word[0] && isOneOff(word, it) }.singleOrNull()

    private fun isSwapped(one: String, other: String): Boolean {
        val different = one.indices.filter { one[it] != other[it] }
        return different.size == 2 && different[1] == different[0] + 1 && one[different[0]] == other[different[1]] && one[different[1]] == other[different[0]]
    }

    /** One letter more, one less, or another one. */
    private fun isOneOff(one: String, other: String): Boolean {
        val (short, long) = if (one.length <= other.length) one to other else other to one
        if (long.length - short.length > 1) return false
        val same = short.zip(long).takeWhile { (a, b) -> a == b }.size
        return if (short.length == long.length) short.drop(same + 1) == long.drop(same + 1) else short.drop(same) == long.drop(same + 1)
    }
}
