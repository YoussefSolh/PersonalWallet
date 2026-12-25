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
        val days = findDays()
        val isInFuture = DayFinder(vocabulary, context).isInFuture(tokens, isFree)
        val wallets = names.wallets(
            tokens, isFree,
            isWord = { place -> tokens[place].isWord && days.none { place in it.first until it.end } && vocabulary.numbers.at(tokens, place) == null },
            isCurrency = { place, length -> currencies.at(place)?.length == length && (isNumeric(place - 1) || isNumeric(place + length)) }
        )
        val wallet = walletOf(wallets)
        val isSent = tokens.indices.any { vocabulary.sending.at(tokens, it) != null } && wallets.any { vocabulary.toWallet.before(tokens, it.first) != null }
        val goesBetweenWallets = isSent || wallets.filter(::isPaidWith).map { it.id }.distinct().size > 1
        if (wallet != null) takeWallet(wallet)
        val day = takeDay()
        val categories = names.categories(tokens, isFree)
        val isInName = { place: Int -> categories.any { it.isWhole && place in it.first until it.end } }
        val otherKind = otherKind(isInName)

        val decimals = decimalsOf(spokenCurrency() ?: currencyOf(wallet?.id ?: context.defaultWalletId))
        val style = MoneyStyle(decimalSeparator = context.decimalSeparator, groupingSeparator = context.groupingSeparator)
        val numbers = NumberFinder(vocabulary) { readDigits(it, decimals, style) }.find(tokens, isFree)
        val amount = AmountFinder(vocabulary, tokens, currencies, decimals, isFree, isInName).find(numbers)

        val type = typeOf(amount)
        val category = categoryOf(categories.filter { amount == null || it.end <= amount.first || it.first >= amount.end }, type)
        if (amount != null) takeAmount(amount)

        return ReadSentence(
            amount = amount?.value,
            currency = amount?.currency?.takeIf { it != AmountFinder.SMALL_COINS }?.let(::codeOf),
            type = type,
            day = day,
            walletId = wallet?.id,
            categoryId = category?.id,
            description = description(category),
            tags = tags,
            otherKind = otherKind ?: if (goesBetweenWallets) OtherKind.TRANSFER else null,
            isInFuture = day == null && isInFuture
        )
    }

    /** "1 200" is one number, whatever separates thousands in the region. In "line 42 350" and "at 8 120" they are two. */
    private fun joinThousands(tokens: List<Token>): List<Token> {
        val joined = mutableListOf<Token>()
        val isSpaceUsual = context.groupingSeparator?.isWhitespace() == true
        for (token in tokens) {
            val last = joined.lastOrNull()
            val groups = last?.text?.split(' ').orEmpty()
            val belongs = last != null && last.isNumber && token.isNumber && token.start == last.end + 1 &&
                groups.all { group -> group.all { it.isDigit() } } && groups.first().length <= 3 && groups.drop(1).all { it.length == 3 } &&
                groups.first().first().digitToInt() != 0 && LAST_THOUSANDS.matches(token.text) && !(last.isGlued && joined.getOrNull(joined.lastIndex - 1)?.kind == TokenKind.SIGN) &&
                // "245 000" may be thousands, "245 350" may as well be a flight and its price
                (groups.size > 1 || groups.first().length < 3 || token.text.startsWith("000") || isSpaceUsual && token.text.take(3).endsWith("00")) &&
                wordsBeforeOtherNumbers.none { it.before(joined, joined.lastIndex) != null } && joined.getOrNull(joined.lastIndex - 1)?.isCode() != true
            if (belongs) {
                val text = last!!.text + " " + token.text
                joined[joined.lastIndex] = Token(last.start, token.end, text, TokenKind.NUMBER, last.isGlued, listOf(text))
            } else {
                joined += token
            }
        }
        return joined
    }

    private val wordsBeforeOtherNumbers
        get() = with(vocabulary) { listOf(numberedThings, sometimesNumbered, beforeTime, unclearBeforeTime, beforeDayNumber, months) }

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
        if (found.map { it.id }.distinct().size < 2) return found.firstOrNull()
        return found.filter(::isPaidWith).takeIf { named -> named.map { it.id }.distinct().size == 1 }?.first()
    }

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

    /** The currency next to a number. It says how many decimals to expect. */
    private fun spokenCurrency(): String? = tokens.indices.firstNotNullOfOrNull { place ->
        currencies.at(place)?.takeIf { isFree(place) && (isNumeric(place - 1) || isNumeric(place + it.length)) }?.value
    }?.let(::codeOf)

    private fun isNumeric(place: Int): Boolean = tokens.getOrNull(place)?.isNumber == true || vocabulary.numbers.at(tokens, place) != null

    private fun currencyOf(walletId: String?): String? = context.wallets.find { it.id == walletId }?.currencyCode

    /** Which of the currencies with this name: the one of the usual wallet, or one that is in use. */
    private fun codeOf(name: String): String {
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
    private fun typeOf(amount: FoundAmount?): TransactionType? {
        if (amount != null && isAdded(amount)) return TransactionType.INCOME
        val income = rangeOf(vocabulary.income)
        val received = rangeOf(vocabulary.received)
        val wages = rangeOf(vocabulary.wages)
        // "Got paid" is not "paid"
        val spending = tokens.indices.firstOrNull { vocabulary.spending.at(tokens, it) != null && (income == null || it !in income) }
        val hasGot = amount != null && vocabulary.incomeBeforeAmount.before(tokens, amount.first) != null
        return when {
            income != null && (spending == null || income.first < spending) -> TransactionType.INCOME
            received != null && (spending == null || received.first < spending) && isAboutMoney(received, amount) -> TransactionType.INCOME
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

    /** "My salary for December 3000", but not "maid salary 200". Who it came from may be said. */
    private fun isAboutNothingElse(amount: FoundAmount?): Boolean {
        var place = 0
        while (place < tokens.size) {
            val isWage = vocabulary.wages.at(tokens, place)
            val length = isWage?.length ?: vocabulary.months.at(tokens, place)?.length ?: smallWordAt(place).takeIf { vocabulary.from.at(tokens, place) == null }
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
        /** Three digits, and maybe decimals. */
        val LAST_THOUSANDS = Regex("\\d{3}([.,٫]\\d{1,2})?")

        /** The words of a name between "paid" and "back". */
        const val MOST_BETWEEN = 3
    }
}
