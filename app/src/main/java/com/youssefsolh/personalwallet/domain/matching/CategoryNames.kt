package com.youssefsolh.personalwallet.domain.matching

import com.youssefsolh.personalwallet.domain.importing.CategoryAliases
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType

/** What a category is called here, in the other languages of the app, and by other people. */
internal class CategoryNames(categories: List<Category>, private val builtIn: Map<String, Set<String>>) {
    private val names = categories.associate { it.id to it.name }

    /** Empty for one that stands for anything, because its name says nothing about a payment. */
    operator fun invoke(categoryId: String): List<String> =
        if (categoryId in SAYING_NOTHING) emptyList() else (listOfNotNull(names[categoryId]) + builtIn[categoryId].orEmpty() + CategoryAliases.byId[categoryId].orEmpty()).distinct()

    private companion object {
        val SAYING_NOTHING = SystemCategories.ids + listOf(TransactionType.INCOME, TransactionType.EXPENSE).map { DefaultCategories.otherFor(it) }
    }
}
