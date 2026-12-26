package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.model.TransactionType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reads 200 sentences in each language, written by someone who did not know the rules of the reader,
 * and counts per field what is right, what is empty and what is wrong. A language that misses the
 * goal must not be offered.
 *
 * The sentences are in `resources/sentences/<language>.txt`. The rules at commit 89eb9aa were judged by them without
 * their author having seen one. Since then they only make sure that nothing gets worse: whether a later version
 * understands more takes sentences that nobody who works on the rules has read.
 *
 * At the end of these files are about 40 more for five languages, which judged commit 19edb9d in a review, and one with
 * two prices for each language.
 *
 * `sentences/second` has 60 more for each language, most of them with several numbers, which judged the rules at commit
 * c34aeac. `sentences/third` has 60 for Russian and Indonesian, which missed the goal of the second, with thousands as
 * people there write them; they judged commit 46fb7d4. `sentences/fourth` has 300 ordinary ones for Russian and 60 with
 * several numbers, by two authors, which judged commit 4c3897f. Lines with `==` say of what kind the sentences below them are.
 *
 * A line is `sentence | amount | other fields | description`:
 * - `-` means that the field must stay empty, and `3.50/-` that both 3.50 and nothing are right;
 * - a field that is not written down must stay empty. Without `income`, an expense is right as well;
 * - `category=*` allows every category that is not one for income, and none;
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

    @Test
    fun `every language has its 200 sentences and those that were added, none of them twice`() {
        LANGUAGES.forEach { language -> assertEquals(language, 201 + (ADDED[language] ?: 0), read(language).questions.distinctBy { it.text }.size) }
    }

    @Test
    fun `the second 60 sentences`() {
        examOfSixty("second", SECOND_LEAST_RIGHT)
    }

    @Test
    fun `the third 60 sentences`() {
        examOfSixty("third", THIRD_LEAST_RIGHT)
    }

    @Test
    fun `the fourth exam, for Russian`() {
        val exam = read("fourth/ru")
        val (several, ordinary) = exam.questions.partition { it.kind.startsWith("numbers") }
        assertEquals(300 to 60, ordinary.size to several.size)
        val (ofOrdinary, ofSeveral) = listOf(ordinary, several).map { part ->
            Score().also { grade(Exam(exam.language, exam.context, part), it) }.also { println(it.report("fourth, ru, ${part.first().kind}")) }.amounts
        }
        assertTrue(ofOrdinary.joinToString(), ofOrdinary[RIGHT] >= FOURTH_LEAST_RIGHT && ofOrdinary[WRONG] == 0)
        // "Обои 6 рулонов по 1390 плюс клей 450 всего на кассе 8790" gives 450, see docs/DECISIONS.md
        assertTrue(ofSeveral.joinToString(), ofSeveral[RIGHT] >= FOURTH_LEAST_RIGHT_OF_SEVERAL && ofSeveral[WRONG] <= 1)
    }

    private fun examOfSixty(name: String, leastRight: Map<String, Int>) {
        val missed = leastRight.mapNotNull { (language, least) ->
            val exam = read("$name/$language")
            val score = Score().also { grade(exam, it) }
            println(score.report("$name, $language"))
            val kinds = exam.questions.groupBy { it.kind }.mapValues { (_, questions) ->
                Score().also { grade(Exam(exam.language, exam.context, questions), it) }
            }
            kinds.forEach { (kind, part) -> println("$name, $language, $kind: ${part.summary()}") }
            val good = score.amounts[RIGHT] >= least && score.amounts[WRONG] <= MOST_WRONG_OF_SIXTY &&
                kinds.getValue(ORDINARY).amounts[RIGHT] >= LEAST_ORDINARY_RIGHT
            "$language: ${score.summary()}".takeIf { !good && SentenceWords.isOffered(language) }
        }
        assertTrue(missed.joinToString("; "), missed.isEmpty())
    }

    @Test
    fun `the later sentences are 60 in each language, 10 of them ordinary, and none is there twice`() {
        LANGUAGES.forEach { language ->
            val names = listOf("second/$language") + if (language in THIRD_LEAST_RIGHT) listOf("third/$language") else emptyList()
            val later = names.map { read(it).questions }
            later.forEach { questions ->
                assertEquals(language, 60, questions.size)
                assertEquals(language, 10, questions.count { it.kind == ORDINARY })
            }
            val texts = (listOf(read(language).questions) + later).flatten().map { it.text }
            assertEquals(language, texts.size, texts.distinct().size)
        }
    }

    private fun exam(language: String) {
        val score = Score().also { grade(read(language), it) }
        println(score.report(language))
        val (right, _, wrong) = score.amounts
        assertTrue("$language: ${score.summary()}", right >= LEAST_RIGHT.getValue(language) && wrong <= MOST_WRONG || !SentenceWords.isOffered(language))
        MOST_MISSED.forEach { (field, most) ->
            // Indonesian says "makan siang" for lunch, and "makan" is a part of the name of a category
            val allowed = if (language == "id" && field == "category") 18 else most
            assertTrue("$language, $field: ${score.report(language)}", score.missed(field) <= allowed)
        }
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
        if (expected == null || given == null) return expected == given || expected == ANY_EXPENSE
        if (expected == ANY_EXPENSE) return !given.startsWith("+")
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

    private class Question(val text: String, val kind: String, val expected: Map<String, List<String?>>)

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
        var kind = ""
        val read = questions.mapNotNull { line ->
            if (line.startsWith("==")) null.also { kind = line.drop(2).trim() } else question(line, kind)
        }
        return Exam(head("language").single(), context, read)
    }

    private fun separator(text: String): Char = if (text.startsWith("U+")) text.drop(2).toInt(16).toChar() else text.single()

    private fun question(line: String, kind: String): Question {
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
        return Question(text, kind, expected)
    }

    private fun alternatives(text: String): List<String?> = text.split('/').map { it.takeIf { value -> value != "-" } }

    private class Score {
        private val counts = linkedMapOf<String, IntArray>()
        private val mistakes = mutableListOf<String>()

        val amounts: IntArray get() = counts.getValue(AMOUNT)

        fun missed(field: String): Int = counts[field]?.let { it[EMPTY] + it[WRONG] } ?: 0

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

        /** The goal for the amounts of 200 sentences: not more than 1 percent wrong. */
        const val MOST_WRONG = 2

        /** Known since a review of the rules at commit 19edb9d. */
        val ADDED = mapOf("en" to 38, "ar" to 39, "es" to 40, "fr" to 40, "id" to 40)

        /** The goal for the amounts of the second and the third 60, and of the 10 ordinary ones among them. */
        const val MOST_WRONG_OF_SIXTY = 1
        const val LEAST_ORDINARY_RIGHT = 9

        /**
         * About as many as are right now, so that no later rule loses more without being noticed. Of the second and the third 60
         * more were right at commit 46fb7d4. Since then a sentence with two bare numbers stays empty by decision.
         */
        val LEAST_RIGHT = mapOf(
            "en" to 231, "ar" to 235, "es" to 237, "fr" to 237, "pt" to 197,
            "ru" to 198, "id" to 237, "hi" to 197, "bn" to 196, "zh" to 199
        )
        val SECOND_LEAST_RIGHT = mapOf(
            "en" to 53, "ar" to 50, "es" to 54, "fr" to 53, "pt" to 53,
            "ru" to 56, "id" to 55, "hi" to 54, "bn" to 54, "zh" to 55
        )
        val THIRD_LEAST_RIGHT = mapOf("ru" to 58, "id" to 54)
        const val FOURTH_LEAST_RIGHT = 292
        const val FOURTH_LEAST_RIGHT_OF_SEVERAL = 27
        const val ORDINARY = "ordinary"
        const val ANY_EXPENSE = "*"

        /** How many of the other fields may be empty or wrong: about as many as there are. */
        val MOST_MISSED = mapOf("currency" to 3, "type" to 2, "day" to 2, "wallet" to 2, "category" to 6)

        const val RIGHT = 0
        const val EMPTY = 1
        const val WRONG = 2
        val BRACKETS = Regex("[()]")
        const val MARKS = ".,:;-–'’\"()،؛。，：；।"
    }
}
