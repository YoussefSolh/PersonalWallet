package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sentence.Phrases.Companion.pieces

/** The name of a wallet or a category in a sentence, from the token [first] to before [end]. */
internal class FoundName(
    val id: String,
    val first: Int,
    val end: Int,
    val type: TransactionType? = null,
    /** Not only a part of a longer name. */
    val isWhole: Boolean = true
)

/** Finds the wallets and categories that a sentence names. The longest name wins. */
internal class NameFinder(private val vocabulary: Vocabulary, private val context: SentenceContext) {

    private class NamePart(val id: String, val type: TransactionType, val isWhole: Boolean)

    private val article = with(Tokenizer) { vocabulary.words.article.toKey() }
    private val joins = with(Tokenizer) { vocabulary.words.nameJoins.pieces().map { it.toKey() } }

    private val walletNames = Phrases(context.wallets.flatMap { wallet -> spellings(cut(wallet.name)).map { it to wallet.id } })
    private val categoryNames = Phrases(context.categories.flatMap { category -> spellings(cut(category.name)).map { it to category.id } })

    /** For each kind the wallet that is called by it and nothing else, by the place of the kind in the list. */
    private val onlyOfKind: Map<Int, String> = vocabulary.words.walletKinds.indices.mapNotNull { kind ->
        val names = Phrases.of(vocabulary.words.walletKinds[kind])
        val ofKind = context.wallets.filter { wallet ->
            val name = cut(wallet.name).filter { it.kind != TokenKind.SIGN }
            names.at(name, 0)?.length == name.size
        }
        ofKind.singleOrNull()?.let { kind to it.id }
    }.toMap()

    /**
     * [isWord] says whether a word is one that has no other meaning, such as a day or a number, and [isCurrency] whether so
     * many words from a place on are the currency of a number: "3 dollars" is no payment from the wallet "Dollars".
     */
    fun wallets(tokens: List<Token>, isFree: (Int) -> Boolean, isWord: (Int) -> Boolean, isCurrency: (Int, Int) -> Boolean): List<FoundName> = findAll(tokens, isFree) { place ->
        val name = walletNames.at(tokens, place)
        val isPaidWith = vocabulary.beforeWallet.before(tokens, place) != null || tokens[place].let { it.forms.size > 1 && walletNames.at(listOf(it.keyOnly()), 0) == null }
        val kind = vocabulary.walletKinds.at(tokens, place)
        val end = place + (name?.length ?: kind?.length ?: return@findAll null)
        val isAlone = isPaidWith || end == tokens.size || !isWord(end) || !isFree(end) || vocabulary.afterWallet.at(tokens, end) != null
        // "Card" can be the name of a wallet, but not in "a birthday card for mum"
        if (kind?.length == 1 && end == place + 1 && !isAlone) return@findAll null
        // What the bank takes for itself is no more paid from the bank account than anything else
        val before = place - (vocabulary.beforeWallet.before(tokens, place)?.length ?: 0)
        val isFee = vocabulary.payable.at(tokens, end) != null || vocabulary.payable.before(tokens, place) != null || vocabulary.payable.before(tokens, before) != null
        if (name == null && isFee) return@findAll null
        if (vocabulary.beforeWallet.before(tokens, place) == null && isCurrency(place, end - place)) return@findAll null
        // A wallet and a category can have the same name
        if (name != null && (isPaidWith || categoryNames.at(tokens, place)?.length != name.length)) {
            return@findAll FoundName(name.value, place, end)
        }
        if (name != null || kind == null) null else onlyOfKind[kind.value]?.let { FoundName(it, place, end) }
    }

    fun categories(tokens: List<Token>, isFree: (Int) -> Boolean): List<FoundName> {
        val parts = context.categories.flatMap { category -> partsOf(category).map { it to category } }
        // "Media" can be a part of two names. Then it says nothing
        val shared = parts.groupBy { (part, category) -> part to category.type }.filterValues { it.size > 1 }.keys
        val names = Phrases(
            context.categories.flatMap { category -> spellings(cut(category.name)).map { it to NamePart(category.id, category.type, isWhole = true) } } +
                parts.filter { (part, category) -> part to category.type !in shared }
                    .map { (part, category) -> part to NamePart(category.id, category.type, isWhole = false) }
        )
        // Names of income and of expenses can be the same, so both are looked for
        return TransactionType.entries.flatMap { type ->
            val ofType = names.only { it.type == type }
            findAll(tokens, isFree) { place -> ofType.at(tokens, place)?.let { FoundName(it.value.id, place, place + it.length, type, it.value.isWhole) } }
        }
    }

    private fun cut(name: String): List<Token> = vocabulary.tokenizer.cut(name)

    private fun Token.keyOnly() = Token(start, end, text, kind, isGlued, listOf(key))

    /** A name as it may stand in a sentence: without an emoji around it, with its article or without. */
    private fun spellings(name: List<Token>): List<String> {
        val words = name.dropWhile { it.kind == TokenKind.SIGN }.dropLastWhile { it.kind == TokenKind.SIGN }
        if (words.none { it.isWord } || words.sumOf { it.key.length } < 2) return emptyList()
        val text = words.joinToString(" ") { it.key }
        val hasArticle = article.isNotEmpty() && text.startsWith(article) && words[0].key.length > article.length + 1
        return if (hasArticle) listOf(text, text.removePrefix(article)) else listOf(text)
    }

    /** "Food" and "dining", from "Food & dining", and names in the singular. */
    private fun partsOf(category: NamedCategory): List<String> {
        val tokens = cut(category.name)
        val parts = mutableListOf(mutableListOf<Token>())
        for (token in tokens) {
            // "And" is written together with the next word in Arabic
            val join = joins.firstOrNull { article.isNotEmpty() && token.key.startsWith(it + article) }
            when {
                token.kind == TokenKind.SIGN || token.key in joins -> parts += mutableListOf<Token>()
                join != null -> parts += mutableListOf(Token(token.start, token.end, token.text, token.kind, token.isGlued, listOf(token.key.removePrefix(join))))
                else -> parts.last() += token
            }
        }
        val names = parts.filter { it.isNotEmpty() }.flatMap(::spellings)
        val ending = vocabulary.words.pluralEnding
        val singular = if (ending.isEmpty()) emptyList() else names.filter { ' ' !in it && it.length > 4 && it.endsWith(ending) }.map { it.removeSuffix(ending) }
        return (if (parts.count { it.isNotEmpty() } > 1) names + singular else singular).distinct()
    }

    private fun findAll(tokens: List<Token>, isFree: (Int) -> Boolean, at: (Int) -> FoundName?): List<FoundName> {
        val found = mutableListOf<FoundName>()
        var place = 0
        while (place < tokens.size) {
            val name = if (isFree(place)) at(place)?.takeIf { (it.first until it.end).all(isFree) } else null
            if (name != null) found += name
            place = name?.end ?: (place + 1)
        }
        return found
    }
}
