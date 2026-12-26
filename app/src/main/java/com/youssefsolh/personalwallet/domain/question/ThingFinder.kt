package com.youssefsolh.personalwallet.domain.question

import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.sentence.NamedCategory
import com.youssefsolh.personalwallet.domain.sentence.Phrases
import com.youssefsolh.personalwallet.domain.sentence.Phrases.Companion.pieces
import com.youssefsolh.personalwallet.domain.sentence.Token
import com.youssefsolh.personalwallet.domain.sentence.TokenKind
import com.youssefsolh.personalwallet.domain.sentence.Tokenizer

/** What a name in a question can belong to. */
internal sealed interface Thing {
    data class Wallet(val id: String) : Thing
    data class Card(val id: String) : Thing
    data class Category(val id: String, val type: TransactionType) : Thing
    data class Tag(val name: String) : Thing
    data class Person(val name: String) : Thing
}

/** Everything the user has given a name to, found by the whole name, by a part of it, or in another form of the word. */
internal class ThingFinder(private val vocabulary: QuestionVocabulary, context: QuestionContext) {

    class Found(val things: Set<Thing>, val length: Int, val isExact: Boolean)

    private val tokenizer = vocabulary.tokenizer
    private val article = with(Tokenizer) { vocabulary.sentences.words.article.toKey() }
    private val joins = with(Tokenizer) { vocabulary.sentences.words.nameJoins.pieces().map { it.toKey() } }

    private val names: List<Pair<String, Thing>> = context.run {
        wallets.flatMap { wallet -> spellings(cut(wallet.name)).map { it to Thing.Wallet(wallet.id) } } +
            cards.flatMap { card -> spellings(cut(card.name)).map { it to Thing.Card(card.id) } } +
            categories.flatMap { category -> spellings(cut(category.name)).map { it to Thing.Category(category.id, category.type) } } +
            partsOfCategories(categories) +
            tags.flatMap { tag -> spellings(cut(tag)).map { it to Thing.Tag(tag) } } +
            people.flatMap { person -> spellings(cut(person)).map { it to Thing.Person(person) } } +
            onlyOfKind(this)
    }

    private val exact = grouped(names)
    private val stems = grouped(names.flatMap { (name, thing) -> formsOf(name).map { it to thing } })

    fun at(tokens: List<Token>, place: Int): Found? {
        val found = exact.at(tokens, place)
        // As it is written, and not only without what the language has put in front of it or behind it
        val isWritten = found != null && exact.at(tokens.subList(place, place + found.length).map { it.withForms(listOf(it.key)) }, 0)?.length == found.length
        val other = stems.at(tokens.drop(place).take(stems.mostTokens).map { token -> token.withForms(token.forms.flatMap(vocabulary::stemsOf)) }, 0)
        return when {
            found == null -> other?.let { Found(it.value, it.length, isExact = false) }
            other == null || other.length <= found.length -> Found(found.value, found.length, isWritten)
            else -> Found(other.value, other.length, isExact = false)
        }
    }

    /** A name of one word with all its endings taken off, and a longer one word by word. */
    private fun formsOf(name: String): List<String> {
        val words = name.split(' ')
        return if (words.size == 1) vocabulary.stemsOf(name) else words.fold(listOf("")) { names, word ->
            names.flatMap { before -> vocabulary.stemsOf(word).map { "$before $it".trim() } }.take(MOST_FORMS)
        }
    }

    private fun grouped(names: List<Pair<String, Thing>>): Phrases<Set<Thing>> =
        Phrases(names.groupBy({ it.first }, { it.second }).map { (name, things) -> name to things.toSet() })

    /** "Card" is the wallet called that, as in a sentence: another word of the same kind finds it too, if there is only one. */
    private fun onlyOfKind(context: QuestionContext): List<Pair<String, Thing>> = vocabulary.sentences.words.walletKinds.flatMap { kind ->
        val words = Phrases.of(kind)
        val ofKind = context.wallets.filter { wallet ->
            val name = cut(wallet.name).filter { it.kind != TokenKind.SIGN }
            words.at(name, 0)?.length == name.size
        }
        ofKind.singleOrNull()?.let { wallet -> kind.pieces().flatMap { spellings(Tokenizer().cut(it)) }.map { it to Thing.Wallet(wallet.id) } }.orEmpty()
    }.distinct()

    /** "Food" and "dining", from "Food & dining". One that several categories share says nothing. */
    private fun partsOfCategories(categories: List<NamedCategory>): List<Pair<String, Thing>> {
        val whole = categories.flatMap { spellings(cut(it.name)) }.toSet()
        return categories.flatMap { category -> partsOf(cut(category.name)).flatMap(::spellings).distinct().map { it to category } }
            .groupBy { (part, category) -> part to category.type }.values
            .mapNotNull { it.singleOrNull() }
            // "En" of "en-cas" is a small word like any other
            .filter { (part, _) -> part !in whole && !isSmallWord(part) }
            .map { (part, category) -> part to Thing.Category(category.id, category.type) }
    }

    private fun isSmallWord(part: String): Boolean =
        vocabulary.cues.at(cut(part), 0)?.let { it.length == cut(part).size && (Cue.FILLER in it.value || Cue.AND in it.value) } == true

    private fun partsOf(name: List<Token>): List<List<Token>> {
        val parts = mutableListOf(mutableListOf<Token>())
        for (token in name) {
            // "And" is written together with the next word in Arabic
            val join = joins.firstOrNull { article.isNotEmpty() && token.key.startsWith(it + article) }
            when {
                token.kind == TokenKind.SIGN || token.key in joins -> parts += mutableListOf<Token>()
                join != null -> parts += mutableListOf(token.withForms(listOf(token.key.removePrefix(join))))
                else -> parts.last() += token
            }
        }
        val found = parts.filter { it.isNotEmpty() }
        if (found.size > 1) return found
        // Two words of two characters each: 医疗健康
        val only = found.singleOrNull()?.takeIf { it.size == 2 * CHARACTERS_OF_WORD && it.all { token -> token.kind == TokenKind.CHARACTER } }
        return only?.chunked(CHARACTERS_OF_WORD).orEmpty()
    }

    private fun cut(name: String): List<Token> = tokenizer.cut(name)

    /** A name as it may stand in a question: without an emoji around it, with its article or without. */
    private fun spellings(name: List<Token>): List<String> {
        val words = name.dropWhile { it.kind == TokenKind.SIGN }.dropLastWhile { it.kind == TokenKind.SIGN }
        if (words.none { it.isWord } || words.sumOf { it.key.length } < 2) return emptyList()
        val text = words.joinToString(" ") { it.key }
        val hasArticle = article.isNotEmpty() && text.startsWith(article) && words[0].key.length > article.length + 1
        return if (hasArticle) listOf(text, text.removePrefix(article)) else listOf(text)
    }

    private fun Token.withForms(forms: List<String>) = Token(start, end, text, kind, isGlued, forms.distinct(), belongsToNext)

    private companion object {
        const val CHARACTERS_OF_WORD = 2
        const val MOST_FORMS = 64
    }
}
