package com.youssefsolh.personalwallet.domain.question

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.sentence.Phrases.Companion.pieces
import com.youssefsolh.personalwallet.domain.sentence.Tokenizer
import org.junit.Test

class QuestionWordsTest {

    /** "Él" and "el" are the same word here, so one can't be a small word and the other one that makes a question unclear. */
    @Test
    fun `no word is small and not supported at once, also without its accents`() {
        for (language in LANGUAGES) {
            val words = QuestionWords.of(language)!!
            fun keys(list: String) = list.pieces().map { with(Tokenizer) { it.toKey() } }.toSet()
            val unsupported = keys(words.unsupported) + keys(words.others) + keys(words.showing)
            val understood = listOf(
                words.fillers, words.howMuch, words.howMany, words.spending, words.spent, words.income, words.earned, words.purchases, words.entries, words.doing,
                words.average, words.perDay, words.perWeek, words.perMonth, words.perYear, words.perEntry, words.biggest, words.balance, words.left, words.budget,
                words.owesMe, words.iOwe, words.compare, words.periodBefore
            ).flatMap(::keys).toSet()
            assertWithMessage(language).that(unsupported intersect understood).isEmpty()
            assertWithMessage(language).that(keys(words.fillers) intersect keys(words.ands)).isEmpty()
        }
    }

    @Test
    fun `only languages with words can be offered`() {
        for (language in QuestionWords.offered) assertThat(QuestionWords.of(language)).isNotNull()
        assertThat(QuestionWords.isOffered("de")).isFalse()
        assertThat(QuestionWords.of("in")).isSameInstanceAs(QuestionWords.of("id"))
    }

    private companion object {
        val LANGUAGES = listOf("en", "ar", "es", "fr", "pt", "id", "hi", "bn", "zh", "ru")
    }
}
