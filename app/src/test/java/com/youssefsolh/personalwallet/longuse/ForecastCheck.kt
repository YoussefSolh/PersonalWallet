package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import kotlinx.coroutines.flow.first
import java.math.BigDecimal

/**
 * Lives through the next year without entering anything new: whatever recurs is booked, and every bill is answered. At
 * the end of each month there has to be what the forecast has said.
 */
class ForecastCheck(private val app: AppWithoutScreens, private val clock: PhoneClock) {

    /** [other] is empty. The year passes there, so nobody notices it here. */
    suspend fun check(other: AppWithoutScreens) {
        other.backups.restoreBackup(app.backups.createBackup().getOrThrow()).getOrThrow()
        other.periodSettings.setMonthStartDay(app.periodSettings.monthStartDay.first())
        val start = Books.of(other)
        // Without a rate the app stops transfers, which the forecast can't know, and says that something is missing
        if (start.coins.keys.any { start.rate(it) == null }) return
        val target = start.default!!.text("code")
        val today = dayOf(clock.now)
        val known = start.entries.map { it["id"] }.toSet()
        val forecast = other.observeForecast { clock.now }.first()
        var estimated = BigDecimal.ZERO

        for (month in forecast.months) {
            if (!bookAll(other, month.end)) return
            val books = Books.of(other)
            val later = books.entries.filter { it.time("timestamp") > month.end }
            val counted = books.wallets.filter { it.isSet("isInTotal") }
            val balance = counted.sum { wallet ->
                val id = wallet.text("id")
                val then = wallet.number("balance") - later.sum { books.effect(it, id) }
                checkNotNull(books.worth(then, wallet.text("currency"), target))
            }
            val debts = books.mine("person_debts").sum { debt ->
                val due = debt["dueDate"]?.let { dayOf(it.toLong()) }
                val isMine = debt["direction"] == "BORROWED"
                if (due == null || due > dayOf(month.end) || !isMine && due < today) return@sum BigDecimal.ZERO
                val open = debt.number("amount") - books.mine("debt_payments").filter { it["debtId"] == debt["id"] }.sum { it.number("amount") }
                checkNotNull(books.worth(open, debt.text("currency"), target)).let { if (isMine) it.negate() else it }
            }
            estimated += month.estimated
            assertWithMessage("What there is on ${dayOf(month.end)}, as the forecast has said")
                .that((balance + debts - estimated - month.balance).abs()).isAtMost(books.roundingOf(known, today, counted.size, target))
        }
    }

    /** Whatever is due until then. False when something has to wait or can't be booked. */
    private suspend fun bookAll(other: AppWithoutScreens, now: Long): Boolean {
        do {
            var booked = other.addDue(now).getOrElse { return false }
            for (rule in other.recurring.getAll().first().filter { it.asksFirst && it.isDue(now) }) {
                val isGone = listOfNotNull(rule.fromWalletId, rule.toWalletId).any { other.wallets.getWalletById(it) == null }
                if (isGone) continue
                if (other.answerBill.add(rule.id, rule.nextIndex, now).getOrElse { return false }) booked++
            }
        } while (booked > 0)
        return other.recurring.getAll().first().none { !it.asksFirst && it.isDue(now) }
    }

    /** By how much it can differ at most, because each amount is rounded by itself, and what arrives in another currency as well. */
    private fun Books.roundingOf(known: Set<String?>, today: java.time.LocalDate, wallets: Int, target: String): BigDecimal {
        val entries = entries.filter { it["id"] !in known || dayOf(it.time("timestamp")) > today }
        val smallest = BigDecimal.ONE.movePointLeft(coins.getValue(target).text("decimals").toInt())
        val arrived = entries.filter { it["type"] == "TRANSFER" }.mapNotNull { wallet(it["toWalletId"])?.text("currency") }.sum { coin ->
            BigDecimal.ONE.movePointLeft(coins.getValue(coin).text("decimals").toInt()).divide(rate(coin), PRECISE)
        }
        return smallest * BigDecimal(entries.size * 2 + wallets * 2 + mine("person_debts").size) + arrived
    }

    private inline fun <T> Collection<T>.sum(amount: (T) -> BigDecimal): BigDecimal = fold(BigDecimal.ZERO) { sum, item -> sum + amount(item) }
}
