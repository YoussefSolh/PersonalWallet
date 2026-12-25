package com.youssefsolh.personalwallet.domain.sentence

import com.youssefsolh.personalwallet.domain.util.MoneyStyle
import com.youssefsolh.personalwallet.domain.util.forSearch

/** What a piece of a sentence is made of. Chinese is written without spaces, so there every character is a piece. */
internal enum class TokenKind { NUMBER, WORD, CHARACTER, SIGN }

/** One piece of a sentence: a word, a number or a sign. */
internal class Token(
    val start: Int,
    val end: Int,
    val text: String,
    val kind: TokenKind,
    /** No space between this one and the one before. */
    val isGlued: Boolean,
    /** What it is compared by: the word itself first, then without what the language writes in front of or behind it. */
    val forms: List<String>,
    /** Its last sign and the first one of the next belong to one word, as in Chinese, where nothing else shows it. */
    val belongsToNext: Boolean = false
) {
    val key: String get() = forms.first()
    val isNumber: Boolean get() = kind == TokenKind.NUMBER
    /** A short code in capitals, such as that of an airline. Its number is a name. */
    fun isCode(): Boolean = kind == TokenKind.WORD && text.length in 1..3 && text.all { it in 'A'..'Z' }
    val isWord: Boolean get() = kind == TokenKind.WORD || kind == TokenKind.CHARACTER
}

/** Cuts texts into [Token]s. [prefixes] and [suffixes] are what the language writes together with a word. */
internal class Tokenizer(
    private val prefixes: List<String> = emptyList(),
    private val suffixes: List<String> = emptyList(),
    /** Words of several characters that must not be taken apart. */
    private val wholeWords: List<String> = emptyList()
) {

    fun cut(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var place = 0
        var isGlued = false
        while (place < text.length) {
            val char = text[place]
            if (char.isSpace()) {
                place++
                isGlued = false
                continue
            }
            // "3 ,50" and ",99"
            if (char in ",." && text.getOrNull(place + 1)?.isDigit() == true && !isGlued(tokens, isGlued)) {
                val last = tokens.lastOrNull()
                val end = numberEnd(text, place + 1)
                val piece = text.substring(place, end)
                val joins = last != null && last.isNumber && last.text.all { it.isDigit() } && piece.count { it == char } == 1
                val number = if (joins) tokens.removeAt(tokens.lastIndex).text + piece else piece
                tokens += Token(if (joins) last!!.start else place, end, number, TokenKind.NUMBER, if (joins) last!!.isGlued else isGlued, listOf(number.toKey()))
                place = end
                isGlued = true
                continue
            }
            val (end, kind) = when {
                char.isDigit() -> numberEnd(text, place) to TokenKind.NUMBER
                char.isIdeograph() -> place + 1 to TokenKind.CHARACTER
                char.isLetter() -> wordEnd(text, place) to TokenKind.WORD
                char.isHighSurrogate() && place + 1 < text.length -> place + 2 to TokenKind.SIGN
                else -> place + 1 to TokenKind.SIGN
            }
            val piece = text.substring(place, end)
            val isInWord = kind == TokenKind.CHARACTER && wholeWords.any { word ->
                (0 until word.length - 1).any { text.startsWith(word, place - it) }
            }
            tokens += Token(
                place, end, piece, kind, isGlued && tokens.isNotEmpty(), if (kind == TokenKind.WORD) formsOf(piece.toKey()) else listOf(piece.toKey()), isInWord
            )
            place = end
            isGlued = true
        }
        return tokens
    }

    /** Whether a separator stands right behind a word or a number, where it is only a comma. */
    private fun isGlued(tokens: List<Token>, isGlued: Boolean) = isGlued && tokens.lastOrNull()?.let { it.kind != TokenKind.SIGN || it.text in "'\"" } == true

    private fun numberEnd(text: String, start: Int): Int {
        var end = start
        while (end < text.length) {
            val next = text.getOrNull(end + 1)
            end = when {
                text[end].isDigit() -> end + 1
                next == null || !next.isDigit() -> return end
                // In Chinese it is the comma of the sentence, except before thousands
                text[end] == WIDE_COMMA && !threeDigitsAt(text, end + 1) -> return end
                text[end] in SEPARATORS -> end + 1
                text[end] in HARD_SPACES && threeDigitsAt(text, end + 1) -> end + 1
                else -> return end
            }
        }
        return end
    }

    private fun wordEnd(text: String, start: Int): Int {
        var end = start + 1
        while (end < text.length) {
            val isInside = text[end] in APOSTROPHES && text.getOrNull(end + 1)?.isLetter() == true
            if (!(text[end].isPartOfWord() || isInside)) break
            end++
        }
        return end
    }

    private fun formsOf(key: String): List<String> {
        if (prefixes.isEmpty() && suffixes.isEmpty()) return listOf(key)
        val fronts = listOf(key) + prefixes.filter { key.startsWith(it) && key.length - it.length >= SHORTEST }.map(key::removePrefix)
        return (fronts + fronts.flatMap { front ->
            suffixes.filter { front.endsWith(it) && front.length - it.length >= SHORTEST }.map(front::removeSuffix)
        }).distinct()
    }

    companion object {
        /** The least that has to be left of a word without its prefix. */
        private const val SHORTEST = 2
        private const val SEPARATORS = ".,'\u2019\u066B\u066C\u060C\uFF0C\uFF0E"
        private const val WIDE_COMMA = '\uFF0C'
        private const val HARD_SPACES = "\u00A0\u202F\u2009"
        private const val APOSTROPHES = "'\u2019\u02BC\u02BB"

        /** Hindi and Bengali signs that many people leave out, or write as another one. */
        private const val DOT_BELOW_HINDI = '\u093C'
        private const val DOT_BELOW_BENGALI = '\u09BC'

        fun String.toKey(): String {
            val key = forSearch()
            if (key.all { it.code < 128 }) return key
            return buildString(key.length) {
                for (char in key) {
                    when (char) {
                        DOT_BELOW_HINDI, DOT_BELOW_BENGALI, '\u200C', '\u200D' -> Unit
                        '\u0901' -> append('\u0902')
                        '\u2019', '\u02BC', '\u02BB' -> append('\'')
                        else -> append(char)
                    }
                }
            }
        }

        fun threeDigitsAt(text: String, start: Int): Boolean =
            (start until start + 3).all { text.getOrNull(it)?.isDigit() == true } && text.getOrNull(start + 3)?.isDigit() != true

        private fun Char.isSpace() = isWhitespace() || this in HARD_SPACES || MoneyStyle.isInvisible(this) && this != '\u200C' && this != '\u200D'

        fun Char.isIdeograph() = this in '\u3400'..'\u9FFF' || this in '\uF900'..'\uFAFF'

        private fun Char.isPartOfWord(): Boolean = (isLetter() && !isIdeograph()) ||
            category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK || this == '\u200C' || this == '\u200D'
    }
}

/** Words and groups of words that stand for something, to be found in a sentence. */
internal class Phrases<T>(entries: List<Pair<String, T>>, tokenizer: Tokenizer = Tokenizer()) {

    class Found<T>(val value: T, val length: Int)

    private class Entry<T>(val keys: List<String>, val value: T)

    /** The longest first, so that "day before yesterday" is not read as "yesterday". */
    private val byFirst: Map<String, List<Entry<T>>> = entries
        .map { (words, value) -> Entry(tokenizer.cut(words).map { it.key }, value) }
        .filter { it.keys.isNotEmpty() }
        .groupBy { it.keys.first() }
        .mapValues { (_, alike) -> alike.sortedByDescending { it.keys.size } }

    private val longest = byFirst.values.maxOfOrNull { it.first().keys.size } ?: 0

    /** The longest one that begins at [place], and that [accepts] says yes to: it gets the value and the number of tokens. */
    fun at(tokens: List<Token>, place: Int, accepts: (T, Int) -> Boolean = { _, _ -> true }): Found<T>? {
        val first = tokens.getOrNull(place) ?: return null
        return first.forms.firstNotNullOfOrNull { form ->
            byFirst[form]?.firstOrNull { it.fits(tokens, place) && accepts(it.value, it.keys.size) }
        }?.let { Found(it.value, it.keys.size) }
    }

    /** The longest one that ends right before [place]. */
    fun before(tokens: List<Token>, place: Int): Found<T>? = (minOf(longest, place) downTo 1).firstNotNullOfOrNull { length ->
        at(tokens, place - length) { _, found -> found == length }
    }

    /** The number of tokens of the longest one. */
    val mostTokens: Int get() = longest

    private fun Entry<T>.fits(tokens: List<Token>, place: Int): Boolean =
        place + keys.size <= tokens.size && !tokens[place + keys.size - 1].belongsToNext && tokens.getOrNull(place - 1)?.belongsToNext != true && keys.indices.drop(1).all { keys[it] in tokens[place + it].forms }

    /** Those with a value that [isWanted]. */
    fun only(isWanted: (T) -> Boolean): Phrases<T> =
        Phrases(byFirst.values.flatten().filter { isWanted(it.value) }.map { it.keys.joinToString(" ") to it.value })

    companion object {
        /** From words with commas between them: "today, this morning". */
        fun of(words: String): Phrases<Unit> = Phrases(words.pieces().map { it to Unit })

        /** From several such lists, each with its number: the first is 0. */
        fun numbered(lists: List<String>, first: Int = 0): Phrases<Int> =
            Phrases(lists.flatMapIndexed { place, words -> words.pieces().map { it to place + first } })

        fun String.pieces(): List<String> = split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }
}
