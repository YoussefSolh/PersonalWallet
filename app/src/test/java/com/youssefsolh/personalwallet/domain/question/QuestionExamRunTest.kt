package com.youssefsolh.personalwallet.domain.question

import org.junit.Test

class QuestionExamRunTest {
    @Test
    fun run() {
        val out = StringBuilder()
        for (language in listOf("en", "ar", "es", "fr", "pt", "id", "hi", "bn", "zh", "ru")) {
            val file = QuestionFile.of("exam/$language.txt")
            val marks = file.lines.groupingBy { file.mark(it) }.eachCount()
            out.append("EXAM $language of ${file.lines.size}: right ${marks[QuestionFile.Mark.RIGHT] ?: 0} not understood ${marks[QuestionFile.Mark.NOT_UNDERSTOOD] ?: 0} WRONG ${marks[QuestionFile.Mark.WRONG] ?: 0}\n")
            file.lines.filter { file.mark(it) != QuestionFile.Mark.RIGHT }.forEach {
                out.append("LINE $language ${file.mark(it)}: ${it.question} => wanted ${it.accepted} read ${file.read(it.question)}\n")
            }
        }
        throw AssertionError(out.toString())
    }
}
