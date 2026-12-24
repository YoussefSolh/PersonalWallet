package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import org.junit.Test
import java.text.Collator
import java.util.Locale

class CategoryArrangementTest {

    private fun own(id: String, name: String, parent: String? = null) =
        Category(id = id, name = name, icon = "", color = "", type = TransactionType.EXPENSE, isCustom = true, parentId = parent)

    private val builtIn = DefaultCategories.getDefaultCategories().filter { it.type == TransactionType.EXPENSE }

    private fun arrange(
        categories: List<Category>,
        use: Map<String, Double> = emptyMap(),
        selectedId: String? = null,
        language: String = "en",
        nameOf: (Category) -> String = { it.name }
    ): CategoryArrangement {
        val collator = Collator.getInstance(Locale.forLanguageTag(language))
        return CategoryArrangement(categories, nameOf, { a, b -> collator.compare(a, b) }, use, selectedId)
    }

    private fun names(groups: List<CategoryGroup>) = groups.map { group ->
        group.main.name + group.children.joinToString("") { " > ${it.name}" }
    }

    @Test
    fun `categories are sorted by the rules of the language, with their subcategories below them`() {
        val arranged = arrange(
            listOf(own("z", "zoo"), own("e", "école"), own("f", "Fêtes"), own("a", "Achats"), own("c2", "vélo", "f"), own("c1", "été", "f")),
            language = "fr"
        )
        assertThat(names(arranged.byName)).containsExactly("Achats", "école", "Fêtes > été > vélo", "zoo").inOrder()
    }

    @Test
    fun `the name that counts is the one the reader sees`() {
        val categories = listOf(own("bills", "Bills"), own("books", "Books"), own("car", "Car maintenance"))
        val spanish = mapOf("bills" to "Facturas", "books" to "Libros", "car" to "Mantenimiento del vehículo")
        val arranged = arrange(categories.reversed(), language = "es", nameOf = { spanish.getValue(it.id) })
        assertThat(arranged.byName.map { it.main.id }).containsExactly("bills", "books", "car").inOrder()
        assertThat(arranged.find("vehi").map { it.main.id }).containsExactly("car")
        assertThat(arranged.find("maintenance")).isEmpty()
    }

    @Test
    fun `the most used ones come first, a main category together with what belongs to it`() {
        val categories = listOf(own("a", "Apples"), own("b", "Buses"), own("b1", "Night bus", "b"), own("b2", "Day bus", "b"), own("c", "Cars"))
        val arranged = arrange(categories, use = mapOf("a" to 2.0, "b" to 0.5, "b1" to 1.0, "b2" to 1.0))
        assertThat(names(arranged.mostUsed)).containsExactly("Buses > Day bus > Night bus", "Apples").inOrder()
        assertThat(names(arranged.others)).containsExactly("Cars")
    }

    @Test
    fun `few of the built-in categories show at first, and the rest can be opened`() {
        val arranged = arrange(builtIn + own("own", "Climbing") + own("leash", "Leash", "expense_pets"), use = mapOf("expense_taxes" to 1.0))

        assertThat(arranged.mostUsed.map { it.main.id }).containsExactly("expense_taxes")
        val first = arranged.others.map { it.main.id }
        // The common ones, the user's own, and a built-in one with something of the user's in it
        assertThat(first).containsAtLeast("expense_groceries", "expense_other", "own", "expense_pets")
        assertThat(first.count { it.startsWith("expense_") }).isEqualTo(17)
        assertThat(arranged.rare.map { it.main.id }).containsAtLeast("expense_laundry", "expense_furniture")
        assertThat(arranged.mostUsed.size + arranged.others.size + arranged.rare.size).isEqualTo(builtIn.size + 1)

        // The chosen one is never hidden
        assertThat(arrange(builtIn, selectedId = "expense_laundry").others.map { it.main.id }).contains("expense_laundry")
    }

    @Test
    fun `searching finds main categories with all, and subcategories with their main category`() {
        val categories = listOf(own("t", "Transport"), own("f", "Fuel", "t"), own("p", "Ferry", "t"), own("x", "Refuelling"), own("s", "Shopping"))
        val arranged = arrange(categories)
        assertThat(names(arranged.find("fuel"))).containsExactly("Transport > Fuel", "Refuelling").inOrder()
        assertThat(names(arranged.find("TRANS"))).containsExactly("Transport > Ferry > Fuel")
        assertThat(arranged.find("zzz")).isEmpty()
        assertThat(arranged.find(" ")).hasSize(3)
    }

    @Test
    fun `in the list of categories the user's own come first`() {
        val food = builtIn.first { it.id == "expense_food" }
        val pets = builtIn.first { it.id == "expense_pets" }
        val arranged = arrange(listOf(food, pets, own("own", "Travel club"), own("leash", "Leash", pets.id)))
        assertThat(arranged.ownFirst.map { it.main.id }).containsExactly("expense_pets", "own", "expense_food").inOrder()
    }
}
