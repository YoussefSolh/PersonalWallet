package com.youssefsolh.personalwallet.data.receipts

import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader

/**
 * Reads what is printed on a receipt in Latin letters or in Arabic. There is nothing to read when the letters are
 * others, when the photo is too blurred, or when the numbers have the digits of Arabic, which the networks confuse:
 * no text is better than a wrong one.
 */
internal class PrintedText(private val latin: LineNetwork, private val arabic: LineNetwork) {

    /** The lines of the receipt, with gaps where the paper has wide ones. [mayGoOn] is asked before each piece, and throws to stop. */
    fun read(picture: GreyPicture, mayGoOn: () -> Unit = {}): String {
        val lines = PageLines(picture).find(mayGoOn).take(MOST_LINES)
        val isArabic = isArabic(picture, lines.flatten(), mayGoOn) ?: return ""
        var foreign = 0
        val text = lines.joinToString("\n") { line ->
            line.mapNotNull { strip ->
                mayGoOn()
                val read = if (isArabic) readArabic(picture, strip) else latin.read(picture, strip)?.text
                if (read != null && read.any { it.isArabicDigit() }) foreign++
                read?.takeIf { it.isNotBlank() }
            }.joinToString(GAP)
        }
        return if (foreign < MOST_FOREIGN) text.take(ReceiptReader.MAX_LENGTH) else ""
    }

    private fun LineNetwork.read(picture: GreyPicture, strip: Strip): ReadLine? = strip.cutFrom(picture, height)?.let(::read)

    /** Looks at a few words with both networks. An Arabic receipt has Latin words as well. Null when neither can read them. */
    private fun isArabic(picture: GreyPicture, strips: List<Strip>, mayGoOn: () -> Unit): Boolean? {
        val asLatin = mutableListOf<Float>()
        val asArabic = mutableListOf<Float>()
        for (strip in strips) {
            if (asLatin.size + asArabic.size == WORDS_TO_TRY) break
            mayGoOn()
            val latinLine = latin.read(picture, strip) ?: continue
            val arabicLine = arabic.read(picture, strip) ?: continue
            val isArabic = arabicLine.text.count { it in ARABIC_LETTERS } >= WORD && arabicLine.sureness > latinLine.sureness
            // Numbers look the same for both
            if (isArabic) asArabic += arabicLine.sureness else if (latinLine.text.count { it.isLetter() } >= WORD) asLatin += latinLine.sureness
        }
        val isArabic = asArabic.size >= FEWEST_ARABIC
        val seen = if (isArabic) asArabic else asLatin
        return isArabic.takeIf { seen.isNotEmpty() && seen.average() > LEAST_SURE }
    }

    /** Between Arabic words the numbers are Latin ones, and the network for those reads them better. */
    private fun readArabic(picture: GreyPicture, strip: Strip): String? {
        val words = arabic.read(picture, strip) ?: return null
        if (words.text.any { it.isArabicDigit() }) return words.text
        val numbers = latin.read(picture, strip)
        val isNumber = numbers != null && numbers.text.count { it in '0'..'9' } > 1 && numbers.text.count { it.isLetter() } <= 2 &&
            words.text.none { it in ARABIC_LETTERS } || numbers != null && numbers.sureness > words.sureness && numbers.text.count { it in '0'..'9' } > 1
        return if (isNumber) numbers.text else forward(words.text)
    }

    companion object {
        private const val MOST_LINES = 200
        private const val GAP = "   "
        private const val WORD = 3
        private const val WORDS_TO_TRY = 6
        private const val FEWEST_ARABIC = 2
        private const val LEAST_SURE = -0.35f
        private const val MOST_FOREIGN = 2
        private val ARABIC_LETTERS = '\u0620'..'\u064A'
        private val NUMBER = Regex("[0-9][0-9.,:/*-]*")

        private fun Char.isArabicDigit() = this in '\u0660'..'\u0669' || this in '\u06F0'..'\u06F9'

        /** The network reads from left to right, so the words come out backwards, but not the numbers between them. */
        fun forward(line: String): String {
            val turned = line.reversed()
            return NUMBER.replace(turned) { it.value.reversed() }
        }
    }
}
