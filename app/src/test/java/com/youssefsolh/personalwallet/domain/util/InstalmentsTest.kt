package com.youssefsolh.personalwallet.domain.util

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

class InstalmentsTest {

    @get:Rule
    val time = FixedTime()

    private fun parts(total: String, months: Int, decimals: Int = 2) =
        Instalments.of(BigDecimal(total), months, decimals)?.let { it.each.toPlainString() to it.last.toPlainString() }

    @Test
    fun `the last one takes what rounding has left over`() {
        assertThat(parts("1200.00", 12)).isEqualTo("100.00" to "100.00")
        assertThat(parts("100.00", 3)).isEqualTo("33.33" to "33.34")
        assertThat(parts("1000", 7, decimals = 0)).isEqualTo("142" to "148")
        assertThat(parts("10.000", 3, decimals = 3)).isEqualTo("3.333" to "3.334")
        // It has more decimals than its currency, from before that was changed
        assertThat(parts("10.005", 2)).isEqualTo("5.00" to "5.005")
    }

    @Test
    fun `there has to be something for each month, and a sensible number of them`() {
        assertThat(parts("0.12", 12)).isEqualTo("0.01" to "0.01")
        assertThat(parts("0.11", 12)).isNull()
        assertThat(parts("100", 1)).isNull()
        assertThat(parts("100", 100)).isNull()
        assertThat(parts("100", 0)).isNull()
    }

    private fun purchase(each: String, months: Int, total: String?, done: Int = 0) = RecurringTransaction(
        id = "tv", amount = BigDecimal(each), type = TransactionType.EXPENSE, description = "TV", categoryId = "home", fromWalletId = "card",
        toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = time.at("2026-01-31T10:00"), nextIndex = done,
        endDate = RuleSchedule(time.at("2026-01-31T10:00"), RecurrenceFrequency.MONTHLY).lastOf(months),
        instalmentTotal = total?.let(::BigDecimal)
    )

    @Test
    fun `any price comes together again to the last cent`() {
        repeat(2_000) { seed ->
            val random = Random(seed)
            val decimals = random.nextInt(0, 4)
            val total = BigDecimal(random.nextLong(100, 100_000_000)).movePointLeft(decimals)
            val months = random.nextInt(2, 100)
            val parts = Instalments.of(total, months, decimals) ?: return@repeat
            assertThat(parts.last).isAtLeast(parts.each)

            val rule = purchase(parts.each.toPlainString(), months, total.toPlainString())
            assertThat(rule.times).isEqualTo(months)
            assertThat(rule.hasSoundInstalments).isTrue()
            val all = (0 until months).map(rule::amountOf)
            assertThat(all.reduce(BigDecimal::add)).isEquivalentAccordingToCompareTo(total)
            assertThat(all.last()).isEquivalentAccordingToCompareTo(parts.last)
            val done = random.nextInt(0, months + 1)
            val toCome = all.drop(done).fold(BigDecimal.ZERO, BigDecimal::add)
            assertThat(rule.copy(nextIndex = done).amountToCome!!).isEquivalentAccordingToCompareTo(toCome)
        }
    }

    @Test
    fun `without a price in all every date costs the same`() {
        val rule = purchase("10.00", 3, total = null)
        assertThat((0..5).map { rule.amountOf(it).toPlainString() }.distinct()).containsExactly("10.00")
        assertThat(rule.hasSoundInstalments).isTrue()
    }

    @Test
    fun `a file can't bring days that no month has, or a price that the dates can't add up to`() {
        fun card(limit: String?, statement: Int?, due: Int?) = Wallet(
            id = "c", name = "Card", balance = BigDecimal.ZERO, kind = WalletKind.CARD, creditLimit = limit?.let(::BigDecimal),
            statementDay = statement, dueDay = due
        )
        val sound = purchase("33.33", 3, "100.00")
        val backup = BackupData(
            wallets = listOf(card("500", 31, 1), card("0", 32, 0), card("-5", -1, 15), card(null, null, null)),
            transactions = emptyList(), categories = emptyList(), currencies = emptyList(),
            recurring = listOf(
                sound, purchase("33.33", 3, "66.66"), purchase("33.33", 3, "-1"), sound.copy(endDate = null), sound.copy(type = TransactionType.INCOME)
            )
        ).withSoundCards()
        assertThat(backup.wallets.map { Triple(it.creditLimit?.toPlainString(), it.statementDay, it.dueDay) }).containsExactly(
            Triple("500", 31, 1), Triple(null, null, null), Triple(null, null, 15), Triple(null, null, null)
        ).inOrder()
        assertThat(backup.recurring.map { it.instalmentTotal?.toPlainString() }).containsExactly("100.00", null, null, null, null).inOrder()
        assertThat(backup.recurring.map { it.amount.toPlainString() }.distinct()).containsExactly("33.33")
    }
}
