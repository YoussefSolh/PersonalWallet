package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.sentence.Phrases.Companion.pieces
import java.math.BigDecimal

/** A number word: its value, and whether it changes what stands before it. */
internal class NumberWord(val value: BigDecimal, val kind: Kind) {
    enum class Kind { PLAIN, TIMES, PLUS }
}

/** [SentenceWords] made ready for looking things up. It takes a moment, so it is kept for each language. */
internal class Vocabulary private constructor(val words: SentenceWords) {
    val tokenizer = Tokenizer(prefixes = keys(words.prefixes), suffixes = keys(words.suffixes), wholeWords = words.wholeWords.pieces())

    val daysAgo = Phrases(words.daysAgo.flatMap { (days, list) -> list.pieces().map { it to days } })
    val weekdays = Phrases.numbered(words.weekdays)
    val unclearWeekdays = Phrases.numbered(words.unclearWeekdays)
    val beforeDay = Phrases.of(words.beforeDay)
    val afterDay = Phrases.of(words.afterDay)
    val months = Phrases.numbered(words.months, first = 1)
    val beforeDayNumber = Phrases.of(words.beforeDayNumber)
    val afterDayNumber = Phrases.of(words.afterDayNumber)
    val dayNumbers = Phrases(values(words.dayNumbers).map { (word, value) -> word to value.toInt() })
    val beforeHour = Phrases.of(words.beforeHour)
    val betweenDayAndMonth = Phrases.of(words.betweenDayAndMonth)
    val beforeAgo = Phrases.of(words.beforeAgo)
    val afterAgo = Phrases.of(words.afterAgo)
    val yearWords = Phrases.of(words.yearWords)
    val agoUnits = Phrases(words.dayWords.pieces().map { it to 1 } + words.weekWords.pieces().map { it to 7 })

    val numbers = Phrases(values(words.numbers).map { (word, value) ->
        word to when {
            value.startsWith("x") -> NumberWord(BigDecimal(value.drop(1)), NumberWord.Kind.TIMES)
            value.startsWith("+") -> NumberWord(BigDecimal(value.drop(1)), NumberWord.Kind.PLUS)
            else -> NumberWord(BigDecimal(value), NumberWord.Kind.PLAIN)
        }
    })
    val articles = Phrases.of(words.articles)
    val requests = Phrases.of(words.requests)
    val numberJoins = Phrases.of(words.numberJoins)
    val fractionsAfter = Phrases(values(words.fractionsAfter).map { (word, value) -> word to BigDecimal(value) })
    val fractionsBefore = Phrases(values(words.fractionsBefore).map { (word, value) -> word to BigDecimal(value) })
    val pointWords = Phrases.of(words.pointWords)
    val decimalJoins = Phrases.of(words.decimalJoins)

    val currencies: List<Pair<String, String>> =
        words.currencies.flatMap { (name, list) -> list.pieces().map { it to name } } + CurrencyFamilies.signs + currenciesOfCountries()
    val smallCoins = Phrases.of(words.smallCoins)
    val tenthCoins = Phrases.of(words.tenthCoins)
    val countedThings = Phrases.of(words.countedThings)
    val countedOne = Phrases.of(words.countedOne)
    val countedFew = Phrases.of(words.countedFew)
    val countedEndings = keys(words.countedEndings)
    val notCounted = keys(words.notCounted).toSet()
    val measuredThings = Phrases.of(words.measuredThings)
    val sizeJoins = Phrases.of(words.sizeJoins)
    val numberNames = Phrases.of(words.numberNames)
    val numberedOrBought = Phrases.of(words.numberedOrBought)
    val places = Phrases.of(words.places)
    val beforeClock = Phrases.of(words.beforeClock)
    val several = Phrases.of(words.several)
    val beforeInexact = Phrases.of(words.beforeInexact)
    val numberedThings = Phrases.of(words.numberedThings)
    val models = Phrases.of(SentenceWords.MODELS)
    val sometimesNumbered = Phrases.of(words.sometimesNumbered + ", " + SentenceWords.MODELS)
    val beforeTime = Phrases.of(words.beforeTime)
    val unclearBeforeTime = Phrases.of(words.unclearBeforeTime)
    val afterTime = Phrases.of(words.afterTime)
    val totals = Phrases.of(words.totals)

    val beforeWallet = Phrases.of(words.beforeWallet)
    val afterWallet = Phrases.of(words.afterWallet)
    val walletKinds = Phrases.numbered(words.walletKinds)
    val beforeAmount = Phrases.of(words.beforeAmount)
    val afterAmount = Phrases.of(words.afterAmount)
    val tomorrow = Phrases.of(words.tomorrow)
    val beforeNotTomorrow = Phrases.of(words.beforeNotTomorrow)
    val beforeNext = Phrases.of(words.beforeNext)
    val afterNext = Phrases.of(words.afterNext)
    val sharedBy = Phrases.of(words.sharedBy)
    val forOne = Phrases.of(words.forOne)
    val beforeForOne = Phrases.of(words.beforeForOne)
    val each = Phrases.of(words.each)
    val beforePrice = Phrases.of(words.beforePrice)
    val handedOver = Phrases.of(words.handedOver)
    val notes = Phrases.of(words.notes)
    val change = Phrases.of(words.change)
    val percent = Phrases.of(words.percent)
    val settling = Phrases.of(words.settling)
    val severalWages = Phrases.of(words.severalWages)
    val besideWages = Phrases.of(words.besideWages)
    val wages = Phrases.of(words.wages)
    val received = Phrases.of(words.received)
    val from = Phrases.of(words.from)
    val more = Phrases.of(words.more)
    val tips = Phrases.of(words.tips)
    val beforeUnpaid = Phrases.of(words.beforeUnpaid)
    val betweenUnpaid = Phrases.of(words.betweenUnpaid)
    val times = Phrases.of(words.times)
    val between = Phrases.of(words.between)
    val or = Phrases.of(words.or)
    val nameJoins = Phrases.of(words.nameJoins)
    val spending = Phrases.of(words.spending)
    val income = Phrases.of(words.income)
    val incomeBeforeAmount = Phrases.of(words.incomeBeforeAmount)
    val transfer = Phrases.of(words.transfer)
    val sending = Phrases.of(words.sending)
    val toWallet = Phrases.of(words.toWallet)
    val payable = Phrases.of(words.payable)
    val debt = Phrases.of(words.debt)
    val debtPairs = values(words.debtPairs).map { (first, second) -> Phrases.of(first) to Phrases.of(second) }
    val beginnings = Phrases.of(words.beginnings)
    val endings = Phrases.of(words.endings)

    /** Whether the form of the word says that it is counted, as "пирожков" does. A name in capitals only looks like that. */
    fun isSeveral(token: Token): Boolean {
        val key = token.key
        if (!token.isWord || token.text.first().isUpperCase() || key in notCounted) return false
        return countedEndings.any { key.endsWith(it) && (key.length > SHORTEST_OF_SEVERAL || key.length == it.length && it.length == SHORTEST_OF_SEVERAL) }
    }

    /** "Canadian dollars" and "dollars canadiens", from the words for the country and those for its currency. */
    private fun currenciesOfCountries(): List<Pair<String, String>> = words.countries.flatMap { (code, countries) ->
        val nouns = (words.currencies.toList() + words.currenciesWithCountry.toList())
            .filter { (name, _) -> code in CurrencyFamilies.codesOf(name) }.flatMap { (_, list) -> list.pieces() } +
            CurrencyFamilies.signs.filter { (sign, name) -> name == code && sign.all { it.isLetter() } }.map { (sign, _) -> sign }
        countries.pieces().flatMap { country -> nouns.flatMap { listOf("$country $it" to code, "$it $country" to code) } }
    }

    companion object {
        /** Shorter words, such as "роз", are written down as a whole. */
        private const val SHORTEST_OF_SEVERAL = 3

        private val known = java.util.concurrent.ConcurrentHashMap<String, Vocabulary>()

        fun of(language: String): Vocabulary? =
            known[language] ?: SentenceWords.of(language)?.let { words -> Vocabulary(words).also { known[language] = it } }

        private fun keys(list: String): List<String> = list.pieces().map { with(Tokenizer) { it.toKey() } }

        /** "one=1" as a pair. */
        private fun values(list: String): List<Pair<String, String>> = list.pieces().map { it.substringBefore('=') to it.substringAfter('=') }
    }
}
