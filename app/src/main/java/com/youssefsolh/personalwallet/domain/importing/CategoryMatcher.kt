package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType

/**
 * Finds the category of this app that a category in a file is meant to be. With [isExact] the file is
 * from this app, so a category means just what it is called: "Rent" is one of the user's own and not
 * the built-in "Rent/mortgage".
 */
internal class CategoryMatcher(
    categories: List<Category>,
    private val builtInNames: Map<String, Set<String>>,
    private val isExact: Boolean = false
) {

    /** What the user can choose from, by id. */
    val categories: Map<String, Category> =
        categories.filter { !it.isDeleted && it.id !in SystemCategories.ids }.associateBy { it.id }

    private val own = this.categories.values.filterNot { it.isDefault }.groupBy { it.type to it.name.foldName() }
    private val builtIn: Map<Pair<TransactionType, String>, Category> = buildMap {
        val known = this@CategoryMatcher.categories.values.filter { it.isDefault }
        for (category in known) {
            (builtInNames[category.id].orEmpty() + category.name).forEach { putIfAbsent(category.type to it.foldName(), category) }
        }
        // After all real names, so that no other name can take the place of one
        if (!isExact) for (category in known) CategoryAliases.byId[category.id]?.forEach { putIfAbsent(category.type to it, category) }
    }

    /** The user's own categories come first: they may have one with the name of a built-in one. */
    fun find(category: FileCategory, type: TransactionType): Category? {
        val name = category.name.foldName()
        val parent = category.parent?.foldName()
        own[type to name]?.let { sameName ->
            val match = sameName.firstOrNull { isBelow(it, parent) } ?: sameName.firstOrNull { !isExact && it.parentId == null }
            if (match != null) return match
        }
        // No built-in category is below another one
        if (isExact) return if (parent == null) builtIn[type to name] else null
        if (saysNothing(category)) return null
        val known = builtIn[type to name] ?: return null
        // "Food > Eating": the same thing twice for this app, but not for whoever set it up
        val isSameAsParent = parent != null && builtIn[type to parent]?.id == known.id
        return known.takeUnless { isSameAsParent }
    }

    /** Whether the category is below the one called [parent], or below none when that is null. */
    private fun isBelow(category: Category, parent: String?): Boolean {
        val above = category.parentId?.let { categories[it] } ?: return parent == null
        return parent != null && (builtInNames[above.id].orEmpty() + above.name).any { it.foldName() == parent }
    }

    /** Whether it only says that an entry fits nowhere else: "Food > Other". */
    fun saysNothing(category: FileCategory): Boolean = category.parent != null && category.name.fold() in CategoryAliases.catchAll

    companion object {
        /** A name may be nothing but an emoji, of which folding leaves nothing. */
        fun String.foldName(): String = fold().ifEmpty { trim() }
    }
}

/** A name with an emoji at one of its ends, taken apart: "🍜 Food" is "Food" with the icon "🍜". */
internal class NameWithIcon(val name: String, val icon: String?) {
    companion object {
        fun of(text: String): NameWithIcon {
            val start = emojiLength(text, 0)
            if (start > 0) return NameWithIcon(text.substring(start).trim().ifEmpty { text }, text.substring(0, start))
            val space = text.lastIndexOf(' ')
            if (space > 0 && emojiLength(text, space + 1) == text.length - space - 1) {
                return NameWithIcon(text.substring(0, space).trim(), text.substring(space + 1))
            }
            return NameWithIcon(text, null)
        }

        /** How many characters the emoji at [start] takes, with everything that belongs to it, or 0 when there is none. */
        private fun emojiLength(text: String, start: Int): Int {
            if (start >= text.length || !isEmoji(text.codePointAt(start))) return 0
            val isFlag = text.codePointAt(start) in FLAG_LETTERS
            var end = start + Character.charCount(text.codePointAt(start))
            while (end < text.length) {
                val next = text.codePointAt(end)
                end += when {
                    next == VARIATION || next in SKIN_TONES -> Character.charCount(next)
                    next == JOINER && end + 1 < text.length -> 1 + Character.charCount(text.codePointAt(end + 1))
                    isFlag && next in FLAG_LETTERS && end - start == 2 -> 2
                    else -> break
                }
            }
            return end - start
        }

        private fun isEmoji(code: Int) = code in 0x1F000..0x1FAFF || code in 0x2600..0x27BF || code in 0x2B00..0x2BFF || code in 0x2300..0x23FF

        private const val VARIATION = 0xFE0F
        private const val JOINER = 0x200D
        private val SKIN_TONES = 0x1F3FB..0x1F3FF
        private val FLAG_LETTERS = 0x1F1E6..0x1F1FF
    }
}
