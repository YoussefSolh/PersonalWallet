package com.youssefsolh.personalwallet.domain.util

/**
 * What happens in a field for a number while someone types.
 *
 * The field keeps a plain text: the digits 0 to 9, at most one "." in front of the decimals, and
 * a "-" in front of a negative number. [MoneyStyle.show] makes of it what is seen. So the text
 * means the same in every language, and nobody has to type thousands separators, because they
 * appear by themselves. Whoever types them all the same, those of any country, gets what they mean.
 */
class AmountInput(
    /** How many the currency has; null for a number with as many as it needs, such as an exchange rate. */
    private val decimals: Int?,
    private val style: MoneyStyle,
    private val allowNegative: Boolean = false
) {
    data class State(
        /** The plain text, or what was pasted when no number could be found in it. */
        val text: String,
        val cursor: Int = text.length,
        /** The separator that was typed for the "." in [text]. Null when the text came with it. */
        internal val separator: Char? = null,
        /** The separator that turned out to stand for thousands with whoever is typing. */
        internal val thousands: Char? = null
    )

    /**
     * The field after a change. [text] is what it would hold then, with the cursor behind what
     * was typed or pasted, or where something was deleted.
     */
    fun change(before: State, text: String, cursor: Int): State {
        val after = text.substring(cursor)
        if (!MoneyParser.isPlain(before.text) || !before.text.endsWith(after)) return replaceWith(text)

        val front = before.text.dropLast(after.length).commonPrefixWith(text.substring(0, cursor))
        val typed = text.substring(front.length, cursor)
            .filterNot(MoneyStyle::isInvisible).map(MoneyParser::normalize).joinToString("")
        // Without what was selected and is replaced
        val rest = State(front + after, front.length, before.separator, before.thousands).tidied()
        val unchanged = before.copy(cursor = front.length)
        return when {
            typed.isEmpty() -> rest
            typed.all { it.isDigit() } -> withDigits(rest, typed)
            typed.length > 1 -> withPasted(rest, typed) ?: unchanged
            typed == "-" -> withMinus(rest)
            typed.single() in MoneyParser.DECIMAL_SEPARATORS -> withSeparator(rest, typed.single())
            // They appear by themselves
            typed.single() in MoneyParser.THOUSANDS_SEPARATORS -> rest
            else -> unchanged
        }
    }

    private fun withDigits(state: State, digits: String): State {
        val front = state.text.take(state.cursor) + digits
        val after = state.text.drop(state.cursor)
        val typed = state.copy(text = front + after, cursor = front.length)
        val isThird = after.isEmpty() && typed.decimalCount == 3 && state.decimalCount < 3
        return if (isThird && standsForThousands(typed)) typed.withoutSeparator() else typed
    }

    /**
     * Whether three digits behind the separator make it one for thousands. That is so when the
     * currency has fewer decimals, or when the user's language, or the user a moment ago, writes
     * thousands with it.
     */
    private fun standsForThousands(state: State): Boolean {
        val whole = state.text.removePrefix("-").substringBefore('.')
        return when {
            state.separator == null || state.separator == MoneyParser.ARABIC_DECIMAL_SEPARATOR -> false
            whole.isEmpty() || whole.startsWith('0') -> false
            state.separator == state.thousands || state.separator == style.groupingSeparator -> true
            else -> decimals != null && decimals < MoneyParser.MANY_DECIMALS && whole.length <= 3
        }
    }

    private fun withSeparator(state: State, separator: Char): State {
        val front = state.text.take(state.cursor)
        val after = state.text.drop(state.cursor)
        return when {
            // Typed in front of the one that is there: step over it
            after.startsWith('.') -> state.copy(cursor = state.cursor + 1)

            '.' in state.text -> {
                // Another one behind it tells that the first was for thousands: "1.500,25", "1,50,000"
                val again = separator == state.separator && separator == style.groupingSeparator
                val isSecond = after.isEmpty() && state.separator != null &&
                    (state.decimalCount == 3 || state.decimalCount == 2 && again)
                if (isSecond) withSeparator(state.withoutSeparator(), separator) else state
            }

            // In the middle of a number the thousands are separated already
            after.isNotEmpty() && after.length % 3 == 0 &&
                (separator == style.groupingSeparator || separator == state.thousands) -> state

            else -> State("$front.$after", state.cursor + 1, separator, state.thousands)
        }
    }

    private fun withMinus(state: State): State =
        if (allowNegative && !state.text.startsWith('-')) state.copy(text = "-" + state.text, cursor = state.cursor + 1) else state

    /** Null when the text does not fit there. */
    private fun withPasted(state: State, pasted: String): State? {
        if (state.text.isEmpty()) return replaceWith(pasted)
        val number = MoneyParser.toPlain(pasted, decimals, style)?.removePrefix("-") ?: return null
        val after = state.text.drop(state.cursor)
        if ('.' in number && ('.' in state.text || after.isNotEmpty())) return null
        val front = state.text.take(state.cursor) + number
        return state.copy(text = front + after, cursor = front.length)
    }

    /** A text without a number stays as it is, so that the user sees what the message is about. */
    private fun replaceWith(text: String): State {
        val number = MoneyParser.toPlain(text, decimals, style) ?: return State(text)
        return State(if (allowNegative) number else number.removePrefix("-"))
    }

    private val State.decimalCount: Int get() = if ('.' in text) text.length - text.indexOf('.') - 1 else 0

    private fun State.withoutSeparator() = State(text.replace(".", ""), cursor - 1, thousands = separator)

    /** Forgets how a separator was typed that is no longer there. */
    private fun State.tidied() = when {
        text.isEmpty() -> State("")
        '.' !in text -> copy(separator = null)
        else -> this
    }
}
