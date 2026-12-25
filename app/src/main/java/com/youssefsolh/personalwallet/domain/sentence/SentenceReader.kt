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

    /** The names of the language, and the codes and signs that the user has in the app. */
    private val currencies = Phrases(
        context.currencies.map { it.code to it.code } +
            context.currencies.filter { currency -> currency.symbol.isNotBlank() && vocabulary.currencies.none { it.first.equals(currency.symbol, ignoreCase = true) } }
                .map { it.symbol to it.code } +
            vocabulary.currencies
    )

    fun read(): ReadSentence {
        val tags = takeTags()
        val days = findDays()
        val wallets = names.wallets(tokens, isFree) { place ->
            tokens[place].isWord && days.none { place in it.first until it.end } && vocabulary.numbers.at(tokens, place) == null
        }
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
            type = type ?: category?.type?.takeIf { it == TransactionType.INCOME },
            day = day,
            walletId = wallet?.id,
            categoryId = category?.id,
            description = description(category),
            tags = tags,
            otherKind = otherKind ?: if (goesBetweenWallets) OtherKind.TRANSFER else null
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

    private fun findDays(): List<FoundDay> = DayFinder(vocabulary, context).find(tokens, isFree) { currencies.at(tokens, it) != null }

    /** One day at most. Two that differ leave it open, and so does one that can be read in two ways. */
    private fun takeDay(): Long? {
        val found = findDays()
        found.forEach { take(it.first, it.end) }
        // "Friday the 5th" says the same day twice, and the number is the more exact one
        return found.map { it.day }.distinct().singleOrNull() ?: found.filter { it.isExact }.map { it.day }.distinct().singleOrNull()
    }

    /** The currency next to a number. It says how many decimals to expect. */
    private fun spokenCurrency(): String? = tokens.indices.firstNotNullOfOrNull { place ->
        currencies.at(tokens, place)?.takeIf { isFree(place) && (isNumeric(place - 1) || isNumeric(place + it.length)) }?.value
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

    private fun typeOf(amount: FoundAmount?): TransactionType? {
        if (amount != null && isAdded(amount)) return TransactionType.INCOME
        val income = tokens.indices.firstNotNullOfOrNull { place -> vocabulary.income.at(tokens, place)?.let { place until place + it.length } }
        // "Got paid" is not "paid"
        val spending = tokens.indices.firstOrNull { vocabulary.spending.at(tokens, it) != null && (income == null || it !in income) }
        return when {
            income != null && (spending == null || income.first < spending) -> TransactionType.INCOME
            spending != null -> TransactionType.EXPENSE
            amount != null && vocabulary.incomeBeforeAmount.before(tokens, amount.first) != null -> TransactionType.INCOME
            else -> null
        }
    }

    /** "+50" and "+ 50", at the beginning or after a space. */
    private fun isAdded(amount: FoundAmount): Boolean {
        val sign = tokens.getOrNull(amount.first - 1)?.takeIf { it.text == "+" || it.text == "＋" } ?: return false
        return !sign.isGlued && (amount.first == 1 || tokens[amount.first].isGlued)
    }

    private fun categoryOf(found: List<FoundName>, type: TransactionType?): FoundName? {
        val expenses = found.filter { it.type == TransactionType.EXPENSE }
        // "Gift 20" and "investment 100" may be categories of income, but nothing says that it came in
        val income = found.filter { it.type == TransactionType.INCOME && (type == TransactionType.INCOME || it.isWhole && saysIncome(it)) }
        val possible = when (type) {
            TransactionType.INCOME -> income
            TransactionType.EXPENSE -> expenses
            else -> expenses.ifEmpty { income }
        }
        val best = possible.filter { it.isWhole }.ifEmpty { possible }
        val longest = best.maxOfOrNull { it.end - it.first }
        return best.filter { it.end - it.first == longest }.takeIf { names -> names.map { it.id }.distinct().size == 1 }?.first()
    }

    private fun saysIncome(name: FoundName) = (name.first until name.end).any { vocabulary.income.at(tokens, it) != null }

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
