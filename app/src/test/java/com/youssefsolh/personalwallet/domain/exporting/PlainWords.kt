package com.youssefsolh.personalwallet.domain.exporting

/** Names everything after itself, so that a test sees which word stands where. */
object PlainWords : ExportWords {
    override fun of(table: ExportTable): String = table.name
    override fun of(column: ExportColumn): String = column.name
    override fun of(word: ExportWord): String = word.name
    override fun ofCategory(id: String, storedName: String?): String = storedName.orEmpty()
    override val nameOrder: Comparator<String> = naturalOrder()
    override val photoFolder: String = "PHOTOS"
    override val explanationName: String = "EXPLANATION"
    override fun explanation(summary: ExportSummary): String = summary.rows.entries.joinToString("\n") { "${it.key} ${it.value}" }
}

/** The cell as a short text: "-12.50", "2026-03-15" and "10:30" are written by CsvTableWriter, which is tested for itself. */
internal fun List<ExportCell>.plain(): List<String> = map { cell ->
    when (cell) {
        ExportCell.Empty -> ""
        is ExportCell.Text -> cell.value
        is ExportCell.Number -> com.youssefsolh.personalwallet.domain.util.MoneyFormatter.plain(cell.value, cell.decimals)
        is ExportCell.Day -> "day ${cell.millis}"
        is ExportCell.Time -> "time ${cell.millis}"
    }
}
