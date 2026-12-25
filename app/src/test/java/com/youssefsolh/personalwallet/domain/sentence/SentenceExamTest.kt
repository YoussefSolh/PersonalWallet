package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Reads 200 sentences in each language, written by someone who did not know the rules of the reader,
 * and counts per field what is right, what is empty and what is wrong. A language that misses the
 * goal is printed too, but must not be offered.
 *
 * The sentences are in `resources/sentences/<language>.txt`. A quarter of them is kept apart in
 * `sentences/last` and read only when the environment variable SENTENCES_LAST is set, so that
 * nobody makes rules for them.
 *
 * A line is `sentence | amount | other fields | description`:
 * - `-` means that the field must stay empty, and `3.50/-` that both 3.50 and nothing are right;
 * - a field that is not written down must stay empty. Without `income`, an expense is right as well;
 * - `~` among the other fields: only the amount and the `other` kind, if it is there, are looked at;
 * - words of the description in brackets may stay or go, and `~` stands for any description.
 */
class SentenceExamTest {

    @Test fun english() = exam("en")
    @Test fun arabic() = exam("ar")
    @Test fun spanish() = exam("es")
    @Test fun french() = exam("fr")
    @Test fun portuguese() = exam("pt")
    @Test fun russian() = exam("ru")
    @Test fun indonesian() = exam("id")
    @Test fun hindi() = exam("hi")
    @Test fun bengali() = exam("bn")
    @Test fun chinese() = exam("zh")

    /** The goal is for all 200 sentences. The 50 are printed alone too, to show whether they went worse than the others. */
    @Test
    fun `all sentences, with those kept for the end`() {
        assumeTrue(System.getenv("SENTENCES_LAST") != null)
        val missed = LANGUAGES.mapNotNull { language ->
            val last = Score().also { grade(read("last/$language"), it) }
            println(last.report("$language, kept for the end"))
            val all = Score().also { grade(read(language), it) }.also { grade(read("last/$language"), it) }
            println("$language, all: ${all.summary()}")
            val (right, _, wrong) = all.amounts
            "$language: ${all.summary()}".takeIf { SentenceWords.isOffered(language) && (right < LEAST_RIGHT || wrong > MOST_WRONG) }
        }
        assertTrue(missed.joinToString("; "), missed.isEmpty())
    }

    @Test
    fun `every language has 150 sentences and 50 for the end, none of them twice`() {
        LANGUAGES.forEach { language ->
            val open = read(language).questions
            val last = read("last/$language").questions
            assertEquals(language, 150, open.size)
            assertEquals(language, 50, last.size)
            assertEquals(language, 200, (open + last).distinctBy { it.text }.size)
        }
    }

    /** Fails when the goal is out of reach, even if all the sentences kept for the end were read right. */
    private fun exam(language: String) {
        val score = Score().also { grade(read(language), it) }
        println(score.report(language))
        val (right, empty, wrong) = score.amounts
        val kept = 200 - (right + empty + wrong)
        val inReach = right + kept >= LEAST_RIGHT && wrong <= MOST_WRONG
        assertTrue("$language: ${score.summary()}", inReach || !SentenceWords.isOffered(language))
    }

    private fun grade(exam: Exam, score: Score) {
        val reader = SentenceReader()
        exam.questions.forEach { question ->
            val answer = reader.read(question.text, exam.language, exam.context)
            question.expected.forEach { (field, accepted) ->
                val given = answer.field(field, exam.context)
                val result = when {
                    field == DESCRIPTION -> if (describes(given.orEmpty(), accepted.single().orEmpty())) RIGHT else WRONG
                    accepted.any { same(it, given) } -> RIGHT
                    given == null -> EMPTY
                    else -> WRONG
                }
                score.add(field, result, question.text, accepted.joinToString("/") { it ?: "-" }, given)
            }
        }
    }

    private fun ReadSentence.field(field: String, context: SentenceContext): String? = when (field) {
        AMOUNT -> amount?.toPlainString()
        "currency" -> currency
        "type" -> type?.takeIf { it == TransactionType.INCOME }?.name
        "day" -> day?.let { LocalDate.ofEpochDay(it).toString() }
        "wallet" -> walletId
        "category" -> categoryId
        "tags" -> tags.takeIf { it.isNotEmpty() }?.joinToString(" ")
        "other" -> otherKind?.name
        else -> description
    }

    private fun same(expected: String?, given: String?): Boolean {
        if (expected == null || given == null) return expected == given
        val number = expected.toBigDecimalOrNull() ?: return expected == given
        return given.toBigDecimalOrNull()?.compareTo(number) == 0
    }

    /** Compares letters and digits only: spaces and marks around what was taken out are no mistake. */
    private fun describes(given: String, expected: String): Boolean {
        if (expected == "~") return true
        val pattern = expected.split(BRACKETS).mapIndexed { index, part ->
            // Split at the brackets, every second part was inside them
            if (index % 2 == 0) Regex.escape(bare(part)) else part.split(' ').joinToString("") { "(${Regex.escape(bare(it))})?" }
        }
        return Regex(pattern.joinToString("")).matches(bare(given))
    }

    private fun bare(text: String): String = text.lowercase().filterNot { it.isWhitespace() || it in MARKS }

    private class Question(val text: String, val expected: Map<String, List<String?>>)

    private class Exam(val language: String, val context: SentenceContext, val questions: List<Question>)

    private fun read(name: String): Exam {
        val lines = requireNotNull(javaClass.getResourceAsStream("/sentences/$name.txt")) { name }
            .bufferedReader().readLines().filterNot { it.isBlank() || it.startsWith("//") }
        val (head, questions) = lines.partition { it.startsWith("@") }
        fun head(key: String) = head.filter { it.startsWith("@$key ") }.map { it.substringAfter(' ') }

        val zone = head("zone").single()
        val (decimal, grouping) = head("separators").single().split(' ').map(::separator)
        val context = SentenceContext(
            now = LocalDateTime.parse(head("now").single()).atZone(ZoneId.of(zone)).toInstant().toEpochMilli(),
            zone = TimeZone.getTimeZone(zone),
            wallets = head("wallet").map { line ->
                line.split(' ', limit = 3).let { (id, currency, title) -> NamedWallet(id, title, currency) }
            },
            categories = head("category").map { line ->
                line.split(' ', limit = 2).let { (id, title) ->
                    NamedCategory(id, title, if (id.startsWith("+")) TransactionType.INCOME else TransactionType.EXPENSE)
                }
            },
            currencies = head("currency").map { line ->
                line.split(' ', limit = 2).let { (code, symbol) -> NamedCurrency(code, symbol, if (code == "IDR") 0 else 2) }
            },
            defaultWalletId = "cash",
            decimalSeparator = decimal,
            groupingSeparator = grouping,
            // The United States and China write the month before the day
            monthFirst = zone == "America/New_York" || zone == "Asia/Shanghai"
        )
        return Exam(head("language").single(), context, questions.map(::question))
    }

    private fun separator(text: String): Char = if (text.startsWith("U+")) text.drop(2).toInt(16).toChar() else text.single()

    private fun question(line: String): Question {
        val (text, amount, others, description) = line.split('|').map { it.trim() }
        val words = others.split(' ').filter { it.isNotEmpty() }
        val expected = linkedMapOf(AMOUNT to alternatives(amount))
        if ("~" !in words) {
            listOf("currency", "type", "day", "wallet", "category", "tags", "other").forEach { expected[it] = listOf(null) }
            words.filter { it.startsWith("#") }.takeIf { it.isNotEmpty() }
                ?.let { tags -> expected["tags"] = listOf(tags.joinToString(" ") { it.drop(1) }) }
            expected[DESCRIPTION] = listOf(description)
        }
        words.filterNot { it == "~" || it.startsWith("#") }.forEach { word ->
            if (word.startsWith("income")) {
                expected["type"] = alternatives(word).map { it?.uppercase() }
            } else {
                expected[word.substringBefore('=')] = alternatives(word.substringAfter('='))
            }
        }
        return Question(text, expected)
    }

    private fun alternatives(text: String): List<String?> = text.split('/').map { it.takeIf { value -> value != "-" } }

    private class Score {
        private val counts = linkedMapOf<String, IntArray>()
        private val mistakes = mutableListOf<String>()

        val amounts: IntArray get() = counts.getValue(AMOUNT)

        fun add(field: String, result: Int, text: String, expected: String, given: String?) {
            counts.getOrPut(field) { IntArray(3) }[result]++
            if (result != RIGHT) mistakes += "  $field ${if (result == EMPTY) "empty" else "WRONG"}: $text -> $given instead of $expected"
        }

        fun summary(): String = counts.entries.joinToString { (field, count) ->
            "$field ${count[RIGHT]} right ${count[EMPTY]} empty ${count[WRONG]} wrong"
        }

        fun report(language: String): String = (listOf("$language: ${summary()}") + mistakes).joinToString("\n")
    }

    private companion object {
        val LANGUAGES = listOf("en", "ar", "es", "fr", "pt", "ru", "id", "hi", "bn", "zh")
        const val AMOUNT = "amount"
        const val DESCRIPTION = "description"

        /** The goal for the amounts of 200 sentences: 95 percent right, and not more than 1 percent wrong. */
        const val LEAST_RIGHT = 190
        const val MOST_WRONG = 2

        const val RIGHT = 0
        const val EMPTY = 1
        const val WRONG = 2
        val BRACKETS = Regex("[()]")
        const val MARKS = ".,:;-–'’\"()،؛。，：；।"
    }
}
