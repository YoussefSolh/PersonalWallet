package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.TransactionType
import org.junit.Test
import java.math.BigDecimal
import kotlin.system.measureTimeMillis

class DescriptionIndexTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 2_000 * day

    private fun used(description: String, daysAgo: Int = 1, uses: Int = 1, amount: String = "5.00") = PastEntry(
        TransactionType.EXPENSE, description, "expense_food", "cash", BigDecimal(amount), now - daysAgo * day, now - daysAgo * day, uses
    )

    private fun index(vararg entries: PastEntry) = DescriptionIndex(entries.toList(), now)

    @Test
    fun `beginnings come before words inside, and those before parts of words`() {
        val index = index(used("Decaf coffee"), used("Coffee"), used("Toffcoffy"), used("Tea"), used("Coffee beans", uses = 3))
        assertThat(index.find("coff").map { it.description })
            .containsExactly("Coffee beans", "Coffee", "Decaf coffee", "Toffcoffy").inOrder()
        assertThat(index.find("coffee b").map { it.description }).containsExactly("Coffee beans")
        assertThat(index.find(" ")).isEmpty()
        assertThat(index.find("xyz")).isEmpty()
    }

    @Test
    fun `letters of every language are found in any case`() {
        val index = index(used("Кофе с собой"), used("Épicerie"), used("قهوة الصباح"), used("सब्ज़ी"), used("午餐"))
        assertThat(index.find("КОФЕ").single().description).isEqualTo("Кофе с собой")
        assertThat(index.find("epi").single().description).isEqualTo("Épicerie")
        assertThat(index.find("الصب").single().description).isEqualTo("قهوة الصباح")
        assertThat(index.find("सब").single().description).isEqualTo("सब्ज़ी")
        assertThat(index.find("午").single().description).isEqualTo("午餐")
    }

    @Test
    fun `spellings that differ only in capitals are one, with what was used last`() {
        val coffee = index(used("coffee", daysAgo = 30, uses = 9, amount = "3.00"), used("Coffee", daysAgo = 2, amount = "3.50")).find("co").single()
        assertThat(coffee.description).isEqualTo("Coffee")
        assertThat(coffee.amount).isEqualTo(BigDecimal("3.50"))
        assertThat(coffee.uses).isEqualTo(10)
    }

    @Test
    fun `what is used often comes first, but not for ever`() {
        val index = index(used("Market", daysAgo = 900, uses = 20), used("Mall", daysAgo = 3, uses = 2), used("Museum", daysAgo = 3))
        assertThat(index.find("m").map { it.description }).containsExactly("Mall", "Museum", "Market").inOrder()
    }

    @Test
    fun `twenty thousand descriptions are looked through while typing`() {
        val index = DescriptionIndex(List(20_000) { used("Покупка номер $it в магазине", daysAgo = it % 900) }, now)
        val typed = "магазине"
        val millis = measureTimeMillis {
            for (length in 1..typed.length) assertThat(index.find(typed.take(length))).hasSize(DescriptionIndex.MATCHES)
        }
        // A few milliseconds for each letter; the limit leaves room for a busy machine
        assertThat(millis).isLessThan(2_000)
    }
}
