package com.youssefsolh.personalwallet.domain.util

/** Finds emoji in a text. The phone's own functions for it differ between versions of Android. */
object Emoji {
    private const val PICTURE =
        "[\\x{1F000}-\\x{1FAFF}\\x{2190}-\\x{21FF}\\x{2300}-\\x{23FF}\\x{25A0}-\\x{27BF}\\x{2B00}-\\x{2BFF}]"

    /** What changes the picture in front of it: its style, a skin colour, the region of a flag. */
    private const val CHANGES = "[\\x{FE0E}\\x{FE0F}\\x{20E3}\\x{1F3FB}-\\x{1F3FF}\\x{E0020}-\\x{E007F}]*"
    private const val FLAG = "[\\x{1F1E6}-\\x{1F1FF}]{2}"
    private const val KEY = "[0-9#*]\\x{FE0F}?\\x{20E3}"

    /** Several pictures can be joined into one, such as a family. */
    private val EMOJI = Regex("$FLAG|$KEY|$PICTURE$CHANGES(?:\\x{200D}$PICTURE$CHANGES)*")

    /** Each one whole, with everything that belongs to it. */
    fun allIn(text: String): List<String> = EMOJI.findAll(text).map { it.value }.toList()

    fun isEmoji(text: String): Boolean = EMOJI.matches(text)
}
