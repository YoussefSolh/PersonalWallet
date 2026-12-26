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

/**
 * Everything the user has given a name to. It is found by the whole name, by a part that no other has, in another form
 * of its words, and with other small words between them.
 */
internal class ThingFinder(private val vocabulary: QuestionVocabulary, private val context: QuestionContext) {

    class Found(val things: Set<Thing>, val length: Int, val isExact: Boolean, val isWhole: Boolean = true)

    /** The words of a name that say something, each in all its forms. */
    private class LooseName(val words: List<Set<String>>, val thing: Thing)

    private val tokenizer = vocabulary.tokenizer
    private val article = with(Tokenizer) { vocabulary.sentences.words.article.toKey() }
    private val joins = with(Tokenizer) { vocabulary.sentences.words.nameJoins.pieces().map { it.toKey() } }

    private val whole: List<Pair<String, Thing>> = context.run {
        wallets.map { it.name to Thing.Wallet(it.id) } + cards.map { it.name to Thing.Card(it.id) } +
            categories.map { it.name to Thing.Category(it.id, it.type) } + tags.map { it to Thing.Tag(it) } + people.map { it to Thing.Person(it) }
    }
    private val wholeKeys: List<Pair<String, Thing>> = whole.flatMap { (name, thing) -> spellings(cut(name)).map { it to thing } }

    private val names: List<Pair<String, Thing>> = wholeKeys + partsOfCategories(context.categories) + partsOfWallets() + tagsWithoutYear() + otherNames() + onlyOfKind(context)

    private val exact = grouped(names)
    private val stems = grouped(names.flatMap { (name, thing) -> formsOf(name).map { it to thing } })
    private val loose: List<LooseName> = whole.mapNotNull { (name, thing) ->
        val words = cut(name).filter { it.kind != TokenKind.SIGN }.filterNot(::isSmall)
        // With one word left there are no words between which anything could stand
        if (words.size < 2) null else LooseName(words.map { token -> token.forms.flatMap(vocabulary::stemsOf).toSet() }, thing)
    }

    /** All words that names are made of, for correcting typing errors. */
    val words: Set<String> = whole.flatMap { (name, _) -> cut(name) }.filter { it.isWord }.map { it.key }.toSet()

    fun at(tokens: List<Token>, place: Int): Found? {
        val found = exact.at(tokens, place)
        // As it is written, and not only without what the language has put in front of it or behind it
        val isWritten = found != null && exact.at(tokens.subList(place, place + found.length).map { it.withForms(listOf(it.key)) }, 0)?.length == found.length
        val other = stems.at(tokens.drop(place).take(stems.mostTokens).map { token -> token.withForms(token.forms.flatMap(vocabulary::stemsOf)) }, 0)
        return listOfNotNull(
            found?.let { Found(it.value, it.length, isWritten) }, other?.let { Found(it.value, it.length, isExact = false) }, looseAt(tokens, place)
        ).maxByOrNull { it.length * 2 + if (it.isExact) 1 else 0 }
    }

    /** "Reforma da cozinha" for "Reforma cozinha", and the other way round. */
    private fun looseAt(tokens: List<Token>, place: Int): Found? {
        val matches = loose.mapNotNull { name -> lengthOf(name, tokens, place)?.let { name.thing to it } }
        val longest = matches.maxOfOrNull { it.second } ?: return null
        return Found(matches.filter { it.second == longest }.map { it.first }.toSet(), longest, isExact = false)
    }

    private fun lengthOf(name: LooseName, tokens: List<Token>, place: Int): Int? {
        var at = place
        name.words.forEachIndexed { index, forms ->
            var skipped = 0
            while (true) {
                val token = tokens.getOrNull(at) ?: return null
                if (token.forms.flatMap(vocabulary::stemsOf).any { it in forms }) break
                if (index == 0 || skipped == MOST_BETWEEN || !isSmall(token)) return null
                skipped++
                at++
            }
            at++
        }
        return at - place
    }

    /** Of, the, my. */
    private fun isSmall(token: Token): Boolean = vocabulary.cues.at(listOf(token), 0)?.value?.any { it == Cue.FILLER || it == Cue.AND } == true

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

    /**
     * People shorten the names of their wallets and cards: "Belfius" for "Compte à vue Belfius", and "current account" when
     * there is only one. A word for any card or any account says nothing by itself.
     */
    private fun partsOfWallets(): List<Pair<String, Thing>> {
        val taken = wholeKeys.map { it.first }.toSet()
        val owners = whole.filter { (_, thing) -> thing is Thing.Wallet || thing is Thing.Card }
        return owners.flatMap { (name, thing) ->
            val words = cut(name).filter { it.kind != TokenKind.SIGN }
            val parts = words.indices.flatMap { from -> (from + 1..words.size).map { to -> words.subList(from, to) } }.filter { it.size < words.size }
            parts.filterNot { part -> saysNothing(part) }.flatMap(::spellings).distinct().map { it to thing }
        }.groupBy { it.first }.values.mapNotNull { it.singleOrNull() }.filter { (part, _) -> part !in taken }
    }

    /** "Eat out" for "Eating out" */
    private fun otherNames(): List<Pair<String, Thing>> {
        val taken = wholeKeys.map { it.first }.toSet()
        val categories = whole.filter { it.second is Thing.Category }
        val named = categories.flatMap { (name, thing) -> (listOf(cut(name)) + partsOf(cut(name))).flatMap(::spellings).distinct().map { it to thing } }
        return vocabulary.words.otherNames.pieces().flatMap { pair ->
            val (other, name) = pair.split('=').map { spellings(cut(it.trim())).first() }
            if (other in taken) emptyList() else named.filter { it.first == name }.map { other to it.second }
        }
    }

    /** "Rome" for "Rome 2026" */
    private fun tagsWithoutYear(): List<Pair<String, Thing>> {
        val taken = wholeKeys.map { it.first }.toSet()
        return whole.filter { it.second is Thing.Tag }.flatMap { (name, thing) ->
            val words = cut(name)
            val rest = words.filterNot { it.isNumber && it.text.length == 4 }
            if (rest.size == words.size || saysNothing(rest)) emptyList() else spellings(rest).map { it to thing }
        }.groupBy { it.first }.values.mapNotNull { it.singleOrNull() }.filter { it.first !in taken }
    }

    /** Whether the language has another meaning for all of it, or it begins or ends with a small word. */
    private fun saysNothing(part: List<Token>): Boolean {
        if (part.isEmpty()) return true
        val isShort = part.all { it.kind == TokenKind.WORD } && part.sumOf { it.key.length } < SHORTEST_PART || part.all { it.kind == TokenKind.CHARACTER } && part.size < CHARACTERS_OF_WORD
        val sentences = vocabulary.sentences
        val isKnown = listOf(vocabulary.cues, vocabulary.beforeWallet, vocabulary.afterWallet, vocabulary.units, sentences.months, sentences.numbers, vocabulary.currencies, vocabulary.periods)
            .any { it.at(part, 0)?.length == part.size }
        if (part.size > 1 && sentences.walletKinds.at(part, 0)?.length == part.size) return false
        // "Current" says something in "current account"
        return isShort || isKnown || isSmall(part.first()) && part.first().key.length < SHORTEST_SAYING || isSmall(part.last())
    }

    /** "Food" and "dining", from "Food & dining". One that several categories share says nothing. */
    private fun partsOfCategories(categories: List<NamedCategory>): List<Pair<String, Thing>> {
        val taken = wholeKeys.map { it.first }.toSet()
        return categories.flatMap { category -> (partsOf(cut(category.name)) + heads(category)).flatMap(::spellings).distinct().map { it to category } }
            .groupBy { (part, category) -> part to category.type }.values
            .mapNotNull { it.singleOrNull() }
            // "En" of "en-cas" is a small word like any other
            .filter { (part, _) -> part !in taken && !isSmallWord(part) }
            .map { (part, category) -> part to Thing.Category(category.id, category.type) }
    }

    /** "Insurance" for "Car insurance" */
    private fun heads(category: NamedCategory): List<List<Token>> {
        val name = cut(category.name)
        return partsOf(name).ifEmpty { listOf(name.filter { it.kind != TokenKind.SIGN }) }.filter { it.size > 1 && it.all { token -> token.kind == TokenKind.WORD } }
            .map { part -> listOf(if (vocabulary.words.headIsLast) part.last() else part.first()) }
            .filter { it[0].key.length >= SHORTEST_HEAD && !saysNothing(it) }
    }

    private fun isSmallWord(part: String): Boolean =
        vocabulary.cues.at(cut(part), 0)?.let { it.length == cut(part).size && (Cue.FILLER in it.value || Cue.AND in it.value) } == true

    private fun partsOf(name: List<Token>): List<List<Token>> {
        val parts = mutableListOf(mutableListOf<Token>())
        name.forEachIndexed { index, token ->
            // "And" is written together with the next word in Arabic, which may have an article or not
            val join = joins.firstOrNull { join ->
                article.isNotEmpty() && token.key.startsWith(join) && (token.key.startsWith(join + article) || index > 0 && token.key.length - join.length >= SHORTEST_JOINED)
            }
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
        const val SHORTEST_PART = 3
        const val SHORTEST_JOINED = 2
        const val SHORTEST_HEAD = 4
        const val SHORTEST_SAYING = 5

        /** Small words between two words of a name. */
        const val MOST_BETWEEN = 2
    }
}
