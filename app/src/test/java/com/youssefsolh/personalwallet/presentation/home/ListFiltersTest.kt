package com.youssefsolh.personalwallet.presentation.home

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.DebitCard
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.domain.util.ReportBuckets
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** What the user's choices ask the database for. */
class ListFiltersTest {

    private val previousZone = TimeZone.getDefault()
    private val zone = TimeZone.getTimeZone("Europe/Berlin")

    @Before
    fun fixTimeZone() = TimeZone.setDefault(zone)

    @After
    fun restoreTimeZone() = TimeZone.setDefault(previousZone)

    private fun at(month: Int, day: Int, hour: Int = 0): Long = Calendar.getInstance(zone).apply {
        clear()
        set(2026, month, day, hour, 0, 0)
    }.timeInMillis

    private val now = at(Calendar.MARCH, 15, hour = 14)

    private fun range(period: TransactionPeriod, monthStartDay: Int = 1) = period.range(Periods(monthStartDay, zone), now)

    private val food = category("food")
    private val cafes = category("cafes", parent = "food")
    private val rent = category("rent")

    private fun category(id: String, parent: String? = null) = Category(
        id = id, name = id, icon = "", color = "", type = TransactionType.EXPENSE, parentId = parent
    )

    private fun filter(filters: ListFilters, text: String = "", nameOf: (Category) -> String = { it.name }) =
        filters.toFilter(text, listOf(food, cafes, rent), nameOf, "Transfer fee", Periods(1, zone), now)

    @Test
    fun `all time has no bounds`() {
        assertThat(range(TransactionPeriod.ALL)).isNull()
    }

    @Test
    fun `this month and the last one are whole months`() {
        assertThat(range(TransactionPeriod.THIS_MONTH))
            .isEqualTo(ReportBuckets.Range(at(Calendar.MARCH, 1), at(Calendar.APRIL, 1) - 1))
        assertThat(range(TransactionPeriod.LAST_MONTH))
            .isEqualTo(ReportBuckets.Range(at(Calendar.FEBRUARY, 1), at(Calendar.MARCH, 1) - 1))
    }

    @Test
    fun `months start on the day the user has chosen`() {
        assertThat(range(TransactionPeriod.THIS_MONTH, monthStartDay = 25))
            .isEqualTo(ReportBuckets.Range(at(Calendar.FEBRUARY, 25), at(Calendar.MARCH, 25) - 1))
        assertThat(range(TransactionPeriod.LAST_MONTH, monthStartDay = 25))
            .isEqualTo(ReportBuckets.Range(at(Calendar.JANUARY, 25), at(Calendar.FEBRUARY, 25) - 1))
    }

    @Test
    fun `the last 30 days end with today`() {
        assertThat(range(TransactionPeriod.LAST_30_DAYS))
            .isEqualTo(ReportBuckets.Range(at(Calendar.FEBRUARY, 14), at(Calendar.MARCH, 16) - 1))
    }

    @Test
    fun `this year is the one of the calendar`() {
        assertThat(range(TransactionPeriod.THIS_YEAR)?.start).isEqualTo(at(Calendar.JANUARY, 1))
    }

    @Test
    fun `picked days are taken as they are`() {
        val days = ReportBuckets.Range(5, 9)
        val filter = filter(ListFilters(period = TransactionPeriod.CUSTOM, days = days))
        assertThat(filter.start to filter.end).isEqualTo(5L to 9L)
    }

    @Test
    fun `a main category brings its subcategories, unless they are not wanted`() {
        assertThat(filter(ListFilters(categoryId = "food")).categoryIds).containsExactly("food", "cafes")
        assertThat(filter(ListFilters(categoryId = "food", withoutSubcategories = true)).categoryIds).containsExactly("food")
        assertThat(filter(ListFilters(categoryId = "cafes")).categoryIds).containsExactly("cafes")
        assertThat(filter(ListFilters()).categoryIds).isEmpty()
    }

    @Test
    fun `a search also finds categories by the name the user reads`() {
        val found = filter(ListFilters(), text = "ESS") { if (it.id == "food") "Essen" else it.name }
        assertThat(found.textCategoryIds).containsExactly("food")
        assertThat(found.text).isEqualTo("ESS")
        assertThat(filter(ListFilters()).textCategoryIds).isEmpty()
        // Accents make no difference, as in the list of categories itself
        assertThat(filter(ListFilters(), text = "Càfés").textCategoryIds).containsExactly("cafes")
    }

    @Test
    fun `and the fees of transfers by what a list calls them`() {
        assertThat(filter(ListFilters(), text = "FEE").textNamesFees).isTrue()
        assertThat(filter(ListFilters(), text = "feet").textNamesFees).isFalse()
        assertThat(filter(ListFilters()).textNamesFees).isFalse()
    }

    @Test
    fun `what was not compared yet is what has no tick`() {
        assertThat(filter(ListFilters(onlyUnchecked = true)).isChecked).isFalse()
        assertThat(filter(ListFilters()).isChecked).isNull()
    }

    @Test
    fun `filters survive the app being closed`() {
        val all = ListFilters(
            type = TransactionType.EXPENSE, period = TransactionPeriod.CUSTOM, days = ReportBuckets.Range(5, 9),
            walletId = "w", categoryId = "food", withoutSubcategories = true, onlyInReports = true, onlyUnchecked = true
        )
        assertThat(ListFilters.fromForm(all.toForm())).isEqualTo(all)
        assertThat(ListFilters.fromForm(ListFilters().toForm())).isEqualTo(ListFilters())
        assertThat(all.count).isEqualTo(5)
        assertThat(ListFilters().count).isEqualTo(0)
    }

    @Test
    fun `a tag is looked for in every way it is written, also when it is gone`() {
        val filters = ListFilters(tag = "Trip")
        assertThat(filters.count).isEqualTo(1)
        assertThat(ListFilters.fromForm(filters.toForm())).isEqualTo(filters)
        fun spellings(known: Set<String>) =
            filters.toFilter("", emptyList(), { it.name }, "Transfer fee", Periods(1, zone), now, known).tagSpellings
        assertThat(spellings(setOf("Trip", "trip"))).containsExactly("Trip", "trip")
        assertThat(spellings(emptySet())).containsExactly("Trip")
    }

    @Test
    fun `another wallet takes the debit card away`() {
        val cards = listOf(DebitCard("visa", walletId = "bank", name = "Visa"))
        val filters = ListFilters(debitCardId = "visa", tag = "Trip")
        assertThat(filters.withWallet("bank", cards)).isEqualTo(filters.copy(walletId = "bank"))
        assertThat(filters.withWallet("cash", cards)).isEqualTo(ListFilters(walletId = "cash", tag = "Trip"))
        assertThat(filters.copy(walletId = "bank").withWallet(null, cards)).isEqualTo(filters)
    }
}
