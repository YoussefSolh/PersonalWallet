package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.MoneyStyle

/** Reads a sentence such as "coffee 3.50 yesterday cash". All of it happens here, on the phone. */
class SentenceReader {

    /** [language] is the two-letter code of the language of the app: "en", "ar", "id". */
    fun read(text: String, language: String, context: SentenceContext): ReadSentence {
        val words = text.trim().split(Regex("\\s+"))
        val style = MoneyStyle(decimalSeparator = context.decimalSeparator, groupingSeparator = context.groupingSeparator)
        val amounts = words.filter { (MoneyParser.parse(it, decimals = 2, style = style)) is MoneyParser.Result.Ok }
        val amount = amounts.singleOrNull()?.let { MoneyParser.parse(it, decimals = 2, style = style) as MoneyParser.Result.Ok }
        return ReadSentence(amount = amount?.value, description = words.filterNot { it in amounts }.joinToString(" "))
    }
}
