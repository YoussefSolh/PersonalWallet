package com.youssefsolh.personalwallet.domain.matching

import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.importing.EntryKind
import com.youssefsolh.personalwallet.domain.importing.FileContent
import com.youssefsolh.personalwallet.domain.importing.FileEntry
import com.youssefsolh.personalwallet.domain.importing.FileWallet
import com.youssefsolh.personalwallet.domain.loans.LoanDetails
import com.youssefsolh.personalwallet.domain.loans.LoanTerms
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.LoanKind
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.RecurringTransaction
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.domain.util.CardCalendar
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.testutil.FixedTime
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.income
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.testutil.Statements
import java.math.BigDecimal
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Two months of somebody who writes most things down and compares with the bank every two weeks. The bank has its own days,
 * and its files overlap. Whoever answers each question with the truth has the balance of the bank in the end, and
 * nothing twice, also after the days have passed on which the app adds something by itself.
 */
@RunWith(RobolectricTestRunner::class)
class StatementMonthsTest {

    @get:Rule
    val time = FixedTime()

    private enum class Kind { PURCHASE, TICKET, PLANNED, TRANSFER, SHARED, CARD }

    /** What has really happened in the account. */
    private class Movement(val number: Int, val day: Int, val change: BigDecimal, val kind: Kind, val text: String)

    private fun moment(day: Int): Long = time.at("2026-03-01T12:00") + (day - 1) * LocalDays.DAY_MILLIS
    private fun dayNumber(day: Int): Long = LocalDays.number(moment(day))

    @Test
    fun `random months end with the balance of the bank`() {
        for (seed in (1..150) + listOf(193, 273, 279, 288)) RoomWallet().use { room -> runBlocking { Month(room, Random(seed), "seed $seed").live() } }
    }

    private inner class Month(private val room: RoomWallet, private val random: Random, private val name: String) {
        private val statements = Statements(room)
        private val bank = ArrayList<Movement>()

        /** Which line of the bank a transaction stands for by now, by its id. */
        private val lineOf = HashMap<String, Int>()

        /** What was bought with the credit card. */
        private var spentWithCard = BigDecimal.ZERO

        private fun atBank(day: Int, change: String, kind: Kind, text: String = "LINE"): Movement =
            Movement(bank.size + 1, day, BigDecimal(change), kind, "$text ${bank.size + 1}").also { bank += it }

        private fun lag() = random.nextInt(0, 4)

        /** An amount that nothing else has. */
        private fun amount(number: Int) = "${10 + number}.${10 + random.nextInt(0, 90)}"

        suspend fun live() {
            room.setUp()
            room.addWallet("savings", "0.00")
            room.add(expense("old", "1.00", from = "bank", time = moment(-20))).getOrThrow()
            room.add(income("old savings", "5.00", to = "savings", time = moment(-20))).getOrThrow()
            plan()
            for (day in 1..56) write(day)
            var before = 1
            for (day in listOf(15, 31, 46, 75)) {
                statements.addDue(moment(day)).getOrThrow()
                compare(from = before - random.nextInt(0, 8), until = day)
                before = day
            }
            statements.addDue(moment(90)).getOrThrow()

            val expected = BigDecimal("999.00") + bank.sumOf { it.change }
            // The first thing to know when it fails is which line was forgotten or came twice
            assertWithMessage("$name: ${difference()}").that(room.wallets.getWalletById("bank")!!.balance.compareTo(expected)).isEqualTo(0)
            val saved = BigDecimal("5.00") - bank.filter { it.kind == Kind.TRANSFER }.sumOf { it.change }
            assertWithMessage("$name, savings").that(room.wallets.getWalletById("savings")!!.balance.compareTo(saved)).isEqualTo(0)
            val card = room.wallets.getWalletById("card")!!
            assertWithMessage("$name, card").that(card.balance.compareTo(spentWithCard.negate() - bank.filter { it.kind == Kind.CARD }.sumOf { it.change })).isEqualTo(0)
            assertWithMessage(name).that(room.wallets.getWalletById("cash")!!.balance.toPlainString()).isEqualTo("100.00")
            // Also after all this every balance is what the history says
            room.assertBalances()
            assertWithMessage(name).that(statements.loans.observeAll().first().single().payments).hasSize(2)
            assertWithMessage(name).that(statements.circles.observeAll().first().single().payments).hasSize(2)
        }

        /** What the wallet and the bank don't have in common. */
        private suspend fun difference(): String {
            val rows = room.transactions.search(TransactionFilter(walletId = "bank", start = moment(-5))).first().toMutableList()
            val lines = bank.toMutableList()
            for (line in bank) {
                val same = rows.firstOrNull { it.amount.compareTo(line.change.negate()) == 0 } ?: continue
                rows -= same
                lines -= line
            }
            return "at the bank " + lines.joinToString { "${it.text} on ${it.day} ${it.change}" } +
                ", here " + rows.joinToString { "${it.description} on ${LocalDays.number(it.timestamp) - dayNumber(1) + 1} ${it.amount} ${it.categoryId}" }
        }

        /** Rent and a bill, a loan and a savings group. The bank takes each up to two days early or late. */
        private suspend fun plan() {
            fun rule(id: String, amount: String, day: Int, asksFirst: Boolean) = RecurringTransaction(
                id = id, amount = BigDecimal(amount), type = TransactionType.EXPENSE, description = id, categoryId = "expense_rent", fromWalletId = "bank",
                toWalletId = null, frequency = RecurrenceFrequency.MONTHLY, startDate = moment(day), endDate = moment(day + 40), asksFirst = asksFirst
            )
            fun taken(day: Int, amount: String) = listOf(day, day + 31).forEach { atBank((it + random.nextInt(-2, 3)).coerceAtLeast(1), "-$amount", Kind.PLANNED) }
            val rent = random.nextInt(3, 25)
            room.recurring.insert(rule("rent", "601.01", rent, asksFirst = false))
            taken(rent, "601.01")
            // Power and water cost something else each time. One asks first, the other is booked on its day with the usual amount
            for ((id, asksFirst) in listOf("power" to true, "water" to false)) {
                val day = random.nextInt(3, 25)
                room.recurring.insert(rule(id, "81.02", day, asksFirst))
                for (due in listOf(day, day + 31)) {
                    val cents = random.nextInt(8102 * 6 / 10 + 1, 8102 * 14 / 10)
                    atBank((due + random.nextInt(-2, 3)).coerceAtLeast(1), "-${cents / 100}.${(cents % 100).toString().padStart(2, '0')}", Kind.PLANNED, "CITY ${id.uppercase()} CO")
                }
            }
            useCard()

            val due = random.nextInt(3, 25)
            val terms = LoanTerms(LoanKind.NO_INTEREST, ratePerYear = BigDecimal.ZERO, payment = BigDecimal("150.03"), paymentsLeft = 2)
            statements.loanUseCase.create(
                LoanDetails(name = "car", currency = "USD", owed = BigDecimal("300.06"), terms = terms, nextDueDay = dayNumber(due), walletId = "bank"), moment(1)
            ).getOrThrow()
            taken(due, "150.03")

            val round = random.nextInt(3, 25)
            statements.circleUseCase.create(
                SavingsCircle(
                    id = "group", name = "group", currency = "USD", contribution = BigDecimal("50.04"), frequency = RecurrenceFrequency.MONTHLY,
                    startDay = dayNumber(round), rounds = 2, walletId = "bank"
                ),
                listOf(CircleMember(id = "me", circleId = "group", name = "", isMe = true)), upToDate = false, today = dayNumber(1)
            ).getOrThrow()
            taken(round, "50.04")
        }

        /** A credit card with some purchases, whose bills the bank takes around the day on which they are due. */
        private suspend fun useCard() {
            val statementDay = random.nextInt(2, 28)
            val dueDay = (statementDay + random.nextInt(8, 20)).let { if (it > 28) it - 28 else it }
            room.wallets.insertWallet(
                Wallet(
                    id = "card", name = "Gold card", balance = BigDecimal.ZERO, currency = "USD", kind = WalletKind.CARD, statementDay = statementDay, dueDay = dueDay
                )
            )
            val calendar = CardCalendar(statementDay, dueDay)
            val bills = sortedMapOf<Long, BigDecimal>()
            for (day in 1..50 step 7) {
                val amount = BigDecimal("${5 + day}.07")
                room.add(expense("card $day", amount.toPlainString(), from = "card", time = moment(day))).getOrThrow()
                bills.merge(calendar.closingOf(dayNumber(day)), amount, BigDecimal::add)
                spentWithCard += amount
            }
            for ((closing, amount) in bills) {
                val due = (calendar.dueOf(closing)!! - dayNumber(1)).toInt() + 1
                // Never before the bill was made, and nothing after the last statement
                if (due + 1 < 75) atBank(due + random.nextInt(-3, 2), "-$amount", Kind.CARD, "GOLD CARD")
            }
        }

        /** What is done on a day, and what of it is written down. */
        private suspend fun write(day: Int) {
            if (random.nextInt(3) == 0) {
                val bought = atBank(day + lag(), "-" + amount(bank.size), Kind.PURCHASE)
                if (random.nextInt(5) > 0) note(bought, day)
            }
            if (random.nextInt(4) == 0) {
                val ticket = atBank(day + lag(), "-2.90", Kind.TICKET)
                if (random.nextInt(6) > 0) note(ticket, day)
            }
            if (random.nextInt(12) == 0) {
                val moved = atBank(day + lag(), "-" + amount(bank.size), Kind.TRANSFER)
                val amount = moved.change.negate().toPlainString()
                when (random.nextInt(3)) {
                    0 -> room.add(transfer("n${moved.number}", amount, from = "bank", to = "savings", time = moment(day))).getOrThrow()
                    1 -> room.add(income("n${moved.number}", amount, to = "savings", time = moment(day))).getOrThrow()
                }
            }
            if (random.nextInt(12) == 0) {
                val bill = atBank(day + lag(), "-" + amount(bank.size), Kind.SHARED)
                val total = bill.change.negate()
                room.shared.save(
                    existing = null, expense = expense("n${bill.number}", (total - BigDecimal("7.00")).toPlainString(), from = "bank", time = moment(day)).copy(sharedTotal = total),
                    sharing = Sharing.PaidByMe(listOf(FriendPart("Ali", BigDecimal("3.00")), FriendPart("Mona", BigDecimal("4.00"))))
                ).getOrThrow()
            }
        }

        private suspend fun note(movement: Movement, day: Int) =
            room.add(expense("n${movement.number}", movement.change.negate().toPlainString(), from = "bank", time = moment(day))).getOrThrow()

        /** Lines that an earlier statement has dealt with. Whoever does this knows. */
        private val done = HashSet<Int>()

        private suspend fun compare(from: Int, until: Int) {
            val account = FileWallet("", "USD")
            val lines = bank.filter { it.day in from..until }.sortedBy { it.day }
            if (lines.isEmpty()) return
            val content = FileContent(
                entries = lines.map {
                    FileEntry(
                        line = it.number, time = moment(it.day), kind = if (it.change.signum() > 0) EntryKind.INCOME else EntryKind.EXPENSE,
                        amount = it.change.abs(), wallet = account, description = it.text
                    )
                },
                unreadable = emptyList(), unreadableCount = 0, balances = emptyMap(), unknownTypes = emptyList()
            )
            val statement = checkNotNull(statements.match("bank", content, account))
            fun movement(line: BankLine) = lines[line.index]
            statement.match.found.forEach { lineOf[it.unit.ids.first()] = movement(it.line).number }
            // Of tickets with one price nobody can tell which is which. So each entry stands for the line it was found with, and
            // the best answer is the one with which every line has an entry, and every entry a line
            val covered = lineOf.values.toHashSet()
            fun ownNumber(id: String) = id.removePrefix("n").toIntOrNull()
            fun isSpare(id: String) = id !in lineOf && ownNumber(id).let { it != null && it in covered }
            fun canStandFor(unit: OwnUnit, line: BankLine): Boolean {
                val id = unit.ids.first()
                val number = movement(line).number
                return when {
                    id in lineOf -> lineOf[id] == number
                    number in covered -> false
                    // What the app has booked by itself has no number, and nothing else has its amount within weeks
                    ownNumber(id) == null -> unit.day - line.day in -10L..10L
                    else -> ownNumber(id) == number || isSpare(id)
                }
            }
            val groups = HashMap<String, GroupAnswer>()
            for (group in statement.match.unclear) {
                val left = group.units.sortedBy { isSpare(it.ids.first()) }.toMutableList()
                val pairs = group.lines.mapNotNull { line ->
                    left.firstOrNull { canStandFor(it, line) }?.let { unit ->
                        left -= unit
                        lineOf[unit.ids.first()] = movement(line).number
                        covered += movement(line).number
                        line to unit
                    }
                }
                groups[group.key] = GroupAnswer(pairs.mapTo(HashSet()) { it.first.index }, pairs.mapTo(HashSet()) { it.second.ids.first() })
            }
            fun settle(answers: Map<Int, LineAnswer>) =
                SettledStatement(statement.match, StatementAnswers(lines = answers, groups = groups), statement.suggestions, statement.namedWallets.keys)
            val spares = statement.rows.keys.filter(::isSpare).toMutableList()
            val answers = settle(emptyMap()).missing.associate { missing ->
                val movement = movement(missing.line)
                // Its own entry is there and was only offered to other lines. Or one that was written down has lost its line to
                // another of the same price, and stands for this one. Whoever knows that doesn't add the line again
                val own = "n${movement.number}".takeIf { it in statement.rows && it !in lineOf }
                val spare = if (movement.kind == Kind.TICKET && movement.number !in covered) own ?: spares.removeFirstOrNull() else null
                if (spare != null) lineOf[spare] = movement.number
                val suggestion = statement.suggestions.getValue(missing.line.index)
                val target = when (movement.kind) {
                    Kind.PLANNED -> if (movement.number in done) suggestion else suggestion.also {
                        assertWithMessage("$name, day ${movement.day}: ${movement.change}").that(it).isInstanceOf(LineTarget.Planned::class.java)
                    }
                    Kind.CARD -> if (movement.number in done) suggestion else suggestion.also {
                        assertWithMessage("$name, day ${movement.day}: card ${movement.change}").that(it).isEqualTo(LineTarget.Transfer("card"))
                    }
                    Kind.TRANSFER -> suggestion as? LineTarget.OtherHalf ?: LineTarget.Transfer("savings")
                    else -> LineTarget.Category("expense_other")
                }
                missing.line.index to LineAnswer(isAdded = movement.number !in done && spare == null, target = target)
            }
            val settled = settle(answers)
            assertWithMessage(name).that(settled.open).isEmpty()
            settled.found.forEach { lineOf[it.unit.ids.first()] = movement(it.line).number }
            statements.save(statement, settled, isChecked = true).getOrThrow()
            lines.mapTo(done) { it.number }
            // What was added is called what the bank calls it
            for (added in room.transactions.search(TransactionFilter(walletId = "bank")).first()) {
                Regex("LINE (\\d+)").matchEntire(added.description)?.let { lineOf.putIfAbsent(added.id, it.groupValues[1].toInt()) }
            }
        }
    }
}
