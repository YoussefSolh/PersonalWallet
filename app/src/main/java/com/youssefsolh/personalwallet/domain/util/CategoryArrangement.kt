package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories

/** A main category with its subcategories, in the order to show them. */
data class CategoryGroup(val main: Category, val children: List<Category> = emptyList()) {
    val all: List<Category> get() = listOf(main) + children
}

/**
 * Categories in an order in which people find them.
 *
 * [nameOf] gives the name the reader sees, which for a built-in category is not the stored one,
 * and [nameOrder] compares two names by the rules of the reader's language. [use] tells how much
 * each category is used, by its id.
 */
class CategoryArrangement(
    categories: List<Category>,
    private val nameOf: (Category) -> String,
    nameOrder: Comparator<String>,
    use: Map<String, Double> = emptyMap(),
    selectedId: String? = null
) {
    /** Every main category by name. Subcategories have the most used ones first. */
    val byName: List<CategoryGroup> = CategoryTree(categories).let { tree ->
        val order = Comparator<Category> { a, b -> nameOrder.compare(nameOf(a), nameOf(b)) }
        val mostUsedFirst = compareByDescending<Category> { use[it.id] ?: 0.0 }.then(order)
        tree.mainCategories.sortedWith(order).map { CategoryGroup(it, tree.childrenOf(it.id).sortedWith(mostUsedFirst)) }
    }

    /** The few that are used most, the most used one first. A main category counts together with what belongs to it. */
    val mostUsed: List<CategoryGroup> = byName
        .map { group -> group to group.all.sumOf { use[it.id] ?: 0.0 } }
        .filter { (_, used) -> used > 0 }
        .sortedByDescending { (_, used) -> used }
        .take(MOST_USED)
        .map { (group, _) -> group }

    /** By name: the user's own, the chosen one, whatever is in use, and the built-in ones that most people need. */
    val others: List<CategoryGroup>

    /** By name: the built-in ones that few people need. There are too many of them to show them right away. */
    val rare: List<CategoryGroup>

    init {
        val common = DefaultCategories.common.toSet()
        val (first, later) = (byName - mostUsed.toSet()).partition { group ->
            group.main.id in common || group.all.any { !it.isDefault || it.id in use || it.id == selectedId }
        }
        others = first
        rare = later
    }

    /** For looking after one's own categories: those that have something of the user's come first. */
    val ownFirst: List<CategoryGroup> = byName.sortedBy { group -> group.all.all { it.isDefault } }

    /**
     * What is found for [text]: a main category with everything below it when its own name fits,
     * otherwise with the subcategories whose names do.
     */
    fun find(text: String): List<CategoryGroup> {
        val wanted = text.forSearch()
        if (wanted.isEmpty()) return byName
        fun fits(category: Category) = nameOf(category).forSearch().contains(wanted)
        fun beginsWithIt(category: Category) = nameOf(category).forSearch().startsWith(wanted)
        return byName
            .mapNotNull { group ->
                if (fits(group.main)) return@mapNotNull group
                group.children.filter(::fits).takeIf { it.isNotEmpty() }?.let { group.copy(children = it) }
            }
            .sortedByDescending { group -> group.all.any(::beginsWithIt) }
    }

    private companion object {
        const val MOST_USED = 6
    }
}
