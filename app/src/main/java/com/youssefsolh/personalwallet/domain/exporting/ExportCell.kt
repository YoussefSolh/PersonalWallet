package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.util.LocalDays
import java.math.BigDecimal

/** What stands in one cell of a table. How it is written is up to the kind of file. */
sealed interface ExportCell {
    data object Empty : ExportCell

    /** Names, descriptions and words. */
    data class Text(val value: String) : ExportCell

    /** A number to calculate with. It has as many [decimals], or more when it would be rounded otherwise. */
    data class Number(val value: BigDecimal, val decimals: Int = 0) : ExportCell

    /** The day of a moment, where the phone is. */
    data class Day(val millis: Long) : ExportCell

    /** Its time of day. */
    data class Time(val millis: Long) : ExportCell
}

internal fun textCell(text: String): ExportCell = if (text.isEmpty()) ExportCell.Empty else ExportCell.Text(text)

/** For a day that is stored as its number. */
internal fun dayNumberCell(number: Long?): ExportCell = dayCell(number?.let { LocalDays.start(it) })

internal fun dayCell(millis: Long?): ExportCell = if (millis == null) ExportCell.Empty else ExportCell.Day(millis)
