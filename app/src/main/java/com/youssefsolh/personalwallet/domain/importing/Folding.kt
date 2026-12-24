package com.youssefsolh.personalwallet.domain.importing

import java.text.Normalizer
import java.util.Locale

/**
 * The text in the one spelling that names and words are compared in: small letters without
 * accents, no punctuation, no emoji. "Catégorie", "CATEGORIE" and "categorie:" are the same then,
 * and so are "الفئة" and "الفئه", and "Food & Drinks" and "Food and drinks".
 */
internal fun String.fold(): String {
    val text = StringBuilder(length)
    val decomposed = Normalizer.normalize(this, Normalizer.Form.NFKD).lowercase(Locale.ROOT)
    var index = 0
    while (index < decomposed.length) {
        val code = decomposed.codePointAt(index)
        index += Character.charCount(code)
        when (Character.getType(code).toByte()) {
            // The signs that keep the two directions of writing apart
            Character.FORMAT -> Unit
            // Accents, and the vowels that Arabic hardly ever writes. In the scripts of India such signs are full letters
            Character.NON_SPACING_MARK -> if (code !in LATIN_ACCENTS && code !in ARABIC_VOWELS && code !in INDIAN_DOTS) text.appendCodePoint(code)
            Character.DECIMAL_DIGIT_NUMBER -> text.append(Character.digit(code, 10))
            Character.LOWERCASE_LETTER, Character.UPPERCASE_LETTER, Character.TITLECASE_LETTER,
            Character.OTHER_LETTER, Character.MODIFIER_LETTER, Character.COMBINING_SPACING_MARK ->
                when (code) {
                    'ة'.code -> text.append('ه')
                    'ى'.code -> text.append('ي')
                    // Only stretches a word
                    'ـ'.code -> Unit
                    'ß'.code -> text.append("ss")
                    'œ'.code -> text.append("oe")
                    'æ'.code -> text.append("ae")
                    'ı'.code -> text.append('i')
                    'ø'.code -> text.append('o')
                    'ł'.code -> text.append('l')
                    else -> text.appendCodePoint(code)
                }
            else -> if (text.isNotEmpty() && text.last() != ' ') text.append(' ')
        }
    }
    return text.toString().trim().split(' ').filter { it != "and" }.joinToString(" ")
}

private val LATIN_ACCENTS = 0x0300..0x036F
private val ARABIC_VOWELS = 0x0591..0x06ED

/** The dot below a letter that some people write and some do not. */
private val INDIAN_DOTS = setOf(0x093C, 0x09BC)

/** Digits of every script as 0 to 9, minus signs of every kind as "-", and nothing invisible. */
internal fun String.withPlainDigits(): String {
    if (all { it in ' '..'~' }) return this
    return buildString(length) {
        for (char in this@withPlainDigits) {
            when {
                char.isDigit() -> append(char.digitToInt())
                char in MINUS_SIGNS -> append('-')
                char.isWhitespace() || Character.isSpaceChar(char) -> append(' ')
                char.category == CharCategory.FORMAT -> Unit
                else -> append(char)
            }
        }
    }
}

private const val MINUS_SIGNS = "\u2212\u2010\u2011\u2012\u2013\uFE63\uFF0D"
