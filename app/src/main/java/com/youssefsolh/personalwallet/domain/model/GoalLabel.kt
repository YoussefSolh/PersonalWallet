package com.youssefsolh.personalwallet.domain.model

import com.youssefsolh.personalwallet.domain.util.Emoji

/**
 * A goal's symbol and its name. Together they are the name of the goal's wallet, "🏖️ Holiday", so
 * the symbol shows wherever that name does and tells a goal from an everyday wallet.
 */
data class GoalLabel(val symbol: String, val name: String) {

    /** The name for the wallet. */
    val text: String get() = "$symbol $name"

    companion object {
        const val DEFAULT_SYMBOL = "🎯"

        /** Enough for a name that still fits into a list. */
        const val MAX_NAME_LENGTH = 60

        /** A name that does not start with a symbol, from data made elsewhere, gets the usual one. */
        fun of(text: String): GoalLabel {
            val symbol = text.substringBefore(' ')
            val name = text.substring(symbol.length).trim()
            return if (name.isNotEmpty() && Emoji.isEmoji(symbol)) GoalLabel(symbol, name) else GoalLabel(DEFAULT_SYMBOL, text)
        }
    }
}
