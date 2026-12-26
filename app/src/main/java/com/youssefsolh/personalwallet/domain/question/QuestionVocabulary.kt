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
    THING, AVERAGE, PER_DAY, PER_WEEK, PER_MONTH, PER_YEAR, PER_ENTRY, BIGGEST,
    BALANCE, LEFT, BUDGET, OWES_ME, I_OWE, COMPARE, PERIOD_BEFORE, ALL_TIME,
    OTHERS, SHOWING, FILLER, AND, UNSUPPORTED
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
            Cue.COMPARE to words.compare, Cue.PERIOD_BEFORE to words.periodBefore, Cue.ALL_TIME to words.allTime, Cue.OTHERS to words.others,
            Cue.SHOWING to words.showing, Cue.FILLER to words.fillers + ", " + words.beforeRange + ", " + words.untilNow,
            Cue.AND to words.ands, Cue.UNSUPPORTED to words.unsupported, Cue.THING to words.oneThing.pieces().joinToString { it.substringBefore('=') }
        ).flatMap { (cue, list) -> list.pieces().map { it to cue } }
            .groupBy({ (phrase, _) -> with(Tokenizer) { phrase.toKey() } }, { it.second })
            .map { (phrase, cues) -> phrase to cues.toSet() }.let(::withInner)
    )

    val tokenizer = Tokenizer(
        prefixes = keys(sentences.words.prefixes) + keys(words.elisions), suffixes = keys(sentences.words.suffixes), wholeWords = sentences.words.wholeWords.pieces() + words.wholeWords.pieces()
    )
    val moreMonths = Phrases.numbered(words.moreMonths, first = 1)

    /** What to look for when one of these is meant. */
    val thingsAsWritten: Map<String, String> = with(Tokenizer) {
        words.oneThing.pieces().filter { '=' in it }.associate { it.substringBefore('=').toKey() to it.substringAfter('=').trim() }
    }
    val insideThing = Phrases.of(words.insideThing)
    val beforeVerb = Phrases.of(words.beforeVerb)
    val atEnd = Phrases.of(words.atEnd)
    val stepsOfAverage = Phrases(words.stepsOfAverage.pieces().map { it.substringBefore('=') to Cue.valueOf("PER_" + it.substringAfter('=').uppercase()) })
    val partsOfDay = Phrases.of(words.partsOfDay)
    val beforeThing = Phrases.of(words.beforeThing)
    val afterThing = Phrases.of(words.afterThing)
    val articles = Phrases.of(words.articles)
    val takesThing = Phrases.of(words.takesThing)
    val itCosts = Phrases.of(words.itCosts)
    val adverbEndings = keys(words.adverbEndings)
    val beforeMonthNumber = Phrases.of(words.beforeMonthNumber)
    val beforeLastMonth = Phrases.of(words.beforeLastMonth)
    val afterLastMonth = Phrases.of(words.afterLastMonth)
    val splitVerbs = around(words.splitVerbs)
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

    /**
     * "How much did I spend" says "how much" and "spend" as well. The lists would have to repeat all of these.
     */
    private fun withInner(phrases: List<Pair<String, Set<Cue>>>): List<Pair<String, Set<Cue>>> {
        val inner = INNER.map { (cue, _) -> cue to Phrases.of(phrases.filter { (_, cues) -> cue in cues && Cue.FILLER !in cues }.joinToString { it.first }) }
        return phrases.map { (phrase, cues) ->
            if (cues.any { it in WITHOUT_INNER }) return@map phrase to cues
            val tokens = Tokenizer().cut(phrase)
            phrase to cues + inner.filter { (cue, words) ->
                cues.any { it in INNER.getValue(cue) } && tokens.indices.any { place -> words.at(tokens, place) { _, length -> length < tokens.size } != null }
            }.map { it.first }
        }
    }

    /** Every word that the rules know, for finding out what a word with a typing error was meant to be. */
    val knownWords: Set<String> by lazy {
        val language = sentences.words
        val lists = listOf(
            words.howMuch, words.howMany, words.spending, words.spent, words.income, words.earned, words.purchases, words.entries, words.doing, words.average,
            words.perDay, words.perWeek, words.perMonth, words.perYear, words.perEntry, words.biggest, words.balance, words.left, words.budget, words.owesMe, words.iOwe,
            words.compare, words.periodBefore, words.allTime, words.beforeLast, words.afterLast, words.dayUnits, words.weekUnits, words.monthUnits, words.yearUnits,
            words.fillers, words.ands, words.atEnd, words.oneThing.replace('=', ' '), words.unsupported, words.others, words.showing, words.beforeSince, words.afterSince, words.untilNow, words.beforeRange,
            words.rangeJoins, words.afterRange, words.beforeThing, words.afterThing, words.articles, words.takesThing, words.itCosts, words.beforeWallet,
            words.afterWallet, words.labels, language.beforeDay, language.afterDay, language.tomorrow
        ) + words.periods.values + words.periodsUntilToday.values + words.moreMonths + language.months + language.weekdays + language.daysAgo.values +
            language.unclearWeekdays + words.lastUnits.pieces().map { it.substringBefore('=') } + language.numbers.pieces().map { it.substringBefore('=') }
        lists.flatMap { it.pieces() }.flatMap { tokenizer.cut(it) }.filter { it.isWord }.map { it.key }.toSet()
    }

    /** "How" and "much" */
    val askingWords: Set<String> by lazy {
        words.howMuch.pieces().map { tokenizer.cut(it) }.filter { it.size == 1 && it[0].isWord }.map { it[0].key }.toSet()
    }

    /** What can be left of a word without its ending, the longest first, and the word itself. */
    fun endingsOff(key: String): List<String> =
        (listOf(key) + nameEndings.filter { key.endsWith(it) && key.length - it.length >= words.shortestStem }.map(key::removeSuffix)).distinct()

    /** The same, and the first of the other forms that the language has for the word: "teeth" for "tooth". */
    fun stemsOf(key: String): List<String> = endingsOff(key).let { stems -> (stems + stems.mapNotNull(sameWords::get)).distinct() }

    private val sameWords: Map<String, String> = with(Tokenizer) {
        words.sameWords.pieces().map { group -> group.split('=').map { it.trim().toKey() } }.flatMap { group -> group.map { it to SAME + group.first() } }.toMap()
    }

    companion object {
        /** A letter that no language of the app has, so that a word with it is only like itself. */
        const val SAME = "\u0278"

        private val ASKING = setOf(Cue.HOW_MUCH, Cue.HOW_MANY)

        /** What can be inside a phrase that is listed for something else, and for what. */
        private val INNER = mapOf(
            Cue.HOW_MUCH to setOf(Cue.SPENDING, Cue.SPENT, Cue.INCOME, Cue.EARNED, Cue.BALANCE, Cue.LEFT, Cue.AVERAGE, Cue.PURCHASES, Cue.BIGGEST),
            Cue.SPENDING to ASKING, Cue.SPENT to ASKING + Cue.COMPARE, Cue.EARNED to ASKING, Cue.INCOME to ASKING,
            Cue.ENTRIES to ASKING, Cue.PURCHASES to ASKING, Cue.DOING to setOf(Cue.HOW_MANY), Cue.LEFT to ASKING
        )
        private val WITHOUT_INNER = setOf(Cue.FILLER, Cue.UNSUPPORTED, Cue.OTHERS, Cue.SHOWING, Cue.OWES_ME, Cue.I_OWE)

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
