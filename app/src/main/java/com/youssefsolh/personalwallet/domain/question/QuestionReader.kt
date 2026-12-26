package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sentence.CurrencyFamilies
import com.youssefsolh.personalwallet.domain.sentence.DayFinder
import com.youssefsolh.personalwallet.domain.sentence.Phrases
import com.youssefsolh.personalwallet.domain.sentence.SentenceContext
import com.youssefsolh.personalwallet.domain.sentence.Token
import com.youssefsolh.personalwallet.domain.sentence.TokenKind
import com.youssefsolh.personalwallet.domain.util.forSearch

/**
 * Reads a question such as "how much did I spend on coffee in March?". All of it happens here, on the phone, and the
 * text is not kept.
 *
 * Every word has to have a meaning: a period, a name, a word of the language, or what the user looks for in the
 * descriptions. The last only counts where a thing can stand, behind "on" for example. As soon as something is left over,
 * or two things don't fit together, the question is not understood. That is better than the answer to another question.
 */
class QuestionReader {

    /** Null when the question is not understood. [language] is the two-letter code of the language of the app. */
    fun read(text: String, language: String, context: QuestionContext): Question? {
        val vocabulary = QuestionVocabulary.of(language) ?: return null
        if (text.length > MAX_LENGTH || text.isBlank()) return null
        return try {
            QuestionReading(vocabulary, context, text).read()
        } catch (e: PeriodFinder.NotClear) {
            null
        }
    }

    companion object {
        /** Longer than any question the app can answer. */
        const val MAX_LENGTH = 200
    }
}

/** One question while it is being read. */
private class QuestionReading(private val vocabulary: QuestionVocabulary, private val context: QuestionContext, text: String) {

    private val calendar = CalendarDays(context.now, context.zone, context.periods)
    private val days = DayFinder(vocabulary.sentences, SentenceContext(now = context.now, zone = context.zone, monthFirst = context.monthFirst))
    private val things = ThingFinder(vocabulary, context)
    private val descriptions = context.descriptions.map { it.forSearch() }

    private val quoted: String? = QUOTED.find(text)?.let { match -> match.groupValues.drop(1).first { it.isNotEmpty() }.trim() }
    private val tokens: List<Token> = correctSpelling(
        joinSplitVerbs(vocabulary.tokenizer.cut(if (quoted == null) text else QUOTED.replaceFirst(text, " ")).filterNot { it.kind == TokenKind.SIGN && it.text in MEANINGLESS })
    )

    private val cues = mutableSetOf<Cue>()
    private val named = mutableListOf<Named>()
    private var hasPeriod = false
    private val rest = mutableListOf<IntRange>()

    /** What each word of the language says, by its first place. */
    private val said = mutableMapOf<Int, Said>()

    private class Said(val cues: Set<Cue>, val place: IntRange)

    /** What a name stands for, all that it can be. */
    private class Named(val things: Set<Thing>, val isBesideWallet: Boolean, val place: IntRange)

    fun read(): Question? {
        val periods = PeriodFinder(vocabulary, calendar, days).find(tokens, namesWithNumbers())
        hasPeriod = periods.isNotEmpty()
        if (!sortWords(periods)) return null
        val isOwed = Cue.OWES_ME in cues || Cue.I_OWE in cues
        if (Cue.UNSUPPORTED in cues || Cue.OTHERS in cues && !isOwed && Cue.BIGGEST !in cues && Cue.AVERAGE !in cues || foreign.any { !isOfWallet(it) } || quoted != null && rest.isNotEmpty()) return null
        // "Food and dining" is one category
        if (named.size > 1 && named.map { name -> name.things.filterIsInstance<Thing.Category>().toSet() }.reduce { all, next -> all intersect next }.isNotEmpty()) cues -= Cue.AND
        // "More expensive this year than last year" compares, and doesn't ask for the most expensive
        if (Cue.COMPARE in cues && periods.map { it.period }.distinct().size == 2) cues -= Cue.BIGGEST
        // "Combien de salaire" asks for money
        if (cues.none { it in COUNTED } && Cue.HOW_MANY in cues && named.any { name -> name.things.any { it is Thing.Category && it.type == TransactionType.INCOME } }) {
            cues -= Cue.HOW_MANY
            cues += Cue.HOW_MUCH
        }
        val kind = kindOf(periods.size) ?: return null
        val about = aboutFor(kind) ?: return null
        val words = quoted ?: rest.singleOrNull()?.let(::wordsAt)
        if (rest.size > 1 || (words != null || rest.isNotEmpty()) && (words == null || !isAboutMoney(kind) || kind !in WITH_WORDS)) return null
        if (rest.isNotEmpty() && !isThing(rest.single(), hasOther = about.category != null || about.tag != null)) return null
        // "How much did Omar spend" is about his money
        val person = about.person
        if (person != null && kind != QuestionKind.BALANCE && !named.filter { person in it.things }.all { isMarked(it.place) }) return null
        val question = Question(
            kind = kind, type = null, categoryId = about.category?.id, walletId = about.wallet?.id, debitCardId = about.card?.id,
            person = person?.name?.takeIf { kind == QuestionKind.BALANCE }, tag = about.tag?.name,
            text = words ?: person?.name?.takeIf { kind in WITH_WORDS }
        )
        if (words != null && person != null) return null
        return when (kind) {
            QuestionKind.BALANCE -> balance(question, periods)
            QuestionKind.BUDGET_LEFT -> budget(question, periods)
            QuestionKind.COMPARE -> compare(question.copy(type = typeFor(about, kind) ?: return null), periods)
            else -> ofEntries(question, about, periods)
        }
    }

    // The words

    /** "打了几次车" is about "打车": the verb and its object are put together, with what stands between them in front. */
    private fun joinSplitVerbs(tokens: List<Token>): List<Token> {
        for ((verb, thing) in vocabulary.splitVerbs) for (place in tokens.indices) {
            val first = verb.at(tokens, place) ?: continue
            val from = place + first.length
            for (to in from + 1..minOf(from + MOST_BETWEEN_VERB, tokens.size - 1)) {
                val second = thing.at(tokens, to) ?: continue
                val between = tokens.subList(from, to)
                // "How many times" stands there, and not what somebody has bought
                if (between.indices.none { vocabulary.cues.at(between, it)?.value?.contains(Cue.HOW_MANY) == true }) continue
                return tokens.subList(0, place) + between + tokens.subList(place, from) + tokens.subList(to, to + second.length) + tokens.subList(to + second.length, tokens.size)
            }
        }
        return tokens
    }

    /** Corrects small typing errors in words that nobody knows. Behind "on" only to a name, because anything can stand there. */
    private fun correctSpelling(tokens: List<Token>): List<Token> = tokens.mapIndexed { place, token ->
        if (token.kind != TokenKind.WORD || token.text.any { it.isDigit() } || isKnown(token) || descriptions.any { token.key in it }) return@mapIndexed token
        val isThing = isBehindMarker(tokens, place) || placeBefore(tokens, place) < place || vocabulary.afterThing.at(tokens, place + 1) != null
        val known = if (isThing) things.words else things.words + vocabulary.knownWords
        val correct = Spelling.correct(token.key, known) ?: Spelling.correctAsking(token.key, vocabulary.askingWords).takeIf { !isThing } ?: return@mapIndexed token
        // The word itself stays with it, for a search
        Token(token.start, token.end, token.text, token.kind, token.isGlued, listOf(correct), token.belongsToNext)
    }

    private fun isKnown(token: Token): Boolean =
        token.forms.any { it in vocabulary.knownWords || it in things.words } || things.at(listOf(token), 0) != null || vocabulary.currencies.at(listOf(token), 0) != null

    /** Names such as "Rome 2026" and "Day off", which have a period or a number in them. */
    private fun namesWithNumbers(): Set<Int> = buildSet {
        for (place in tokens.indices) {
            val found = things.at(tokens, place) ?: continue
            if (found.length > 1) addAll(place until place + found.length)
        }
    }

    /** Goes through the question once, and gives each word to what fits the most words from there on. */
    private fun sortWords(periods: List<FoundPeriod>): Boolean {
        val taken = takeAround(vocabulary.owesMeAround, Cue.OWES_ME) + takeAround(vocabulary.iOweAround, Cue.I_OWE)
        var place = 0
        while (place < tokens.size) {
            if (place in taken) {
                place++
                continue
            }
            val period = periods.find { place in it.first until it.end }
            if (period != null) {
                place = period.end
                continue
            }
            val until = periods.filter { it.first > place }.minOfOrNull { it.first } ?: tokens.size
            if (tokens[place].kind == TokenKind.SIGN && isInsideName(place)) {
                rest[rest.lastIndex] = rest.last().first..place
                place++
                continue
            }
            val label = labelAt(place)
            if (label > 0) {
                place += label
                continue
            }
            val name = things.at(tokens, place)?.takeIf { place + it.length <= until }
            val cue = vocabulary.cues.at(tokens, place) { _, length -> place + length <= until }
            val isCueWritten = cue != null && vocabulary.cues.at(tokens.subList(place, place + cue.length).map(::asWritten), 0)?.length == cue.length
            val isName = name != null && (cue == null || name.length > cue.length || name.length == cue.length && (name.isExact || !isCueWritten || NOT_ANSWERED.containsAll(cue.value)))
            val end = vocabulary.atEnd.at(tokens, place)?.length?.takeIf { length -> tokens.drop(place + length).all { it.kind == TokenKind.SIGN } }
            val step = if (cue == null || name != null) null else vocabulary.stepsOfAverage.at(tokens, place)?.takeIf { asksForAverage && it.length >= cue.length && place + it.length <= until }
            when {
                end != null && !isName && place > 0 -> place += end
                step != null -> {
                    cues += step.value
                    place += step.length
                }
                cue != null && !isName && Cue.THING in cue.value -> {
                    rest += place until place + cue.length
                    hasListedThing = true
                    place += cue.length
                }
                isName -> {
                    val end = place + name.length
                    val isWallet = name.things.any { it is Thing.Wallet || it is Thing.Card }
                    val after = if (isWallet) behindWallet(end) else null
                    named += Named(name.things, isBesideWallet = after != null || vocabulary.beforeWallet.before(tokens, place) != null, place until end)
                    place = end + (after ?: vocabulary.labels.at(tokens, end).takeIf { things.at(tokens, end) == null })?.length.let { it ?: 0 }
                }
                cue != null -> {
                    // "And how much ...": it only goes on from what was said before
                    val isBeginning = named.isEmpty() && rest.isEmpty() && cues.all { it == Cue.FILLER }
                    if (!isBeginning || cue.value != setOf(Cue.AND)) cues += cue.value
                    said[place] = Said(cue.value, place until place + cue.length)
                    place += cue.length
                }
                else -> {
                    val currency = currencyAt(place)
                    if (currency > 0) {
                        place += currency
                        continue
                    }
                    if (tokens[place].kind == TokenKind.SIGN) {
                        // "c/" is short for "com"
                        val isShort = tokens[place].text == "/" && tokens[place].isGlued && tokens.getOrNull(place - 1)?.text?.length == 1
                        if (tokens[place].text !in DASHES && !isShort) return false
                        place++
                        continue
                    }
                    // A number is a limit, a price or a day that was not understood. "D1" is a name
                    if (tokens[place].isNumber && !(tokens[place].isGlued && rest.lastOrNull()?.last == place - 1)) return false
                    val last = rest.lastOrNull()
                    if (last != null && last.last == place - 1) rest[rest.lastIndex] = last.first..place else rest += place..place
                    place++
                }
            }
        }
        if (Cue.HOW_MUCH in cues && (isOwnCurrency || foreign.isNotEmpty())) cues -= Cue.HOW_MANY
        joinRest()
        return joinToWords()
    }

    /** Takes two words that belong together, with the name of a person between them. Returns their places. */
    private fun takeAround(pairs: List<Pair<Phrases<Unit>, Phrases<Unit>>>, cue: Cue): Set<Int> {
        for ((first, second) in pairs) for (place in tokens.indices) {
            val nameAt = place + (first.at(tokens, place)?.length ?: continue)
            val name = things.at(tokens, nameAt)?.takeIf { found -> found.things.any { it is Thing.Person } } ?: continue
            val behind = second.at(tokens, nameAt + name.length) ?: continue
            cues += cue
            return (place until nameAt).toSet() + (nameAt + name.length until nameAt + name.length + behind.length)
        }
        return emptySet()
    }

    /**
     * "Dog food" is not the category "Food". Both words are looked for when a description has them like that. Otherwise
     * nobody knows what the word beside the name says about it.
     */
    private fun joinToWords(): Boolean {
        for (index in rest.indices) {
            val name = named.find { name -> name.things.any { it is Thing.Category } && (name.place.last + 1 == rest[index].first || rest[index].last + 1 == name.place.first) } ?: continue
            val both = minOf(name.place.first, rest[index].first)..maxOf(name.place.last, rest[index].last)
            if (descriptions.none { writtenAt(both).forSearch() in it }) return false
            named -= name
            rest[index] = both
        }
        return true
    }

    /** "Food for the cat": two words that nobody knows, with only a small one between them. */
    private fun joinRest() {
        if (rest.size != 2) return
        val (first, second) = rest
        val between = vocabulary.insideThing.at(tokens, first.last + 1)?.length ?: return
        val after = first.last + 1 + between
        if (after != second.first && placeBefore(tokens, second.first) != after) return
        rest.clear()
        rest += first.first..second.last
    }

    /** Whether one of [QuestionWords.oneThing] stands there. */
    private var hasListedThing = false

    private val asksForAverage: Boolean by lazy { tokens.indices.any { vocabulary.cues.at(tokens, it)?.value?.contains(Cue.AVERAGE) == true } }

    private var isOwnCurrency = false

    /** Other currencies than the one that sums are in. */
    private val foreign = mutableListOf<String>()

    /** "How many dollars are in the dollar account" */
    private fun isOfWallet(currency: String): Boolean = Cue.BALANCE in cues && named.any { name ->
        name.things.filterIsInstance<Thing.Wallet>().any { wallet -> context.wallets.first { it.id == wallet.id }.currencyCode in CurrencyFamilies.codesOf(currency) }
    }

    /** "Category" in front of the name of one, or "with my card" in front of a wallet. */
    private fun labelAt(place: Int): Int {
        fun thingsBehind(length: Int) = things.at(tokens, place + length)?.things.orEmpty()
        vocabulary.beforeWallet.at(tokens, place)?.length?.let { length ->
            if (things.at(tokens, place) == null && thingsBehind(length).any { it is Thing.Wallet || it is Thing.Card }) return length
        }
        val length = vocabulary.labels.at(tokens, place)?.length ?: return 0
        // "Netflix bill": the descriptions have the name alone
        val isBehindKnown = rest.lastOrNull()?.let { it.last == place - 1 && isKnownDescription(it) } == true
        return if (isBehindKnown || thingsBehind(length).isNotEmpty()) length else 0
    }

    /** "Account", "from". Not a word that says more by itself: in "微信付了多少" that is "paid". */
    private fun behindWallet(place: Int): Phrases.Found<Unit>? {
        val cue = vocabulary.cues.at(tokens, place)
        val saysMore = cue != null && Cue.FILLER !in cue.value && Cue.UNSUPPORTED !in cue.value
        return vocabulary.afterWallet.at(tokens, place)?.takeIf { !saysMore || it.length > cue!!.length }
    }

    private fun asWritten(token: Token) = Token(token.start, token.end, token.text, token.kind, token.isGlued, listOf(token.key), token.belongsToNext)

    /** "How many dollars" asks for an amount when sums are in dollars. Any other currency is one the answer would not be in. */
    private fun currencyAt(place: Int): Int {
        val found = vocabulary.currencies.at(tokens, place) ?: return 0
        val isOwn = context.defaultCurrency in CurrencyFamilies.codesOf(found.value)
        if (isOwn) isOwnCurrency = true else foreign += found.value
        cues += Cue.HOW_MUCH
        return found.length
    }

    /** "H&M", "7-Eleven" */
    private fun isInsideName(place: Int): Boolean =
        tokens[place].isGlued && tokens.getOrNull(place + 1)?.isGlued == true && rest.lastOrNull()?.last == place - 1

    // Where a thing can stand

    /** Whether "for" or a word like it stands beside a person. */
    private fun isMarked(place: IntRange): Boolean {
        if (isBehindMarker(tokens, place.first)) return true
        val after = vocabulary.afterThing.at(tokens, place.last + 1)?.length ?: return false
        // "Rahul's" says whose it is
        val isPossessive = after == 1 && vocabulary.insideThing.at(tokens, place.last + 1)?.length == 1
        return vocabulary.words.thingBeforeVerb && !isPossessive
    }

    /** Whether the words at [place] stand where people name what they look for. [hasOther] when a category or a tag is named as well. */
    private fun isThing(place: IntRange, hasOther: Boolean): Boolean {
        if (hasListedThing || isKnownDescription(place)) return true
        // "Kitchen" is most likely about "Kitchen refit", but that is a guess
        if (isPartOfName(place)) return false
        // "Combien d'habitants" and "how much of ..." don't ask for money
        val marker = vocabulary.beforeThing.before(tokens, place.first)?.length ?: 0
        val isCounted = said.values.any { it.place.last + 1 == place.first - marker && Cue.HOW_MUCH in it.cues && Cue.SPENT !in it.cues && Cue.SPENDING !in it.cues }
        if (isCounted && !hasPeriod && !isSpending && tokens.indices.none { vocabulary.itCosts.at(tokens, it) != null } && !vocabulary.words.thingBeforeVerb && !vocabulary.words.thingsStandAnywhere) return false
        if (tokens[place.last].kind == TokenKind.WORD && place.first == place.last && vocabulary.adverbEndings.any { tokens[place.last].key.length > it.length + 1 && tokens[place.last].key.endsWith(it) }) return false
        if (isBehindMarker(tokens, place.first) || vocabulary.afterThing.at(tokens, place.last + 1) != null) return true
        // The marker is a part of the word itself
        if (vocabulary.textPrefixes.any { tokens[place.first].key.startsWith(it) } || vocabulary.textSuffixes.any { tokens[place.last].key.endsWith(it) }) return true
        val before = placeBefore(tokens, place.first)
        val behind = place.last + 1
        val isObject = if (vocabulary.words.thingBeforeVerb) vocabulary.takesThing.at(tokens, behind) != null else vocabulary.takesThing.before(tokens, before) != null
        // "Taxi expenses", and in other languages "expenses taxi"
        val besides = if (vocabulary.words.thingBehindSpending) listOf(Cue.SPENDING, Cue.PURCHASES, Cue.PER_ENTRY) else emptyList()
        val isNamed = said[behind]?.cues?.any { it == Cue.SPENDING || it == Cue.PURCHASES || it == Cue.PER_ENTRY } == true ||
            said.values.any { it.place.last + 1 == before && it.cues.any { cue -> cue in besides } }
        if (isObject || isNamed) return true
        // "How much did Netflix cost", "Netflix this year". Beside another thing it could be anything
        val isCosting = tokens.indices.any { vocabulary.itCosts.at(tokens, it) != null }
        if (vocabulary.words.thingsStandAnywhere) return isCosting || hasPeriod || cues.any { it == Cue.SPENT || it == Cue.DOING || it == Cue.SPENDING }
        // Behind "how much did I" comes a verb. Without a period it could be about the price of something
        val isVerb = before == place.first && (vocabulary.beforeVerb.before(tokens, before) != null || said.values.any { it.place.last + 1 == before && Cue.HOW_MUCH in it.cues })
        val isElliptic = hasPeriod && cues.none { it == Cue.SPENT || it == Cue.EARNED || it == Cue.DOING || it == Cue.ENTRIES }
        return !hasOther && !isVerb && (isElliptic || isCosting)
    }

    private fun isKnownDescription(place: IntRange): Boolean {
        val written = writtenAt(place).forSearch()
        val forms = if (place.first == place.last) vocabulary.endingsOff(written).filter { it == written || it.length > SHORTEST_STEM } else listOf(written)
        return written.length > 1 && forms.any { form -> descriptions.any { form in it } }
    }

    private fun isPartOfName(place: IntRange): Boolean {
        val words = place.map { tokens[it] }.filter { it.key.length >= SHORTEST_PART }.flatMap { it.forms.flatMap(vocabulary::stemsOf) }.toSet()
        return (context.tags + context.categories.map { it.name }).any { name -> vocabulary.tokenizer.cut(name).any { word -> vocabulary.stemsOf(word.key).any { it in words } } }
    }

    private fun isBehindMarker(tokens: List<Token>, place: Int): Boolean =
        vocabulary.beforeThing.before(tokens, place) != null || vocabulary.beforeThing.before(tokens, placeBefore(tokens, place)) != null

    /** In front of "the" and "my". */
    private fun placeBefore(tokens: List<Token>, place: Int): Int {
        var before = place
        while (true) before -= vocabulary.articles.before(tokens, before)?.length ?: return before
    }

    // What it all says

    private val asksForMoney get() = Cue.HOW_MUCH in cues
    private val isSpending get() = Cue.SPENDING in cues || Cue.SPENT in cues || Cue.PURCHASES in cues
    private val isIncome get() = Cue.INCOME in cues || Cue.EARNED in cues && Cue.PURCHASES !in cues
    private val step: AverageStep?
        get() = STEPS.filter { (cue, _) -> cue in cues }.values.let { if (it.size == 1) it.single() else null }

    private fun kindOf(periods: Int): QuestionKind? {
        val isAveraged = Cue.AVERAGE in cues || STEPS.keys.any { it in cues }
        val isCounted = Cue.HOW_MANY in cues
        // "What expenses do I have" is about the expenses
        val isAboutBalance = Cue.BALANCE in cues && NOT_BALANCE.none { it in cues }
        val isOnlyWallet = asksForMoney && cues.all { it == Cue.HOW_MUCH || it == Cue.FILLER } && periods == 0 &&
            named.isNotEmpty() && named.all { name -> name.things.all { it is Thing.Wallet } }
        return when {
            Cue.OWES_ME in cues || Cue.I_OWE in cues -> QuestionKind.BALANCE.takeIf { !isSpending && !isIncome && !isCounted && Cue.BUDGET !in cues && Cue.COMPARE !in cues && Cue.BIGGEST !in cues }
            Cue.LEFT in cues || Cue.BUDGET in cues -> whatIsLeft(periods, isCounted || Cue.AVERAGE in cues)
            Cue.COMPARE in cues || Cue.PERIOD_BEFORE in cues -> QuestionKind.COMPARE.takeIf { Cue.COMPARE in cues && !isCounted && !isAveraged && Cue.BIGGEST !in cues && !isAboutBalance }
            Cue.AND in cues -> null
            Cue.BIGGEST in cues -> QuestionKind.BIGGEST.takeIf { !isCounted && (!isAveraged || Cue.AVERAGE !in cues && step == AverageStep.ENTRY) && !isAboutBalance }
            isCounted -> QuestionKind.COUNT.takeIf { !isAveraged && !isAboutBalance }
            isAveraged -> QuestionKind.AVERAGE.takeIf { !isAboutBalance }
            isAboutBalance || isOnlyWallet -> QuestionKind.BALANCE.takeIf { !isSpending && !isIncome }
            else -> QuestionKind.SUM
        }
    }

    /** "What is left" is that of a budget, or of the money there is. */
    private fun whatIsLeft(periods: Int, isOther: Boolean): QuestionKind? {
        if (Cue.LEFT !in cues || isIncome || isOther || listOf(Cue.COMPARE, Cue.PERIOD_BEFORE, Cue.BIGGEST, Cue.AND).any { it in cues }) return null
        val isAboutWallet = named.any { name ->
            // "Left in my savings" is about the wallet when there is a category of that name as well
            name.things.any { it is Thing.Wallet || it is Thing.Card } && (name.things.none { it is Thing.Category } || name.isBesideWallet && Cue.BUDGET !in cues)
        }
        val isAboutBudget = Cue.BUDGET in cues || isSpending || periods > 0 || named.any { name -> name.things.any { it is Thing.Category } && !name.isBesideWallet }
        return when {
            isAboutWallet -> QuestionKind.BALANCE.takeIf { Cue.BUDGET !in cues && !isSpending }
            isAboutBudget -> QuestionKind.BUDGET_LEFT
            Cue.BALANCE in cues -> QuestionKind.BALANCE
            else -> QuestionKind.BUDGET_LEFT
        }
    }

    private class About(val category: Thing.Category?, val wallet: Thing.Wallet?, val card: Thing.Card?, val tag: Thing.Tag?, val person: Thing.Person?)

    /** Which of its meanings each name has, or null when there are two of a kind. */
    private fun aboutFor(kind: QuestionKind): About? {
        val chosen = named.map { choose(it, kind) ?: return null }.distinct()
        val categories = chosen.filterIsInstance<Thing.Category>()
        val wallets = chosen.filterIsInstance<Thing.Wallet>()
        val cards = chosen.filterIsInstance<Thing.Card>()
        val tags = chosen.filterIsInstance<Thing.Tag>()
        val people = chosen.filterIsInstance<Thing.Person>()
        if (listOf(categories, tags, people).any { it.size > 1 } || wallets.size + cards.size > 1) return null
        return About(categories.singleOrNull(), wallets.singleOrNull(), cards.singleOrNull(), tags.singleOrNull(), people.singleOrNull())
    }

    private fun choose(name: Named, kind: QuestionKind): Thing? {
        val isIncomeWanted = isIncome && !isSpending
        val wallet = name.things.filterIsInstance<Thing.Wallet>().singleOrNull()
        val card = name.things.filterIsInstance<Thing.Card>().singleOrNull()
        val categories = name.things.filterIsInstance<Thing.Category>()
        val category = categories.singleOrNull() ?: categories.singleOrNull { it.type == if (isIncomeWanted) TransactionType.INCOME else TransactionType.EXPENSE }
        val person = name.things.filterIsInstance<Thing.Person>().singleOrNull()
        val tag = name.things.filterIsInstance<Thing.Tag>().singleOrNull()
        return when {
            kind == QuestionKind.BALANCE -> if (Cue.OWES_ME in cues || Cue.I_OWE in cues) person ?: wallet else wallet ?: card
            kind == QuestionKind.BUDGET_LEFT -> category
            name.isBesideWallet && (card != null || wallet != null) -> card ?: wallet
            else -> category ?: tag ?: card ?: wallet ?: person
        }
    }

    /** Whether it is about money at all. Without that nothing says what the words mean that are left over. */
    private fun isAboutMoney(kind: QuestionKind): Boolean =
        isSpending || isIncome || Cue.PER_ENTRY in cues || kind == QuestionKind.COUNT && (Cue.DOING in cues || Cue.ENTRIES in cues || hasListedThing) ||
            kind == QuestionKind.BIGGEST || kind == QuestionKind.AVERAGE && Cue.DOING in cues || asksForMoney && kind != QuestionKind.COUNT || kind == QuestionKind.COMPARE

    private fun typeFor(about: About, kind: QuestionKind): TransactionType? = when {
        // "How much expense came", as Hindi and Bengali say it
        isSpending && isIncome && !(vocabulary.words.thingBeforeVerb && Cue.SPENDING in cues && Cue.INCOME !in cues) -> null
        isIncome && !isSpending -> TransactionType.INCOME.takeIf { about.category == null || about.category.type == it }
        about.category?.type == TransactionType.INCOME -> TransactionType.INCOME.takeIf { Cue.SPENDING !in cues && Cue.PURCHASES !in cues && (Cue.SPENT !in cues || !saysISpent) }
        else -> TransactionType.EXPENSE.takeIf {
            isSpending || about.category != null || kind == QuestionKind.BIGGEST || kind == QuestionKind.COMPARE || kind == QuestionKind.AVERAGE ||
                asksForMoney && (about.tag != null || rest.isNotEmpty() || about.person != null || hasPeriod && about.card != null) || Cue.DOING in cues || hasListedThing
        }
    }

    /** "How much salary did I spend" makes no sense, while "how much was my salary" does. */
    private val saysISpent: Boolean get() = tokens.indices.none { vocabulary.itCosts.at(tokens, it) != null }

    private fun ofEntries(question: Question, about: About, periods: List<FoundPeriod>): Question? {
        if (periods.size > 1) return null
        val isAnyType = question.kind in listOf(QuestionKind.COUNT, QuestionKind.BIGGEST) && Cue.ENTRIES in cues && !isSpending && !isIncome && about.category == null
        val type = typeFor(about, question.kind)
        if (type == null && !isAnyType) return null
        // "I paid the rent" tells something and asks nothing. A name alone needs a period: "coffee last month"
        val isQuestion = asksForMoney || Cue.SPENDING in cues || Cue.INCOME in cues || question.kind != QuestionKind.SUM ||
            (about.category != null || about.tag != null) && periods.isNotEmpty() && !isSpending && !isIncome
        // "How much coffee did I buy" asks for cups
        val isAboutThings = question.kind == QuestionKind.SUM && Cue.DOING in cues && !isSpending && !isIncome && about.category?.type != TransactionType.INCOME
        // "Show my expenses of March" wants to see them
        val isList = Cue.SHOWING in cues && !asksForMoney && question.kind == QuestionKind.SUM
        if (!isQuestion || isAboutThings || isList) return null
        val isAverageEntry = Cue.PURCHASES in cues && STEPS.keys.none { it in cues }
        val per = when {
            question.kind != QuestionKind.AVERAGE -> null
            isAverageEntry -> AverageStep.ENTRY
            STEPS.keys.none { it in cues } -> AverageStep.MONTH
            else -> step ?: return null
        }
        return question.copy(type = type.takeUnless { isAnyType }, period = periods.singleOrNull()?.period, per = per)
    }

    /** The app knows what there is now, and not what there was. */
    private fun balance(question: Question, periods: List<FoundPeriod>): Question? {
        val isNow = periods.all { it.period == calendar.named(NamedPeriod.TODAY) }
        val isOwed = Cue.OWES_ME in cues || Cue.I_OWE in cues
        if (!isNow || Cue.ALL_TIME in cues || isOwed && question.person == null && question.walletId == null) return null
        if (Cue.OWES_ME in cues && question.person == null || question.debitCardId != null) return null
        return question
    }

    /** A budget has a period of its own, so only the one that goes on now can be meant. */
    private fun budget(question: Question, periods: List<FoundPeriod>): Question? =
        question.takeIf { named.none { name -> name.things.all { it is Thing.Category && it.type == TransactionType.INCOME } } && periods.all { found -> calendar.today in found.period.first..found.period.last && found.period.unit != null } && Cue.ALL_TIME !in cues }

    private fun compare(question: Question, periods: List<FoundPeriod>): Question? {
        if (Cue.ALL_TIME in cues) return null
        val found = periods.map { it.period }.distinct()
        val one = found.singleOrNull()
        val (later, earlier) = when {
            found.size == 2 && Cue.PERIOD_BEFORE !in cues -> found.sortedBy { it.first }.let { it[1] to it[0] }
            one == null -> return null
            Cue.PERIOD_BEFORE in cues || calendar.today in one.first..one.last -> one to calendar.before(one)
            // "More than last month": this month is
            else -> (calendar.current(one) ?: return null) to one
        }
        if (Cue.AND in cues && found.size != 2 && Cue.PERIOD_BEFORE !in cues) return null
        return question.copy(period = later, comparedWith = earlier)
    }

    // The words that are looked for

    /** What the user looks for, in the form that their descriptions have, or else as they have written it. */
    private fun wordsAt(range: IntRange): String? {
        val found = range.map { tokens[it] }
        if (found.count { it.kind == TokenKind.WORD } > MOST_WORDS || found.size > MOST_CHARACTERS) return null
        // "Coffee and tea" as the languages write it that join the two words
        if (vocabulary.andPrefix.isNotEmpty() && found.drop(1).any { it.key.startsWith(vocabulary.andPrefix) }) return null
        val written = writtenAt(range)
        vocabulary.thingsAsWritten[found.joinToString(" ") { it.key }]?.let { return it }
        if (found.size != 1 || found[0].kind != TokenKind.WORD) return written.takeIf { it.length > 1 }
        val key = found[0].text.forSearch()
        val forms = listOf(key) + vocabulary.textPrefixes.filter { key.startsWith(it) && key.length - it.length >= SHORTEST }.map(key::removePrefix) +
            vocabulary.textSuffixes.filter { key.endsWith(it) && key.length - it.length >= SHORTEST }.map(key::removeSuffix)
        // Each also without the ending that another form of the word has: "пицц" finds "пицца" and "пиццу"
        val known = forms.firstOrNull { form -> descriptions.any { form in it } }
            ?: forms.flatMap(vocabulary::endingsOff).filter { it.length >= SHORTEST_STEM }.sortedByDescending { it.length }.firstOrNull { form -> descriptions.any { form in it } }
        return when {
            known == key -> written
            known != null -> known
            else -> withoutParts(written, key)
        }.takeIf { it.length > 1 }
    }

    private fun writtenAt(range: IntRange) = buildString {
        for (place in range) {
            if (place > range.first && !tokens[place].isGlued) append(' ')
            append(tokens[place].text)
        }
    }

    /** Without the article and the ending that the language writes together with the word. */
    private fun withoutParts(written: String, key: String): String {
        val prefix = vocabulary.textPrefixes.firstOrNull { key.startsWith(it) && key.length - it.length >= SHORTEST }
        val suffix = vocabulary.textSuffixes.firstOrNull { key.endsWith(it) && key.length - it.length >= SHORTEST }
        val word = if (prefix == null && suffix == null) written else key.removePrefix(prefix.orEmpty()).removeSuffix(suffix.orEmpty())
        val hasManyEndings = vocabulary.words.searchesStems
        // A name in capitals is written like that in the descriptions as well
        if (written.first().isUpperCase() && !hasManyEndings) return word
        val stems = vocabulary.endingsOff(word.forSearch()).filter { it.length in SHORTEST_STEM until word.length }
        val stem = (if (hasManyEndings) stems.minByOrNull { it.length } else stems.maxByOrNull { it.length }) ?: return word
        return if (word.forSearch().length == word.length) word.take(stem.length) else stem
    }

    private companion object {
        /** Kinds that look at descriptions. */
        val WITH_WORDS = setOf(QuestionKind.SUM, QuestionKind.COUNT, QuestionKind.AVERAGE, QuestionKind.BIGGEST, QuestionKind.COMPARE)

        val STEPS = mapOf(
            Cue.PER_DAY to AverageStep.DAY, Cue.PER_WEEK to AverageStep.WEEK, Cue.PER_MONTH to AverageStep.MONTH,
            Cue.PER_YEAR to AverageStep.YEAR, Cue.PER_ENTRY to AverageStep.ENTRY
        )

        val QUOTED = Regex("\"([^\"]+)\"|“([^”]+)”|«([^»]+)»|„([^“”]+)[“”]|「([^」]+)」")

        /** Signs around words and between them. "&" and "-" can be a part of a name. */
        val MEANINGLESS = ".,;:!?¿¡…،؛؟।。，、；：！？()[]'’\"".map { it.toString() }.toSet()

        /** What somebody has of these is not money. */
        val NOT_BALANCE = listOf(Cue.SPENDING, Cue.SPENT, Cue.INCOME, Cue.EARNED, Cue.PURCHASES, Cue.ENTRIES)

        val DASHES = setOf("-", "–", "—")

        /** What "how many" can be about. */
        val COUNTED = listOf(Cue.ENTRIES, Cue.PURCHASES, Cue.SPENDING, Cue.SPENT, Cue.DOING, Cue.EARNED, Cue.INCOME)

        /** Words that only say that there is no answer. */
        val NOT_ANSWERED = setOf(Cue.UNSUPPORTED, Cue.OTHERS)

        const val MOST_WORDS = 4
        const val SHORTEST_PART = 3
        const val MOST_CHARACTERS = 8
        const val MOST_BETWEEN_VERB = 5
        const val SHORTEST = 2
        const val SHORTEST_STEM = 3
    }
}
