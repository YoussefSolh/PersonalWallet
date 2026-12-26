package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sentence.NamedCategory
import com.youssefsolh.personalwallet.domain.sentence.NamedWallet
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.forSearch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Questions with what has to be read from them, as described in `resources/questions/FORM.txt`. */
internal class QuestionFile(lines: List<String>) {

    class Line(val question: String, val accepted: List<String>)

    enum class Mark { RIGHT, WRONG, NOT_UNDERSTOOD }

    private val header = lines.map { it.trim() }.filter { it.startsWith("@") }.map { it.drop(1).split(Regex("\\s+"), limit = 2) }.groupBy({ it[0] }, { it[1] })

    val language = header.getValue("language").single()
    val lines: List<Line> = lines.map { it.trim() }.filter { '|' in it && !it.startsWith("@") && !it.startsWith("//") }.map { line ->
        val parts = line.split('|').map { it.trim() }
        Line(parts[0], parts.drop(1).map(::tidy))
    }

    private val zone = TimeZone.getTimeZone(header["zone"]?.single() ?: "UTC")
    private val firstDayOfWeek = WEEKDAYS.indexOf(header["week"]?.single() ?: "monday") + 1

    val context = QuestionContext(
        now = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.ROOT).apply { timeZone = zone }.parse(header.getValue("now").single())!!.time,
        zone = zone,
        periods = Periods(monthStartDay = header["month"]?.single()?.toInt() ?: 1, zone = zone, firstDayOfWeek = firstDayOfWeek),
        wallets = entries("wallet").map { (id, rest) -> rest.split(' ', limit = 2).let { NamedWallet(id, it[1], it[0]) } },
        cards = entries("card").map { (id, name) -> NamedCard(id, name) },
        categories = entries("category").map { (id, name) -> NamedCategory(id.removePrefix("+"), name, if (id.startsWith("+")) TransactionType.INCOME else TransactionType.EXPENSE) },
        tags = header["tag"].orEmpty(),
        people = header["person"].orEmpty(),
        descriptions = header["description"].orEmpty(),
        defaultCurrency = header["currency"]?.single(),
        monthFirst = header["dates"]?.single()?.let { it == "month-first" }
    )

    private val reader = QuestionReader()

    private fun entries(name: String) = header[name].orEmpty().map { entry -> entry.split(Regex("\\s+"), limit = 2).let { it[0] to it[1] } }

    fun read(question: String): String = reader.read(question, language, context)?.let(::written) ?: NONE

    fun mark(line: Line): Mark {
        val read = read(line.question)
        return when {
            line.accepted.any { isSame(it, read) } -> Mark.RIGHT
            read == NONE -> Mark.NOT_UNDERSTOOD
            else -> Mark.WRONG
        }
    }

    /** The words that are looked for may lack the article, or have another ending: "пицца", "пиццу" and "пицц" are the same. */
    private fun isSame(wanted: String, read: String): Boolean {
        val (wantedText, wantedRest) = withoutText(wanted)
        val (readText, readRest) = withoutText(read)
        if (wantedRest != readRest || (wantedText == null) != (readText == null)) return false
        if (wantedText == null || readText == null) return true
        if (haveSameStems(wantedText, readText)) return true
        return wantedText.contains(readText) && readText.length * 2 >= wantedText.length || readText.contains(wantedText) && readText.length <= wantedText.length + 3
    }

    private fun haveSameStems(wanted: String, read: String): Boolean {
        val vocabulary = requireNotNull(QuestionVocabulary.of(language))
        val pairs = wanted.split(' ').zip(read.split(' '))
        return wanted.count { it == ' ' } == read.count { it == ' ' } &&
            pairs.all { (one, other) -> vocabulary.endingsOff(one).intersect(vocabulary.endingsOff(other).toSet()).isNotEmpty() }
    }

    private fun withoutText(form: String): Pair<String?, Set<String>> {
        val text = TEXT.find(form)?.groupValues?.get(1)?.forSearch()
        return text to form.replace(TEXT, "").split(PARTS).filter { it.isNotBlank() }.map { it.trim() }.toSet()
    }

    private fun written(question: Question): String = buildList {
        add(
            when (question.kind) {
                QuestionKind.SUM -> "sum"
                QuestionKind.COUNT -> "number"
                QuestionKind.AVERAGE -> "average"
                QuestionKind.BIGGEST -> "biggest"
                QuestionKind.BALANCE -> "balance"
                QuestionKind.BUDGET_LEFT -> "budget-left"
                QuestionKind.COMPARE -> "compare"
            }
        )
        if (question.type == TransactionType.INCOME) add("income")
        if (question.type == null && question.kind in listOf(QuestionKind.COUNT, QuestionKind.BIGGEST)) add("any")
        question.per?.let { add("per=${it.name.lowercase()}") }
        question.categoryId?.let { add("category=$it") }
        question.walletId?.let { add("wallet=$it") }
        question.debitCardId?.let { add("card=$it") }
        question.person?.let { add("person=\"$it\"") }
        question.tag?.let { add("tag=\"$it\"") }
        question.text?.let { add("words=\"$it\"") }
        question.period?.let { add("when=${written(it)}") }
        question.comparedWith?.let { add("with=${written(it)}") }
    }.joinToString(" ")

    private fun written(period: QuestionPeriod): String =
        if (period.first == period.last) date(period.first) else "${date(period.first)}..${date(period.last)}"

    private fun date(day: Long): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(day * LocalDays.DAY_MILLIS)

    /** One word for a month or a year saves whoever writes the questions from counting days: "2026-03", "2025". */
    private fun tidy(form: String): String = form.replace(SHORT_PERIOD) { match ->
        val (name, year, month) = match.destructured
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year.toInt(), if (month.isEmpty()) 11 else month.toInt() - 1, 1)
        }
        val last = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        if (month.isEmpty()) "$name=$year-01-01..$year-12-31" else "$name=$year-$month-01..$year-$month-$last"
    }.replace(" expense", "").trim()

    companion object {
        const val NONE = "none"
        private val WEEKDAYS = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")
        private val TEXT = Regex("words=\"([^\"]*)\"")
        private val PARTS = Regex(" (?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)")
        private val SHORT_PERIOD = Regex("(when|with)=(\\d{4})(?:-(\\d{2}))?(?![-.\\d])")

        fun of(resource: String): QuestionFile =
            QuestionFile(requireNotNull(QuestionFile::class.java.getResourceAsStream("/questions/$resource")) { resource }.bufferedReader().readLines())
    }
}
