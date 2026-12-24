package com.youssefsolh.personalwallet.domain.util

/*
 * Lines in which some words run from left to right and others from right to left.
 */

private const val LEFT_TO_RIGHT_ISOLATE = '\u2066'
private const val RIGHT_TO_LEFT_ISOLATE = '\u2067'
private const val FIRST_STRONG_ISOLATE = '\u2068'
private const val ISOLATE_END = '\u2069'

/** Nobody sees them. What stands next to one is taken for a part of a text in that direction. */
const val LEFT_TO_RIGHT_MARK = '\u200E'
const val RIGHT_TO_LEFT_MARK = '\u200F'

/**
 * A letter of a script such as Arabic or Hebrew. Not by the directionality that Kotlin offers: that
 * fails for the isolates above, which newer versions of Java and Android know.
 */
fun Char.isRightToLeft(): Boolean = when (Character.getDirectionality(this)) {
    Character.DIRECTIONALITY_RIGHT_TO_LEFT, Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> true
    else -> false
}

private fun Char.isLeftToRight(): Boolean = Character.getDirectionality(this) == Character.DIRECTIONALITY_LEFT_TO_RIGHT

/**
 * The same line for a message that is read in another app. The screens of this app put names and
 * amounts between isolates, so that each keeps its own direction. Not every app knows them, and
 * where a date stands in front of an amount, Android puts the pieces of the amount in the wrong
 * order. Marks are older and simpler, and lead to the same line everywhere.
 *
 * [rightToLeft] is the direction of the whole line.
 */
fun String.withMarksForIsolates(rightToLeft: Boolean): String {
    val line = this
    return buildString {
        // The directions of the parts that a letter is in, the innermost one last
        val inside = ArrayDeque<Char>()
        inside += if (rightToLeft) RIGHT_TO_LEFT_MARK else LEFT_TO_RIGHT_MARK

        fun mark(mark: Char) {
            if (lastOrNull() != mark) append(mark)
        }
        line.forEachIndexed { index, char ->
            when (char) {
                LEFT_TO_RIGHT_ISOLATE -> inside += LEFT_TO_RIGHT_MARK
                RIGHT_TO_LEFT_ISOLATE -> inside += RIGHT_TO_LEFT_MARK
                FIRST_STRONG_ISOLATE -> inside += line.markOfPartAfter(index) ?: inside.last()
                ISOLATE_END -> if (inside.size > 1) mark(inside.removeLast())
                else -> append(char)
            }
            if (char in LEFT_TO_RIGHT_ISOLATE..ISOLATE_END) mark(inside.last())
        }
    }
}

/** The direction of the first letter that has one. Null when there is only something like "$" in it. */
private fun String.markOfPartAfter(start: Int): Char? {
    for (index in start + 1..lastIndex) {
        val char = this[index]
        when {
            char == ISOLATE_END -> return null
            char.isRightToLeft() -> return RIGHT_TO_LEFT_MARK
            char.isLeftToRight() -> return LEFT_TO_RIGHT_MARK
        }
    }
    return null
}
