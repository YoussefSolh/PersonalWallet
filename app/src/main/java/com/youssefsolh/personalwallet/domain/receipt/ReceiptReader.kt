package com.youssefsolh.personalwallet.domain.receipt

/** What a picture of a receipt holds. A reader that can't read text leaves the text empty. */
data class PictureContents(val codes: List<String> = emptyList(), val text: String = "")

/** Reads the picture of a receipt on the device. Whatever is in the picture, it does not fail: then there is nothing. */
fun interface PictureReader {
    suspend fun read(jpeg: ByteArray): PictureContents
}

/**
 * Finds in the codes or in the text of a receipt how much was paid, and when. Both can come from anybody, so they are
 * only looked at: nothing in them is opened, and what is too long is cut.
 */
class ReceiptReader {

    fun readText(text: String, context: ReceiptContext): ReadReceipt {
        val lines = ReceiptLines(context.decimals).of(text)
        val total = TotalFinder(lines, context.currency).find()
        val day = ReceiptDayFinder(context.today, context.mayBeMonthFirst || context.currency in MONTH_FIRST).find(lines.map { it.text })
        return ReadReceipt(total?.value, context.currency, total?.isProven == true, day)
    }

    /** A code made for reading counts more than what is printed around it. */
    fun readPicture(contents: PictureContents, context: ReceiptContext): ReadReceipt {
        val codes = contents.codes.mapNotNull { ReceiptCodes.read(it, context.today) }.distinct()
        return when (codes.size) {
            // Letters read off a photo can be wrong, so only an amount that others add up to is good enough
            0 -> readText(contents.text, context).let { if (it.isProven) it else it.copy(amount = null) }
            1 -> codes.single()
            // Two receipts in one picture
            else -> ReadReceipt(currency = context.currency)
        }
    }

    companion object {
        /** The longest text that is looked at. */
        const val MAX_LENGTH = ReceiptLines.MAX_LENGTH

        /** Fewer lines than that are a sentence. */
        private const val FEWEST_LINES = 3

        /** Where many people write the month before the day. */
        private val MONTH_FIRST = setOf("USD", "CAD", "PHP")

        /** Whether a code says what was paid. */
        fun isReceiptCode(code: String): Boolean = ReceiptCodes.isKnown(code)

        /** Whether a text that was pasted is a receipt. */
        fun isReceipt(text: String): Boolean =
            text.take(MAX_LENGTH).lineSequence().filter { it.isNotBlank() }.take(FEWEST_LINES).count() == FEWEST_LINES
    }
}
