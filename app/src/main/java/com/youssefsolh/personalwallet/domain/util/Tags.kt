package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.UsedTag
import java.text.Normalizer

/*
 * The rules for tags, wherever they come from: the form, a file or a backup. Two that differ only in
 * capitals or accents are the same one, as in the search, see forSearch.
 */

/** What tags are told apart by. */
fun String.tagKey(): String = forSearch()

/**
 * A tag the way it is stored: one line, without the signs that separate tags from each other, and not longer than
 * there is room for. Empty when nothing is left.
 */
fun String.tidyTag(): String {
    // The rest of a very long text makes no difference
    val composed = Normalizer.normalize(cutTo(MAX_LOOKED_AT), Normalizer.Form.NFC)
    val tidy = StringBuilder(composed.length)
    for (char in composed) {
        when {
            char in DIRECTION_MARKS -> Unit
            char.isWhitespace() || char.isISOControl() || char in TAG_SEPARATORS ->
                if (tidy.isNotEmpty() && tidy.last() != ' ') tidy.append(' ')
            // People write "#holiday", and lists show it that way
            char == '#' && tidy.isEmpty() -> Unit
            else -> tidy.append(char)
        }
    }
    val tag = tidy.toString().cutTo(Limits.TAG_LENGTH).trim()
    return if (tag.tagKey().isEmpty()) "" else tag
}

/** The tags of one transaction: each only once, and no more than there is room for. */
fun List<String>.tidyTags(): List<String> =
    if (isEmpty()) this else map { it.tidyTag() }.filter { it.isNotEmpty() }.distinctBy { it.tagKey() }.take(Limits.TAGS)

/** The tags in a text that someone typed or that a file has in one column: "holiday, Rome" are two. */
fun String.splitIntoTags(): List<String> = split(*TAG_SEPARATORS).tidyTags()

/** Whether a tag ends within this text. */
fun String.hasTagSeparator(): Boolean = any { it in TAG_SEPARATORS }

fun List<String>.hasTag(tag: String): Boolean = tag.tagKey().let { key -> any { it.tagKey() == key } }

/** Without [tag], however it is written. */
fun List<String>.withoutTag(tag: String): List<String> = tag.tagKey().let { key -> filter { it.tagKey() != key } }

/** With [newName] in the place of [tag]. When it is there already, the two become one. */
fun List<String>.withTagRenamed(tag: String, newName: String): List<String> {
    val key = tag.tagKey()
    return map { if (it.tagKey() == key) newName else it }.tidyTags()
}

/** Writes tags the way they were written before, and new ones the way they come first. */
class TagSpelling(known: Iterable<String> = emptyList()) {
    private val spellings = HashMap<String, String>()

    init {
        known.forEach { spellings.putIfAbsent(it.tagKey(), it) }
    }

    fun of(tags: List<String>): List<String> = tags.tidyTags().map { spellings.getOrPut(it.tagKey()) { it } }
}

/** How often each combination of tags is used. */
data class TagsInUse(val tags: List<String>, val uses: Int, val lastUse: Long)

/** The tags in these combinations, the one that was used last first. */
fun List<TagsInUse>.usedTags(): List<UsedTag> =
    flatMap { row -> row.tags.map { it to row } }
        .groupBy { (tag, _) -> tag.tagKey() }
        .values.map { alike ->
            val bySpelling = alike.groupBy({ it.first }, { it.second })
            UsedTag(
                // The one that most have. Data from elsewhere can hold several
                name = bySpelling.maxWith(compareBy({ (_, rows) -> rows.sumOf { it.uses } }, { (_, rows) -> rows.maxOf { it.lastUse } })).key,
                uses = alike.sumOf { it.second.uses },
                lastUse = alike.maxOf { it.second.lastUse },
                spellings = bySpelling.keys
            )
        }
        .sortedWith(compareByDescending<UsedTag> { it.lastUse }.thenByDescending { it.uses }.thenBy { it.name })

fun List<UsedTag>.tagNamed(tag: String): UsedTag? = tag.tagKey().let { key -> firstOrNull { it.name.tagKey() == key } }

/** The other tag that [tag] would become one with under the name [newName], or null when there is none. */
fun List<UsedTag>.joining(tag: String, newName: String): UsedTag? =
    if (newName.tagKey() == tag.tagKey()) null else tagNamed(newName)

/** A comma of each script, and what other programs put between tags. */
private val TAG_SEPARATORS = charArrayOf(',', '،', '，', '、', ';', '؛', '；', '|', '\n', '\r', '\t')

/** They cannot be seen, and would make two tags of one. */
private val DIRECTION_MARKS = setOf('\u200E', '\u200F', '\u061C', '\uFEFF') + ('\u202A'..'\u202E') + ('\u2066'..'\u2069')
private const val MAX_LOOKED_AT = 1_000
