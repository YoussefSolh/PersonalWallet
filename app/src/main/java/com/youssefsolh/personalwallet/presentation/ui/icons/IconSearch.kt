package com.youssefsolh.personalwallet.presentation.ui.icons

import androidx.annotation.StringRes
import com.youssefsolh.personalwallet.domain.util.Emoji
import com.youssefsolh.personalwallet.domain.util.forSearch

object IconSearch {

    /**
     * The icons for what was typed, in their groups. One is found by its own name in the user's
     * language, by that of its group, and by the emoji it stands for. Without a text all are there.
     */
    fun find(query: String, name: (Int) -> String): List<Pair<IconGroup, List<CategoryIcon>>> {
        val wanted = query.forSearch()
        fun fits(@StringRes text: Int) = name(text).forSearch().contains(wanted)
        val sameEmoji = CategoryIcon.of(query.trim())
        return IconGroup.entries.mapNotNull { group ->
            val all = CategoryIcon.entries.filter { it.group == group }
            val icons = if (wanted.isEmpty() || fits(group.nameRes)) all else all.filter { it == sameEmoji || fits(it.nameRes) }
            icons.takeIf { it.isNotEmpty() }?.let { group to it }
        }
    }

    /** The last emoji in a field, whole, or null. What was typed before it is what the field held already. */
    fun emojiIn(text: String): String? = Emoji.allIn(text).lastOrNull()
}
