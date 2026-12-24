package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import org.junit.Test

class CategoryTreeTest {

    private fun category(id: String, parent: String? = null, type: TransactionType = TransactionType.EXPENSE) =
        Category(id = id, name = id, icon = "", color = "", type = type, parentId = parent)

    private val tree = CategoryTree(
        listOf(
            category("food"), category("fruit", "food"), category("coffee", "food"), category("rent"),
            category("lost", "gone"), category("below a child", "fruit"), category("itself", "itself"),
            category("salary", type = TransactionType.INCOME), category("other kind", "salary")
        )
    )

    @Test
    fun `subcategories are found under their main category`() {
        assertThat(tree.childrenOf("food").map { it.id }).containsExactly("fruit", "coffee").inOrder()
        assertThat(tree.childrenOf("rent")).isEmpty()
        assertThat(tree.mainIdOf("coffee")).isEqualTo("food")
        assertThat(tree.mainIdOf("food")).isEqualTo("food")
        assertThat(tree.mainIdOf("nobody knows it")).isEqualTo("nobody knows it")
        assertThat(tree.withChildren("food")).containsExactly("food", "fruit", "coffee")
        assertThat(tree.withChildren("coffee")).containsExactly("coffee")
    }

    @Test
    fun `nothing disappears when a parent does not fit`() {
        assertThat(tree.mainCategories.map { it.id })
            .containsExactly("food", "rent", "lost", "below a child", "itself", "salary", "other kind").inOrder()
        assertThat(tree.mainIdOf("below a child")).isEqualTo("below a child")
    }
}
