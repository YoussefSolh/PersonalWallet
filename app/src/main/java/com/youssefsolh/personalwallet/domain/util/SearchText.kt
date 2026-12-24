package com.youssefsolh.personalwallet.domain.util

import java.text.Normalizer
import java.util.Locale

/**
 * A text the way it is compared with what someone types to find it: without upper and lower case,
 * without accents, and with the Arabic letters that people write in more than one way made the
 * same. So "cafe" finds "Café", "еж" finds "Ёж" and "قهوه" finds "قهوة".
 *
 * Signs that make another word in their script stay, such as the vowels of Hindi and Bengali.
 */
fun String.forSearch(): String {
    if (all { it.code < 128 }) return trim().lowercase(Locale.ROOT)
    val plain = buildString(length) {
        for (char in Normalizer.normalize(this@forSearch, Normalizer.Form.NFD)) {
            when (char) {
                in ACCENTS, in ARABIC_MARKS, ARABIC_STRETCH -> Unit
                'ة' -> append('ه')
                'ى' -> append('ي')
                else -> append(char)
            }
        }
    }
    // Upper case first: ß has no capital letter of its own and becomes SS, which then matches "ss"
    return plain.trim().uppercase(Locale.ROOT).lowercase(Locale.ROOT)
}

/** The normalizer takes these off their letters: é becomes e and an accent, أ an alef and a hamza. */
private val ACCENTS = '\u0300'..'\u036F'
private val ARABIC_MARKS = '\u064B'..'\u065F'

/** Only makes a word longer on the page. */
private const val ARABIC_STRETCH = '\u0640'
