package com.youssefsolh.personalwallet.domain.receipt

import com.youssefsolh.personalwallet.domain.receipt.words.arabicReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.bengaliReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.chineseReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.englishReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.frenchReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.hindiReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.indonesianReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.portugueseReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.russianReceiptWords
import com.youssefsolh.personalwallet.domain.receipt.words.spanishReceiptWords

/**
 * What the lines of a receipt are called in one language. Each language is data in a file of its own; how the words
 * are used is the same for all of them. A receipt can be from anywhere, so it is read with all of them at once.
 *
 * A list is a text with commas between the entries. An entry can have several words. Capitals and accents make no
 * difference, nor do the points in "T.T.C.".
 */
internal class ReceiptWords(
    /** A sum before tax, tips or discounts, whatever else the line says. */
    val subtotal: String,
    val tax: String,
    /** What the customer gets back. */
    val change: String,
    val discount: String,
    /** How many things, or points of a loyalty card: numbers that are no money. */
    val count: String,
    val tip: String,
    /** What was handed over. */
    val cash: String,
    val card: String,
    /** What has to be paid in the end. It counts more than [total]. */
    val due: String,
    val total: String,
    /** With one of these a [total] is what has to be paid, although the line also names the tax. */
    val withTax: String = "",
    /** Beside a date that is not the day of the purchase: "valid until". */
    val otherDay: String = ""
) {
    companion object {
        val all: List<ReceiptWords> by lazy {
            listOf(
                arabicReceiptWords, bengaliReceiptWords, chineseReceiptWords, englishReceiptWords, frenchReceiptWords,
                hindiReceiptWords, indonesianReceiptWords, portugueseReceiptWords, russianReceiptWords, spanishReceiptWords
            )
        }
    }
}
