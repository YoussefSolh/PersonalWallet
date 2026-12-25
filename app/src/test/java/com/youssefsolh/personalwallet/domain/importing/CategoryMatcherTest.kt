package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import org.junit.Test

class CategoryMatcherTest {

    private val builtIn = DefaultCategories.getDefaultCategories() + SystemCategories.all()

    private fun own(id: String, name: String, parentId: String? = null, type: TransactionType = EXPENSE, isDeleted: Boolean = false) =
        Category(id = id, name = name, icon = "x", color = "#000000", type = type, isCustom = true, parentId = parentId, isDeleted = isDeleted)

    private fun matcher(vararg own: Category) = CategoryMatcher(builtIn + own, ImportSamples.builtInNames)

    private fun CategoryMatcher.id(name: String, parent: String? = null, type: TransactionType = EXPENSE): String? =
        find(FileCategory(name, parent), type)?.id

    @Test
    fun `built-in categories are found by their names in every language`() {
        val matcher = matcher()
        for (category in DefaultCategories.getDefaultCategories()) {
            val names = ImportSamples.builtInNames.getValue(category.id)
            assertThat(names.size).isAtLeast(3)
            for (name in names) {
                assertThat(name to matcher.id(name, type = category.type)).isEqualTo(name to category.id)
                assertThat(name to matcher.id(name.uppercase(), type = category.type)).isEqualTo(name to category.id)
            }
        }
    }

    @Test
    fun `no name stands for two categories`() {
        for (type in listOf(INCOME, EXPENSE)) {
            val ids = DefaultCategories.getDefaultCategories().filter { it.type == type }.map { it.id }
            val names = ids.flatMap { id -> ImportSamples.builtInNames.getValue(id).map { it.fold() }.distinct().map { it to id } }
            val aliases = ids.flatMap { id -> CategoryAliases.byId[id].orEmpty().map { it to id } }
            val clashes = (names + aliases).groupBy({ it.first }, { it.second }).filterValues { it.toSet().size > 1 }
            assertThat(clashes).isEmpty()
        }
        assertThat(CategoryAliases.byId.keys).containsExactlyElementsIn(DefaultCategories.getDefaultCategories().map { it.id })
    }

    @Test
    fun `common names of other apps`() {
        val matcher = matcher()
        assertThat(matcher.id("Food & Beverage")).isEqualTo("expense_food")
        assertThat(matcher.id("Bills & Utilities")).isEqualTo("expense_bills")
        assertThat(matcher.id("Apparel")).isEqualTo("expense_clothing")
        assertThat(matcher.id("🍜 Food")).isEqualTo("expense_food")
        assertThat(matcher.id("Eating out")).isEqualTo("expense_restaurants")
        assertThat(matcher.id("Restaurant, fast-food")).isEqualTo("expense_restaurants")
        assertThat(matcher.id("Wage, invoices", type = INCOME)).isEqualTo("income_salary")
        assertThat(matcher.id("Gifts", type = INCOME)).isEqualTo("income_gift")
        assertThat(matcher.id("Gifts")).isEqualTo("expense_gifts")
        assertThat(matcher.id("Кафе и рестораны")).isEqualTo("expense_restaurants")
        assertThat(matcher.id("مواصلات")).isEqualTo("expense_transport")
        // Narrower than anything here
        assertThat(matcher.id("Taxi")).isNull()
        assertThat(matcher.id("Quidditch")).isNull()
        // Of the app itself, and never to be chosen
        assertThat(matcher.id("Balance adjustment")).isNull()
        assertThat(matcher.id("Money lent")).isNull()
    }

    @Test
    fun `the user's own categories come first`() {
        val matcher = matcher(own("mine", "food"), own("gone", "Taxi", isDeleted = true), own("in", "Food", type = INCOME))
        assertThat(matcher.id("Food")).isEqualTo("mine")
        assertThat(matcher.id("Food", type = INCOME)).isEqualTo("in")
        assertThat(matcher.id("Taxi")).isNull()
    }

    @Test
    fun `below a parent the parent counts`() {
        val matcher = matcher(own("car", "Car"), own("fuel", "Diesel", "car"), own("boat", "Boat"), own("other", "Rope", "boat"), own("top", "Rope"))
        assertThat(matcher.id("Diesel", "Car")).isEqualTo("fuel")
        assertThat(matcher.id("Diesel", "Truck")).isNull()
        assertThat(matcher.id("Rope", "Boat")).isEqualTo("other")
        assertThat(matcher.id("Rope")).isEqualTo("top")
        assertThat(matcher.id("Clothing", "Shopping")).isEqualTo("expense_clothing")
        // Both are "Food" here, but the user had told them apart
        assertThat(matcher.id("Eating", "Food")).isNull()
        assertThat(matcher.saysNothing(FileCategory("Other", "Food"))).isTrue()
        assertThat(matcher.saysNothing(FileCategory("Other"))).isFalse()
    }

    @Test
    fun `an emoji in a name becomes the icon`() {
        fun parts(text: String) = NameWithIcon.of(text).let { it.name to it.icon }
        assertThat(parts("🍜 Food")).isEqualTo("Food" to "🍜")
        assertThat(parts("🍜Food")).isEqualTo("Food" to "🍜")
        assertThat(parts("Food 🏖️")).isEqualTo("Food" to "🏖️")
        assertThat(parts("👨‍👩‍👧 Family")).isEqualTo("Family" to "👨‍👩‍👧")
        assertThat(parts("👍🏽 Good")).isEqualTo("Good" to "👍🏽")
        assertThat(parts("🇫🇷🇪🇬 Trips")).isEqualTo("🇪🇬 Trips" to "🇫🇷")
        assertThat(parts("🍕")).isEqualTo("🍕" to "🍕")
        assertThat(parts("Food")).isEqualTo("Food" to null)
        assertThat(parts("سفر ✈️")).isEqualTo("سفر" to "✈️")
        assertThat(parts("")).isEqualTo("" to null)
    }
}
