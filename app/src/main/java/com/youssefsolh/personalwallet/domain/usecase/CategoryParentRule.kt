package com.youssefsolh.personalwallet.domain.usecase

import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.repository.CategoryRepository
import kotlinx.coroutines.flow.first

/** The categories that can have a subcategory: main ones, except [ownId], the category to put below one of them. */
fun List<Category>.possibleParents(ownId: String?): List<Category> =
    filter { it.parentId == null && it.id != ownId && it.id !in SystemCategories.ids }

/**
 * There is one level of subcategories. So a category can only belong to a main category of its
 * own type, and not at all while others belong to it.
 */
internal suspend fun CategoryRepository.requireParentFits(category: Category) {
    val parentId = category.parentId ?: return
    val sameType = getCategoriesByType(category.type).first()
    val fits = sameType.possibleParents(category.id).any { it.id == parentId } &&
        sameType.none { it.parentId == category.id }
    if (!fits) throw DomainException(DomainError.CATEGORY_PARENT_NOT_POSSIBLE, "$parentId can't be its main category")
}
