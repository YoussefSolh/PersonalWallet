package com.youssefsolh.personalwallet.domain.util

import com.youssefsolh.personalwallet.domain.model.Category

/**
 * Categories with their subcategories. There is one level below, so every category is either a
 * main one or belongs to a main one. A subcategory whose parent is missing, or is itself a
 * subcategory, counts as a main one: nothing may disappear from a list or a report.
 */
class CategoryTree(categories: Collection<Category>) {

    private val byId = categories.associateBy { it.id }
    private val children: Map<String, List<Category>> = categories
        .mapNotNull { category -> parentIdOf(category)?.let { it to category } }
        .groupBy({ it.first }, { it.second })

    val mainCategories: List<Category> = categories.filter { parentIdOf(it) == null }

    fun childrenOf(id: String): List<Category> = children[id].orEmpty()

    /** The main category [id] belongs to: itself, or its parent. An id nobody knows stays as it is. */
    fun mainIdOf(id: String): String = byId[id]?.let(::parentIdOf) ?: id

    /** [id] and everything below it, for a budget or a search on a main category. */
    fun withChildren(id: String): Set<String> = buildSet {
        add(id)
        childrenOf(id).forEach { add(it.id) }
    }

    private fun parentIdOf(category: Category): String? {
        val parent = byId[category.parentId ?: return null] ?: return null
        return parent.id.takeIf { parent.id != category.id && parent.parentId == null && parent.type == category.type }
    }
}
