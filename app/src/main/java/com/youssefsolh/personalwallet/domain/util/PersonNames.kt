package com.youssefsolh.personalwallet.domain.util

import java.text.Normalizer

/*
 * People are known to the app only by the names the user has typed. One name can be typed in more
 * than one way, and two people can have names that look alike.
 */

/**
 * What all ways to type one name have in common. Spaces, upper and lower case, and the way a letter
 * is stored make no difference: "Sam", " sam" and "Ｓａｍ" are one person, and so is "José" whether
 * its é is one character or two.
 *
 * Nothing else is guessed. "Anna" and "Anna K.", "José" and "Jose", or "Weiß" and "Weiss" can be two
 * people, and money put down to the wrong one does more harm than a second line in a list. Whoever
 * means one person can correct the name, which puts the two together.
 */
fun personKey(name: String): String {
    // Nobody sees them: marks for the direction of writing come along when a name is copied from a chat
    val visible = name.filterNot { it.category == CharCategory.FORMAT }
    val letters = Normalizer.normalize(visible, Normalizer.Form.NFKC)
    val withoutCase = buildString(letters.length) {
        var index = 0
        while (index < letters.length) {
            val letter = letters.codePointAt(index)
            // The rule of equals(ignoreCase = true). It is the same in every language: who is who must
            // not change with the language of the app
            appendCodePoint(Character.toLowerCase(Character.toUpperCase(letter)))
            index += Character.charCount(letter)
        }
    }
    return tidyName(withoutCase)
}

/** A name as it was typed, but without spaces around it or two of them in a row. */
fun tidyName(name: String): String =
    name.map { if (it.isWhitespace()) ' ' else it }.joinToString("")
        .split(' ').filter { it.isNotEmpty() }.joinToString(" ")

/**
 * Up to [count] of the [known] names for what someone is typing: first those that begin with it, then
 * those with a word that begins with it, then the others that contain it. As long as nothing is
 * [typed] it is the first ones, so [known] has the most likely names first.
 *
 * Here accents make no difference: the user sees the names and chooses one.
 */
fun suggestNames(known: List<String>, typed: String, count: Int = NAME_SUGGESTIONS): List<String> {
    // What is in the field already is no suggestion
    val others = known.filter { it != typed }
    val wanted = typed.forSearch()
    if (wanted.isEmpty()) return others.take(count)
    return others.map { it to it.forSearch() }
        .filter { (_, text) -> wanted in text }
        .sortedBy { (_, text) ->
            when {
                text.startsWith(wanted) -> 0
                " $wanted" in text -> 1
                else -> 2
            }
        }
        .take(count)
        .map { (name, _) -> name }
}

const val NAME_SUGGESTIONS = 4
