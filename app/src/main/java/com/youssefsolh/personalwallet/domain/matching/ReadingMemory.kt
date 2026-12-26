package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.importing.FileReading
import kotlinx.serialization.Serializable

/**
 * How the last statement of a wallet was read, so that nobody has to explain the same file of the same bank every month.
 * It holds words of the file that the user has explained, and checksums that can be guessed, so it is only stored encrypted.
 */
@Serializable
data class RememberedReading(
    /** The names of the columns, as a checksum. Another table has to be looked at anew. */
    val columnNames: Int,
    val reading: FileReading,
    /** The account in the file, where there were several. Banks name it by its number, so this is only a checksum. */
    val account: Int? = null
) {
    /** [found] is how the app reads the new file by itself. Null when that is another kind of table. */
    fun applyTo(found: FileReading, names: List<String>): FileReading? {
        if (checksum(names) != columnNames || reading.columns.values.any { it >= names.size } || !reading.isComplete) return null
        return found.copy(
            columns = reading.columns,
            // What this file proves counts more than what was so last month
            dateOrder = if (found.isDateOrderSure) found.dateOrder else reading.dateOrder,
            isDateOrderSure = true,
            decimalSign = if (found.unclearAmount == null) found.decimalSign else reading.decimalSign,
            unclearAmount = null,
            currency = reading.currency,
            isCurrencyKnown = reading.isCurrencyKnown,
            plainIsExpense = reading.plainIsExpense && !found.isSignKnown,
            typeWords = reading.typeWords
        )
    }

    companion object {
        /** Null for a table without names, because then nothing says that the next one is the same. */
        fun of(reading: FileReading, names: List<String>, account: String?): RememberedReading? =
            // The amount in question is of no use for the next file
            if (names.all { it.isEmpty() }) null else RememberedReading(checksum(names), reading.copy(unclearAmount = null), account?.hashCode())

        private fun checksum(names: List<String>): Int = names.joinToString("\u0000").hashCode()
    }
}

/** By the id of the wallet. */
interface ReadingMemory {
    suspend fun get(walletId: String): RememberedReading?
    suspend fun set(walletId: String, reading: RememberedReading)
}
