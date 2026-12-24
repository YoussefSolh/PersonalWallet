package com.youssefsolh.personalwallet.data.exporting

import com.youssefsolh.personalwallet.data.util.CsvFormat
import com.youssefsolh.personalwallet.domain.exporting.CsvStyle
import com.youssefsolh.personalwallet.domain.exporting.ExportCell
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Writes a table as CSV, in the form that spreadsheets agree on: with line ends as in RFC 4180, dates
 * as yyyy-MM-dd and Western digits in every language.
 */
class CsvTableWriter(
    private val out: Appendable,
    private val style: CsvStyle,
    private val timeZone: TimeZone = TimeZone.getDefault()
) {
    private val day = formatter("yyyy-MM-dd")
    private val time = formatter("HH:mm:ss")

    /** The beginning of the file. */
    fun addHeadings(headings: List<String>) {
        out.append(CsvFormat.BYTE_ORDER_MARK)
        addLine(headings.map(CsvFormat::text))
    }

    fun addRow(cells: List<ExportCell>) = addLine(cells.map(::write))

    private fun write(cell: ExportCell): String = when (cell) {
        ExportCell.Empty -> ""
        is ExportCell.Text -> CsvFormat.text(cell.value)
        // No text: a minus in front of a number is no formula
        is ExportCell.Number -> MoneyFormatter.plain(cell.value, cell.decimals).replace('.', style.decimalSign)
        is ExportCell.Day -> day.format(Date(cell.millis))
        is ExportCell.Time -> time.format(Date(cell.millis))
    }

    private fun addLine(cells: List<String>) {
        cells.joinTo(out, separator = style.separator.toString(), postfix = "\r\n")
    }

    private fun formatter(pattern: String) = SimpleDateFormat(pattern, Locale.US).apply { timeZone = this@CsvTableWriter.timeZone }
}
