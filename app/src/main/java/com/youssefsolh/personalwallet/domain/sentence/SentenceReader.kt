package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.CurrencyDecimals
import com.youssefsolh.personalwallet.domain.util.MoneyParser
import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import com.youssefsolh.personalwallet.domain.util.tidyTag
import com.youssefsolh.personalwallet.domain.util.tidyTags
import java.math.BigDecimal

/**
 * Reads a sentence such as "coffee 3.50 yesterday cash". All of it happens here, on the phone, and
 * the text is not kept.
 *
 * It goes through the sentence once for each thing it looks for: the wallet, the day, the amount,
 * what kind of transaction it is and the category. What has been understood is taken out, and the
 * rest is the description.
 */
class SentenceReader {

    /**
     * [language] is the two-letter code of the language of the app: "en", "ar", "id". Without words for it
     * the sentence is only a description.
     */
    fun read(text: String, language: String, context: SentenceContext): ReadSentence {
        val vocabulary = Vocabulary.of(language) ?: return ReadSentence(description = text.trim())
        return Reading(vocabulary, context, text.take(MAX_LENGTH)).read()
    }

    companion object {
        /** Longer than anything one says about one purchase. */
        const val MAX_LENGTH = 300
    }
}

/** One sentence while it is being read. */
private class Reading(private val vocabulary: Vocabulary, private val context: SentenceContext, private val sentence: String) {

    private val tokens = joinThousands(vocabulary.tokenizer.cut(sentence))

    /** The tokens that have been understood, and don't belong into the description. */
    private val taken = BooleanArray(tokens.size)
    private val isFree: (Int) -> Boolean = { it in taken.indices && !taken[it] }

    private val names = NameFinder(vocabulary, context)

    private val currencies = CurrencyFinder(tokens, vocabulary, context.currencies)

    fun read(): ReadSentence {
        val tags = takeTags()
        tokens.indices.forEach { place -> vocabulary.requests.at(tokens, place)?.let { take(place, place + it.length) } }
        val days = findDays()
        val future = DayFinder(vocabulary, context).findFuture(tokens, isFree)
        val wallets = names.wallets(
            tokens, isFree,
            isWord = { place -> tokens[place].isWord && days.none { place in it.first until it.end } && vocabulary.numbers.at(tokens, place) == null },
            isCurrency = ::isInCurrency
        )
        val wallet = walletOf(wallets)
        val isSent = tokens.indices.any { vocabulary.sending.at(tokens, it) != null } && wallets.any { vocabulary.toWallet.before(tokens, it.first) != null }
        val goesBetweenWallets = isSent || wallets.filter(::isPaidWith).map(::accountOf).distinct().size > 1
        if (wallet != null) takeWallet(wallet)
        val day = takeDay()
        val categories = names.categories(tokens, isFree)
        val isInName = { place: Int -> categories.any { it.isWhole && place in it.first until it.end } }

        val likelyCurrency = spokenCurrency()?.let(::likelyCodeOf) ?: currencyOf(wallet?.id ?: context.defaultWalletId)
        val decimals = decimalsOf(likelyCurrency)
        val style = MoneyStyle(decimalSeparator = context.decimalSeparator, groupingSeparator = context.groupingSeparator)
        val numbers = NumberFinder(vocabulary) { readDigits(it, decimals, style) }.find(tokens, isFree)
        val amount = AmountFinder(vocabulary, tokens, currencies, decimals, isFree,
            isInName = { place -> isInName(place) || future.any { place in it } },
            spacesInThousands = isSpaceUsual,
            hasSmallPrices = likelyCurrency !in CurrencyFamilies.withoutSmallPrices
        ).find(numbers)
        // Money that went over the counter and back is no transfer, no debt and no income
        val isSettling = numbers.count { it.value != null } > 1 &&
            with(vocabulary) { listOf(change, settling, handedOver) }.any { words -> tokens.indices.any { isFree(it) && words.at(tokens, it) != null } }
        val otherKind = if (isSettling) null else otherKind(isInName)

        val type = typeOf(amount, isSettling)
        val category = categoryOf(categories.filter { amount == null || it.end <= amount.first || it.first >= amount.end }, type)
        if (amount != null) takeAmount(amount)
        val named = amount?.currency?.takeIf { it != AmountFinder.SMALL_COINS }
        val currency = named?.let { codeOf(it, wallet) }

        return ReadSentence(
            amount = amount?.value,
            currency = currency,
            isCurrencyUnclear = named != null && currency == null,
            type = type,
            day = day,
            walletId = wallet?.id,
            categoryId = category?.id,
            description = description(category),
            tags = tags,
            otherKind = otherKind ?: if (goesBetweenWallets) OtherKind.TRANSFER else null,
            isInFuture = day == null && future.isNotEmpty(),
            isTypeUnsure = type == null && (rangeOf(vocabulary.wages) != null || rangeOf(vocabulary.severalWages) != null)
        )
    }

    /** Whether the language or the user's region writes 1 200. */
    private val isSpaceUsual get() = vocabulary.words.spacesInThousands || context.groupingSeparator?.isWhitespace() == true

    /** "1 200" is one number, whatever separates thousands in the region. In "line 42 350" and "at 8 120" they are two. */
    private fun joinThousands(tokens: List<Token>): List<Token> {
        val currency = Phrases((vocabulary.currencies.map { it.first } + context.currencies.flatMap { listOf(it.code, it.symbol) }).map { it to Unit })
        val joined = mutableListOf<Token>()
        tokens.forEachIndexed { place, token ->
            val last = joined.lastOrNull()
            val isNext = last != null && last.isNumber && token.isNumber && !token.isGlued && THOUSANDS_BEGIN.matches(last.text) && THOUSANDS_GO_ON.matches(token.text) &&
                !(last.isGlued && joined.getOrNull(joined.lastIndex - 1)?.kind == TokenKind.SIGN && joined[joined.lastIndex - 1].text !in OPENING)
            if (isNext && areThousands(joined, token, hasCurrency = currency.at(tokens, place + 1) != null || currency.before(joined, joined.lastIndex) != null, isEverything = tokens.size == 2)) {
                val text = last!!.text + " " + token.text
                joined[joined.lastIndex] = Token(last.start, token.end, text, TokenKind.NUMBER, last.isGlued, listOf(text))
            } else {
                joined += token
            }
        }
        return joined
    }

    /** Whether [next] goes on with the number at the end of [before]. */
    private fun areThousands(before: List<Token>, next: Token, hasCurrency: Boolean, isEverything: Boolean): Boolean {
        val place = before.lastIndex
        val first = before[place].text
        if (first.any { !it.isDigit() }) return true
        val value = first.fold(0) { number, char -> number * 10 + char.digitToInt() }
        // Nothing but thousands looks like this
        val isRound = next.text.startsWith("000") || next.text.all { it.isDigit() } && next.text.length > 3
        if (vocabulary.numberNames.before(before, place + 1) != null) return false
        // In "42 размер 2 300" the size has its number already
        fun hasItsNumber(length: Int) = before.getOrNull(place - length - 1)?.isNumber == true && vocabulary.countedThings.at(before, place - length) != null
        if (vocabulary.numberedThings.before(before, place)?.let { !hasItsNumber(it.length) } == true) return false
        if (before.getOrNull(place - 1)?.isCode() == true) return false
        // The road "м4"
        if (before[place].isGlued && before[place - 1].let { it.kind == TokenKind.WORD && it.text.length <= SHORT_CODE } && !hasCurrencyBefore(before, place)) return false
        if (isRound) return true
        val mayBeTime = value <= 24 && with(vocabulary) { listOf(beforeTime, unclearBeforeTime) }.any { it.before(before, place) != null }
        val mayBeDay = value <= 31 && (vocabulary.beforeDayNumber.before(before, place) != null || vocabulary.words.dayAfterMonth && vocabulary.months.before(before, place) != null)
        // "пирожков 5 300": five of them, for 300
        if (place > 0 && vocabulary.isSeveral(before[place - 1]) && (0 until place - 1).all { vocabulary.spending.at(before, it) != null }) return false
        // No phone is called "89 990"
        if (isSpaceUsual && value in MOST_MODELS..199 && next.text.endsWith("0") && vocabulary.models.before(before, place) != null) return true
        val mayBeName = vocabulary.sometimesNumbered.before(before, place)?.let { !hasItsNumber(it.length) } == true
        if (mayBeTime || mayBeDay || mayBeName && vocabulary.numberedOrBought.before(before, place) == null) return false
        // "500 300" and nothing else
        if (first.length == 3 && isEverything) return false
        // "245 350" may as well be a flight and its price
        return first.length < 3 || isSpaceUsual && (hasCurrency || next.text.take(3).endsWith("00"))
    }

    private fun hasCurrencyBefore(tokens: List<Token>, place: Int) = CurrencyFinder(tokens, vocabulary, context.currencies).before(place) != null

    private fun take(first: Int, end: Int) = (first until end).forEach { taken[it] = true }

    private fun takeTags(): List<String> {
        val tags = mutableListOf<String>()
        for (place in tokens.indices) {
            if (!isFree(place) || tokens[place].text != "#" && tokens[place].text != "＃") continue
            var end = place + 1
            while (end < tokens.size && tokens[end].isGlued && (tokens[end].kind != TokenKind.SIGN || tokens[end].text in setOf("_", "-"))) end++
            // "#5" is a number of something
            if ((place until end).none { tokens[it].isWord }) continue
            tags += sentence.substring(tokens[place + 1].start, tokens[end - 1].end).tidyTag()
            take(place, end)
        }
        return tags.tidyTags()
    }

    /** Transfers and debts are not for this form, but what a transfer costs is. */
    private fun otherKind(isInName: (Int) -> Boolean): OtherKind? {
        for (place in tokens.indices.filter { !isInName(it) }) {
            for ((words, kind) in listOf(vocabulary.debt to OtherKind.DEBT, vocabulary.transfer to OtherKind.TRANSFER)) {
                val found = words.at(tokens, place) ?: continue
                if (vocabulary.payable.at(tokens, place + found.length) == null && vocabulary.payable.before(tokens, place) == null) return kind
            }
            // "Paid Omar back"
            val isPair = vocabulary.debtPairs.any { (first, second) ->
                val found = first.at(tokens, place) ?: return@any false
                val start = place + found.length
                (1..MOST_BETWEEN).any { length -> second.at(tokens, start + length) != null && (start until start + length).all { tokens[it].isWord } }
            }
            if (isPair) return OtherKind.DEBT
        }
        return null
    }

    private fun isPaidWith(wallet: FoundName) = vocabulary.beforeWallet.before(tokens, wallet.first) != null

    /** Of several wallets the one it was paid with, or none when that is not clear. */
    private fun walletOf(found: List<FoundName>): FoundName? {
        // A card says more than its account
        fun best(named: List<FoundName>) = named.firstOrNull { it.id != accountOf(it) } ?: named.firstOrNull()
        if (found.map(::accountOf).distinct().size < 2) return best(found)
        return found.filter(::isPaidWith).takeIf { named -> named.map(::accountOf).distinct().size == 1 }?.let(::best)
    }

    private fun accountOf(wallet: FoundName): String = context.wallets.find { it.id == wallet.id }?.accountId ?: wallet.id

    private fun takeWallet(wallet: FoundName) {
        val before = vocabulary.beforeWallet.before(tokens, wallet.first)?.length ?: 0
        val after = vocabulary.afterWallet.at(tokens, wallet.end)?.length ?: 0
        take(wallet.first - before, wallet.end + after)
    }

    private fun findDays(): List<FoundDay> = DayFinder(vocabulary, context).find(tokens, isFree) { currencies.at(it) != null }

    /** One day at most. Two that differ leave it open, and so does one that can be read in two ways. */
    private fun takeDay(): Long? {
        val found = findDays()
        found.forEach { take(it.first, it.end) }
        // "Friday the 5th" says the same day twice, and the number is the more exact one
        return found.map { it.day }.distinct().singleOrNull() ?: found.filter { it.isExact }.map { it.day }.distinct().singleOrNull()
    }

    /** The name of the currency next to a number. It says how many decimals to expect. */
    private fun spokenCurrency(): String? = tokens.indices.firstNotNullOfOrNull { place ->
        currencies.at(place)?.takeIf { isFree(place) && (isNumeric(place - 1) || isNumeric(place + it.length)) }?.value
    }

    /** Whether the tokens belong to the name of a currency beside a number: "dollars" in "20 Canadian dollars". */
    private fun isInCurrency(place: Int, length: Int): Boolean = (maxOf(0, place - MOST_BETWEEN)..place).any { start ->
        val end = start + (currencies.at(start)?.length ?: return@any false)
        end >= place + length && (isNumeric(start - 1) || isNumeric(end))
    }

    private fun isNumeric(place: Int): Boolean = tokens.getOrNull(place)?.isNumber == true || vocabulary.numbers.at(tokens, place) != null

    private fun currencyOf(walletId: String?): String? = context.wallets.find { it.id == walletId }?.currencyCode

    /**
     * Which of the currencies with this name, in every language: the one of the wallet that was named or that is on the
     * form, or the only one that the user has. Null when it can be several: "3000 dinars" may be those of Serbia or Kuwait.
     */
    private fun codeOf(name: String, wallet: FoundName?): String? {
        val codes = CurrencyFamilies.codesOf(name)
        codes.singleOrNull()?.let { return it }
        // Two cards, or a card with two accounts, can have the same name
        val title = context.wallets.find { it.id == wallet?.id }?.name
        val ofWallet = context.wallets.filter { it.name == title }.map { it.currencyCode }.distinct().filter { it in codes }
        val usual = currencyOf(context.defaultWalletId)?.takeIf { it in codes }
        if (ofWallet.isNotEmpty()) return ofWallet.singleOrNull() ?: usual?.takeIf { it in ofWallet }
        if (usual != null) return usual
        val ofUser = context.wallets.map { it.currencyCode }.filter { it in codes }.ifEmpty { context.currencies.map { it.code }.filter { it in codes } }
        return ofUser.distinct().singleOrNull()
    }

    /** A guess for how many decimals to expect, which is all it is good for. */
    private fun likelyCodeOf(name: String): String {
        val codes = CurrencyFamilies.codesOf(name)
        return currencyOf(context.defaultWalletId)?.takeIf { it in codes }
            ?: codes.firstOrNull { code -> context.wallets.any { it.currencyCode == code } }
            ?: codes.firstOrNull { code -> context.currencies.any { it.code == code } }
            ?: codes.first()
    }

    private fun decimalsOf(code: String?): Int =
        if (code == null) CurrencyDecimals.DEFAULT else context.currencies.find { it.code == code }?.decimals ?: CurrencyDecimals.of(code)

    private fun readDigits(text: String, decimals: Int, style: MoneyStyle): BigDecimal? {
        fun read(places: Int) = MoneyParser.parse(text, places, allowZero = true, style = style)
        val result = read(decimals)
        // "1,5 million" of a currency without decimals
        val isTooExact = result is MoneyParser.Result.Error && result.reason == MoneyParser.Reason.TOO_MANY_DECIMALS
        return ((if (isTooExact) read(CurrencyDecimals.DEFAULT) else result) as? MoneyParser.Result.Ok)?.value
    }

    /** When it is not sure that money came in, it was spent. */
    private fun typeOf(amount: FoundAmount?, isSettling: Boolean): TransactionType? {
        if (amount != null && isAdded(amount)) return TransactionType.INCOME
        if (isSettling) return TransactionType.EXPENSE.takeIf { rangeOf(vocabulary.spending) != null }
        val income = rangeOf(vocabulary.income)
        val received = rangeOf(vocabulary.received)
        val wages = rangeOf(vocabulary.wages)
        // "Got paid" is not "paid"
        val spending = tokens.indices.firstOrNull { vocabulary.spending.at(tokens, it) != null && (income == null || it !in income) }
        val hasGot = amount != null && vocabulary.incomeBeforeAmount.before(tokens, amount.first) != null
        return when {
            income != null && (spending == null || income.first < spending) -> TransactionType.INCOME
            received != null && (spending == null || received.first < spending) && isAboutMoney(received, amount) -> TransactionType.INCOME
            // "Salary paid 3000", but not "paid salary 200"
            wages != null && spending != null && wages.first < spending && isAboutNothingElse(amount) -> TransactionType.INCOME
            spending != null -> TransactionType.EXPENSE
            wages != null && (received != null || rangeOf(vocabulary.incomeBeforeAmount) != null || isAboutNothingElse(amount)) -> TransactionType.INCOME
            hasGot -> TransactionType.INCOME
            else -> null
        }
    }

    private fun rangeOf(words: Phrases<Unit>): IntRange? =
        tokens.indices.firstNotNullOfOrNull { place -> words.at(tokens, place)?.let { place until place + it.length } }

    private fun smallWordAt(place: Int): Int? =
        with(vocabulary) { listOf(beginnings, endings, beforeAmount, afterAmount) }.mapNotNull { it.at(tokens, place)?.length }.maxOrNull()

    /** "Received 50" and "500 मिले", but not "received parcel 5". */
    private fun isAboutMoney(received: IntRange, amount: FoundAmount?): Boolean {
        fun isMoney(place: Int) = amount != null && place in amount.first until amount.end || tokens[place].isNumber ||
            tokens.indices.any { start -> vocabulary.wages.at(tokens, start)?.let { place in start until start + it.length } == true }

        fun isSmall(place: Int) = !tokens[place].isWord || !isFree(place) || smallWordAt(place) != null
        val next = (received.last + 1 until tokens.size).firstOrNull { isMoney(it) || !isSmall(it) || vocabulary.from.at(tokens, it) != null }
        val previous = (received.first - 1 downTo 0).firstOrNull { isMoney(it) || !isSmall(it) }
        return listOfNotNull(next, previous).any { isMoney(it) } || next != null && vocabulary.from.at(tokens, next) != null
    }

    /** "My monthly salary for December 3000", but not "maid salary 200". Who it came from may be said. */
    private fun isAboutNothingElse(amount: FoundAmount?): Boolean {
        var place = 0
        while (place < tokens.size) {
            val isWage = vocabulary.wages.at(tokens, place)
            val length = isWage?.length ?: vocabulary.months.at(tokens, place)?.length ?: vocabulary.besideWages.at(tokens, place)?.length ?: smallWordAt(place).takeIf { vocabulary.from.at(tokens, place) == null }
            when {
                length != null -> place += length
                vocabulary.from.at(tokens, place) != null && isFree(place) -> return true
                tokens[place].isWord && isFree(place) && (amount == null || place !in amount.first until amount.end) -> return false
                else -> place++
            }
        }
        return true
    }

    /** "+50" and "+ 50", at the beginning or after a space. */
    private fun isAdded(amount: FoundAmount): Boolean {
        val sign = tokens.getOrNull(amount.first - 1)?.takeIf { it.text == "+" || it.text == "＋" } ?: return false
        return !sign.isGlued && (amount.first == 1 || tokens[amount.first].isGlued)
    }

    /** Of the type of the transaction, which is what the form is for if the sentence does not say it. */
    private fun categoryOf(found: List<FoundName>, type: TransactionType?): FoundName? {
        val wanted = if ((type ?: context.type) == TransactionType.INCOME) TransactionType.INCOME else TransactionType.EXPENSE
        val possible = found.filter { it.type == wanted }
        val best = possible.filter { it.isWhole }.ifEmpty { possible }
        val longest = best.maxOfOrNull { it.end - it.first }
        return best.filter { it.end - it.first == longest }.takeIf { names -> names.map { it.id }.distinct().size == 1 }?.first()
    }

    private fun takeAmount(amount: FoundAmount) {
        var first = amount.first
        while (true) {
            val before = vocabulary.beforeAmount.before(tokens, first)?.length ?: break
            if (!(first - before until first).all(isFree)) break
            first -= before
        }
        val after = vocabulary.afterAmount.at(tokens, amount.end)?.length ?: 0
        take(first, amount.end + after)
    }

    private fun description(category: FoundName?): String {
        val left = trimmed(tokens.indices.filter(isFree))
        val words = (if (category?.isWhole == true && category.type == TransactionType.EXPENSE) withoutName(left, category) else left)
            .ifEmpty { category?.let { (it.first until it.end).toList() }.orEmpty() }
        val text = StringBuilder()
        words.forEachIndexed { index, place ->
            val before = words.getOrNull(index - 1)
            if (before != null && isApart(before, place)) text.append(' ')
            text.append(tokens[place].text)
        }
        return text.toString()
    }

    /** Whether there is a space between two words that are left. Where something was taken out, there is one, except in Chinese. */
    private fun isApart(before: Int, place: Int): Boolean = when {
        place == before + 1 -> !tokens[place].isGlued
        tokens[place].isPunctuation() -> false
        else -> tokens[place].kind != TokenKind.CHARACTER || tokens[before].kind != TokenKind.CHARACTER
    }

    /** "Groceries milk 12" is about milk. "Groceries at the market" stays as it is. */
    private fun withoutName(left: List<Int>, category: FoundName): List<Int> {
        val name = (category.first until category.end).toList()
        val rest = when (name) {
            left.take(name.size) -> left.drop(name.size)
            left.takeLast(name.size) -> left.dropLast(name.size)
            else -> return left
        }
        return if (rest.isNotEmpty() && trimmed(rest).size == rest.size) rest else left
    }

    /** Without the small words and signs at both ends that are left when the rest has been taken out. */
    private fun trimmed(places: List<Int>): List<Int> {
        var left = places
        while (left.isNotEmpty()) {
            val first = left.first()
            val length = vocabulary.beginnings.at(tokens, first)?.length?.takeIf { left.take(it) == (first until first + it).toList() }
                ?: if (tokens[first].isPunctuation()) 1 else break
            left = left.drop(length)
        }
        while (left.isNotEmpty()) {
            val end = left.last() + 1
            val length = vocabulary.endings.before(tokens, end)?.length?.takeIf { left.takeLast(it) == (end - it until end).toList() }
                ?: if (tokens[end - 1].isPunctuation()) 1 else break
            left = left.dropLast(length)
        }
        return left
    }

    /** A comma at the end means nothing, while an emoji or a bracket may. */
    private fun Token.isPunctuation() = kind == TokenKind.SIGN && text.length == 1 && text[0] in PUNCTUATION

    private companion object {
        const val PUNCTUATION = ".,;:!?-–—+=،؛؟。，、；：！？।~_/*"
        /** Up to three digits, and groups of three behind them. */
        val THOUSANDS_BEGIN = Regex("[^\\D0]\\d{0,2}(\\s\\d{3})*")

        /** Groups of three, and maybe decimals. */
        val THOUSANDS_GO_ON = Regex("\\d{3}(\\s\\d{3})*([.,٫]\\d{1,2})?")

        /** Letters in front of the number of a road, a flight or a place to park. */
        const val SHORT_CODE = 3

        /** Phones and tablets have smaller numbers. */
        const val MOST_MODELS = 30

        /** Signs that can stand right before an amount. */
        val OPENING = setOf("$", "€", "£", "₽", "₹", "¥", "৳", "(", "+", "=")

        /** The words of a name between "paid" and "back". */
        const val MOST_BETWEEN = 3
    }
}
