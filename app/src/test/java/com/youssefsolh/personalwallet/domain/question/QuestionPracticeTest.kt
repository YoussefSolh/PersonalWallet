package com.youssefsolh.personalwallet.domain.question

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Practice, not an exam: the questions in `resources/questions/practice` were written by the author of the rules. They keep what
 * has been reached. An exam by others decides which languages are offered, see [QuestionWords.offered].
 */
class QuestionPracticeTest {

    @Test
    fun `every question of the practice is read as it is meant, or not understood where it should not be`() {
        for (language in listOf("en", "ar", "es", "fr", "pt", "id", "hi", "bn", "zh", "ru")) {
            val file = QuestionFile.of("practice/$language.txt")
            val mistakes = file.lines.filter { file.mark(it) != QuestionFile.Mark.RIGHT }
                .map { "${it.question}\n    wanted ${it.accepted}\n    read   ${file.read(it.question)}" }
            assertWithMessage(mistakes.joinToString("\n", prefix = "$language\n")).that(mistakes).isEmpty()
        }
    }
}
