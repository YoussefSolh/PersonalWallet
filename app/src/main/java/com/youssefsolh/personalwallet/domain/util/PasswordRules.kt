package com.youssefsolh.personalwallet.domain.util

import java.text.Normalizer

/** Why a new password is refused. */
enum class PasswordProblem { TOO_SHORT, TOO_COMMON, NOT_THE_SAME }

/**
 * What a new password for backups has to be like. Whoever finds a backup can let a computer try passwords on it, and
 * nothing stops it after a few wrong ones. What it tries first is refused, and nothing else: rules about capitals and
 * digits lead to passwords that people can't remember, and then nobody opens the backup.
 */
object PasswordRules {
    const val MIN_LENGTH = 8

    /** For a number alone. One of eight digits is found within hours, and each further digit takes ten times as long. */
    const val MIN_DIGITS = 12

    /** Nobody types that much. It keeps out a whole text that somebody pastes by mistake. */
    const val MAX_LENGTH = 256

    /**
     * The text that counts. The same letters can be composed differently, depending on the keyboard: é is one character
     * or two. Unicode's form NFKC makes them equal, and wide or joined forms as well. Spaces at both ends are left out,
     * because nobody sees them, on paper least of all.
     *
     * This is part of docs/BACKUP_FORMAT.md. If it changed, passwords would no longer open the backups there are.
     */
    fun normalized(password: CharArray): String =
        Normalizer.normalize(String(password), Normalizer.Form.NFKC).trim(' ')

    fun problemOf(password: CharArray, again: CharArray): PasswordProblem? {
        val text = normalized(password)
        return when {
            text.codePointCount(0, text.length) < MIN_LENGTH -> PasswordProblem.TOO_SHORT
            isCommon(text) -> PasswordProblem.TOO_COMMON
            isNumber(text) && text.count { it.isDigit() } < MIN_DIGITS -> PasswordProblem.TOO_SHORT
            text != normalized(again) -> PasswordProblem.NOT_THE_SAME
            else -> null
        }
    }

    /** How long one like this has to be. */
    fun minLengthOf(password: CharSequence): Int = if (isNumber(password)) MIN_DIGITS else MIN_LENGTH

    /** Whether it is only a number. That is allowed, but a computer has soon tried every date and phone number. */
    fun isNumber(password: CharSequence): Boolean =
        password.any(Char::isDigit) && password.all { it.isDigit() || it.isWhitespace() }

    private fun isCommon(password: String): Boolean {
        val characters = password.lowercase().filterNot(Char::isWhitespace)
        if (characters.toSet().size < MIN_DIFFERENT || isRow(characters) || characters in COMMON_PASSWORDS) return true
        // "Password2026!" takes hardly longer to guess than "password"
        val word = characters.trim { !it.isLetter() }
        return word in COMMON_WORDS && characters.length - word.length <= MAX_AROUND_WORD
    }

    /** One after the other in the alphabet or among the digits, up or down: 12345678, 67890123, hgfedcba. */
    private fun isRow(characters: String): Boolean {
        val steps = characters.zipWithNext { a, b ->
            val step = if (a.isDigit() && b.isDigit()) b.digitToInt() - a.digitToInt() else b - a
            // After 9 comes 0
            if (step == 9) -1 else if (step == -9) 1 else step
        }.toSet()
        return steps.size == 1 && steps.first() in -1..1
    }

    private const val MIN_DIFFERENT = 4
    private const val MAX_AROUND_WORD = 5
}
