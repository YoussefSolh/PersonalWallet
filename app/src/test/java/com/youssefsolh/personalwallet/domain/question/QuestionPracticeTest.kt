package com.youssefsolh.personalwallet.domain.question

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * The questions in `resources/questions/practice` were written by the author of the rules, and those in `first` and `second` by
 * others for the two exams. The second one decided which languages are offered, see [QuestionWords.offered] and docs/DECISIONS.md.
 * The rules have been improved with all of them since, so they prove nothing any more, but keep what has been reached.
 */
class QuestionPracticeTest {

    @Test
    fun `every question of the first practice is read as it is meant`() {
        for (language in LANGUAGES) assertMistakes("practice/$language.txt", notUnderstood = 0, wrong = 0)
    }

    /** Four sets that were written before looking at how the rules read them. What is still missed is counted, so that nothing gets worse. */
    @Test
    fun `the later practice gets no worse`() {
        val missed = mapOf("1/bn" to (1 to 0), "2/en" to (1 to 0), "2/id" to (0 to 1), "3/en" to (0 to 1), "3/id" to (1 to 0))
        for (set in 1..4) for (language in LANGUAGES) {
            val (notUnderstood, wrong) = missed["$set/$language"] ?: (0 to 0)
            assertMistakes("practice/$set/$language.txt", notUnderstood, wrong)
        }
    }

    @Test
    fun `the first exam gets no worse`() {
        for (language in LANGUAGES) assertMistakes("first/$language.txt", notUnderstood = if (language in listOf("pt", "hi", "ru")) 1 else 0, wrong = 0)
    }

    /** Not understood, and wrong. In the languages that are offered nothing is wrong any more. */
    @Test
    fun `the second exam gets no worse`() {
        val missed = mapOf(
            "en" to (9 to 0), "pt" to (3 to 0), "id" to (6 to 0), "bn" to (6 to 0), "zh" to (8 to 0), "ru" to (8 to 0),
            "ar" to (10 to 3), "es" to (10 to 1), "fr" to (9 to 3), "hi" to (9 to 5)
        )
        for ((language, mistakes) in missed) assertMistakes("second/$language.txt", notUnderstood = mistakes.first, wrong = mistakes.second)
    }

    @Test
    fun `another ending is the same word, and another word is not`() {
        val file = QuestionFile(
            """
            @language ru
            @now 2026-10-14T19:20
            Сколько я потратил на стрижку? | sum words="стрижка"
            Сколько я потратил на стрижку? | sum words="пицца"
            """.trimIndent().lines()
        )
        assertThat(file.lines.map(file::mark)).containsExactly(QuestionFile.Mark.RIGHT, QuestionFile.Mark.WRONG).inOrder()
    }

    private fun assertMistakes(path: String, notUnderstood: Int, wrong: Int) {
        val file = QuestionFile.of(path)
        val marks = file.lines.map { it to file.mark(it) }
        val mistakes = marks.filter { it.second != QuestionFile.Mark.RIGHT }
            .joinToString("\n", prefix = "$path\n") { (line, _) -> "${line.question}\n    wanted ${line.accepted}\n    read   ${file.read(line.question)}" }
        assertWithMessage(mistakes).that(marks.count { it.second == QuestionFile.Mark.WRONG }).isAtMost(wrong)
        assertWithMessage(mistakes).that(marks.count { it.second != QuestionFile.Mark.RIGHT }).isAtMost(notUnderstood + wrong)
    }

    private companion object {
        val LANGUAGES = listOf("en", "ar", "es", "fr", "pt", "id", "hi", "bn", "zh", "ru")
    }
}
