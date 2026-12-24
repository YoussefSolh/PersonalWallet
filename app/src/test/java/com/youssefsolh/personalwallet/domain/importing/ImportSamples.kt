package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The made-up files in src/test/resources/import, and their entries as short lines of text for comparing them. */
object ImportSamples {

    val utc: TimeZone = TimeZone.getTimeZone("UTC")

    /** 31 December 2026, 12:00 UTC. */
    const val NOW = 1_798_718_400_000L

    /** The names of the built-in categories, read from the texts of the app. Unit tests run in the folder of the module. */
    val builtInNames: Map<String, Set<String>> by lazy {
        val texts = File("src/main/res").listFiles { file -> File(file, "strings.xml").exists() }.orEmpty().map { folder ->
            Regex("<string name=\"category_(\\w+)\">(.*?)</string>").findAll(File(folder, "strings.xml").readText())
                .associate { it.groupValues[1] to it.groupValues[2].replace("&amp;", "&").replace("\\'", "'") }
        }
        DefaultCategories.getDefaultCategories().associate { category -> category.id to texts.mapNotNull { it[category.id] }.toSet() }
    }

    fun bytes(name: String): ByteArray =
        requireNotNull(javaClass.getResourceAsStream("/import/$name")) { "No sample $name" }.use { it.readBytes() }

    fun table(name: String): CsvTable = CsvTable.read(FileText.decode(bytes(name)))

    fun finder(table: CsvTable, currency: String = "USD", locale: Locale = Locale.UK) =
        ReadingFinder(table, defaultCurrency = currency, now = NOW, locale = locale)

    fun read(table: CsvTable, reading: FileReading = finder(table).find()): FileContent =
        EntryReader(table, reading, NOW, utc).read()

    fun read(name: String): FileContent = read(table(name))

    /**
     * "2026-03-03 10:00 TRANSFER 100.00 USD Cash -> Bank 92.40 EUR | category | description".
     * Noon stands for an entry without a time of day, so it is left out.
     */
    fun line(entry: FileEntry): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).apply { timeZone = utc }.format(Date(entry.time)).removeSuffix(" 12:00")
        val to = entry.toWallet?.let { wallet ->
            " -> ${wallet.name}".trimEnd() + entry.receivedAmount?.let { " ${it.toPlainString()} ${wallet.currency}" }.orEmpty()
        }.orEmpty()
        val category = entry.category?.let { " | " + listOfNotNull(it.parent, it.name).joinToString(" > ") }.orEmpty()
        val description = if (entry.description.isEmpty()) "" else " | ${entry.description}"
        return "$time ${entry.kind} ${entry.amount.toPlainString()} ${entry.wallet.currency} ${entry.wallet.name}".trimEnd() + to + category + description
    }

    fun lines(content: FileContent): List<String> = content.entries.map { line(it) }
}
