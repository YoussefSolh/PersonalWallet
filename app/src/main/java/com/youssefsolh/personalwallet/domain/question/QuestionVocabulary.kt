package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.ReportGranularity
import com.youssefsolh.personalwallet.domain.sentence.Phrases
import com.youssefsolh.personalwallet.domain.sentence.Phrases.Companion.pieces
import com.youssefsolh.personalwallet.domain.sentence.Tokenizer
import com.youssefsolh.personalwallet.domain.sentence.Vocabulary
import java.util.concurrent.ConcurrentHashMap

/** What a phrase in a question says. One phrase can say several things. */
internal enum class Cue {
    HOW_MUCH, HOW_MANY, SPENDING, SPENT, INCOME, EARNED, PURCHASES, ENTRIES, DOING,
    AVERAGE, PER_DAY, PER_WEEK, PER_MONTH, PER_YEAR, PER_ENTRY, BIGGEST,
    BALANCE, LEFT, BUDGET, OWES_ME, I_OWE, COMPARE, PERIOD_BEFORE, ALL_TIME,
    OTHERS, FILLER, AND, UNSUPPORTED
}

/** [QuestionWords] made ready for looking things up, with the [sentences] that a language already has. */
internal class QuestionVocabulary private constructor(val words: QuestionWords, val sentences: Vocabulary) {

    val cues: Phrases<Set<Cue>> = Phrases(
        listOf(
            Cue.HOW_MUCH to words.howMuch, Cue.HOW_MANY to words.howMany, Cue.SPENDING to words.spending, Cue.SPENT to words.spent,
            Cue.INCOME to words.income, Cue.EARNED to words.earned, Cue.PURCHASES to words.purchases, Cue.ENTRIES to words.entries,
            Cue.DOING to words.doing, Cue.AVERAGE to words.average, Cue.PER_DAY to words.perDay, Cue.PER_WEEK to words.perWeek,
            Cue.PER_MONTH to words.perMonth, Cue.PER_YEAR to words.perYear, Cue.PER_ENTRY to words.perEntry, Cue.BIGGEST to words.biggest,
            Cue.BALANCE to words.balance, Cue.LEFT to words.left, Cue.BUDGET to words.budget, Cue.OWES_ME to words.owesMe, Cue.I_OWE to words.iOwe,
            Cue.COMPARE to words.compare, Cue.PERIOD_BEFORE to words.periodBefore, Cue.ALL_TIME to words.allTime, Cue.OTHERS to words.others, Cue.FILLER to words.fillers + ", " + words.beforeRange,
            Cue.AND to words.ands, Cue.UNSUPPORTED to words.unsupported
        ).flatMap { (cue, list) -> list.pieces().map { it to cue } }
            .groupBy({ (phrase, _) -> with(Tokenizer) { phrase.toKey() } }, { it.second })
            .map { (phrase, cues) -> phrase to cues.toSet() }
    )

    val tokenizer = Tokenizer(
        prefixes = keys(sentences.words.prefixes) + keys(words.elisions), suffixes = keys(sentences.words.suffixes), wholeWords = sentences.words.wholeWords.pieces() + words.wholeWords.pieces()
    )
    val moreMonths = Phrases.numbered(words.moreMonths, first = 1)

    val owesMeAround = around(words.owesMeAround)
    val iOweAround = around(words.iOweAround)

    val periods = Phrases(words.periods.flatMap { (period, list) -> list.pieces().map { it to period } })
    val periodsUntilToday = Phrases(words.periodsUntilToday.flatMap { (period, list) -> list.pieces().map { it to period } })
    val beforeLast = Phrases.of(words.beforeLast)
    val afterLast = Phrases.of(words.afterLast)
    val lastUnits = Phrases(words.lastUnits.pieces().map { entry ->
        val (number, unit) = entry.substringAfter('=').split(' ')
        entry.substringBefore('=') to (number.toInt() to ReportGranularity.valueOf(unit.uppercase()))
    })
    val units = Phrases(
        listOf(
            ReportGranularity.DAY to words.dayUnits, ReportGranularity.WEEK to words.weekUnits,
            ReportGranularity.MONTH to words.monthUnits, ReportGranularity.YEAR to words.yearUnits
        ).flatMap { (unit, list) -> list.pieces().map { it to unit } }
    )
    val beforeSince = Phrases.of(words.beforeSince)
    val afterSince = Phrases.of(words.afterSince)
    val untilNow = Phrases.of(words.untilNow)
    val beforeRange = Phrases.of(words.beforeRange)
    val rangeJoins = Phrases.of(words.rangeJoins)
    val rangeAnds = Phrases.of(words.rangeAnds)
    val afterRange = Phrases.of(words.afterRange)
    val beforePeriod = Phrases.of(words.beforePeriod)
    val afterPeriod = Phrases.of(words.afterPeriod)
    val beforeWallet = Phrases.of(words.beforeWallet)
    val afterWallet = Phrases.of(words.afterWallet)
    val labels = Phrases.of(words.labels)
    val currencies = Phrases(sentences.currencies)

    val perStep = Phrases.of(listOf(words.perDay, words.perWeek, words.perMonth, words.perYear).joinToString())
    val rangePrefix = with(Tokenizer) { words.rangePrefix.toKey() }
    val andPrefix = with(Tokenizer) { words.andPrefix.toKey() }

    private val nameEndings = keys(words.nameEndings).sortedByDescending { it.length }
    val textPrefixes = keys(words.textPrefixes).sortedByDescending { it.length }
    val textSuffixes = keys(words.textSuffixes).sortedByDescending { it.length }

    /** What can be left of a word without its ending, the longest first, and the word itself. */
    fun stemsOf(key: String): List<String> =
        (listOf(key) + nameEndings.filter { key.endsWith(it) && key.length - it.length >= words.shortestStem }.map(key::removeSuffix)).distinct()

    companion object {
        private val known = ConcurrentHashMap<String, QuestionVocabulary>()

        fun of(language: String): QuestionVocabulary? {
            known[language]?.let { return it }
            val words = QuestionWords.of(language) ?: return null
            val sentences = Vocabulary.of(language) ?: return null
            return QuestionVocabulary(words, sentences).also { known[language] = it }
        }

        private fun around(list: String) = list.pieces().map { Phrases.of(it.substringBefore('=')) to Phrases.of(it.substringAfter('=')) }

        private fun keys(list: String): List<String> = list.pieces().map { with(Tokenizer) { it.toKey() } }
    }
}
