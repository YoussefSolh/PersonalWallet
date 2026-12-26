package com.youssefsolh.personalwallet.domain.circles

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.circles.CircleBook.Companion.total
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

/** Whatever is done to a circle, in whatever order: the wallet, the circle and what is planned always agree. */
class CirclesAtRandomTest {

    private class Life(val random: Random) {
        val store = InMemoryWalletStore()
        val circles = FakeCircles()
        val runner = circles.rollingBack(store.runner)
        val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
        val useCase = SavingsCircleUseCase(
            circles, store.transactionRepository, store.walletRepository,
            AddTransactionUseCase(store.transactionRepository, updater, runner, store.debitCards),
            DeleteTransactionUseCase(store.transactionRepository, updater, runner),
            UndoDeleteTransactionUseCase(store.transactionRepository, updater, runner),
            runner
        )
        val start = BigDecimal("5000")
        val today = 20_500L
        val log = mutableListOf<String>()
        var undo: (suspend () -> Unit)? = null
        private var names = 0

        init {
            store.addCurrency("USD", "1", isDefault = true)
            store.addWallet("cash", start.toPlainString())
        }

        suspend fun book() = circles.getById("c")!!.book()

        private fun how() = HowPaid(today - random.nextInt(0, 9), "cash".takeIf { random.nextInt(4) > 0 }, CirclePaymentMethod.entries.random(random))

        private fun member(isMe: Boolean, place: Int?) =
            CircleMember("m${names++}", "c", if (isMe) "" else "Friend", isMe = isMe, place = place, isHalf = random.nextInt(3) == 0)

        suspend fun begin() {
            val rounds = random.nextInt(2, 8)
            val isOrganiser = random.nextBoolean()
            val circle = SavingsCircle(
                "c", "Family", "USD", BigDecimal(random.nextInt(1, 500)).multiply(BigDecimal("0.50")), RecurrenceFrequency.MONTHLY,
                startDay = today - random.nextInt(-30, 200), rounds = rounds, isOrganiser = isOrganiser
            )
            var members = listOf(member(isMe = true, place = null))
            repeat(random.nextInt(0, rounds + 2)) {
                val more = members + member(isMe = !isOrganiser || random.nextInt(4) == 0, place = (1..rounds).random(random).takeIf { random.nextInt(5) > 0 })
                if (CircleBook(circle, more).problem(2) == null) members = more
            }
            // A quarter of a cent would be needed for half of some amounts
            if (CircleBook(circle, members).problem(2) != null) members = members.map { it.copy(isHalf = false) }.take(1)
            log += "$circle with $members"
            useCase.create(circle, members, upToDate = random.nextInt(4) == 0, today = today).getOrThrow()
        }

        /** Whatever is refused changes nothing, which the check after it sees. */
        suspend fun act() {
            val book = book()
            val ids = book.members.shuffled(random).take(random.nextInt(1, 4)).mapTo(HashSet()) { it.id }
            val part = BigDecimal(random.nextInt(1, 60_000)).movePointLeft(2)
            val what = random.nextInt(13)
            log += "$what for $ids, $part"
            when (what) {
                0, 1, 2 -> useCase.payIn("c", random.nextInt(1, book.circle.rounds + 1), ids, how(), part.takeIf { random.nextInt(4) == 0 })
                    .onSuccess { paid -> undo = { useCase.undo("c", paid.mapTo(HashSet()) { it.id }).getOrThrow() } }
                3, 4 -> useCase.getPot("c", setOf(ids.first()), how(), part.takeIf { random.nextInt(3) == 0 }, keptBack = random.nextBoolean())
                    .onSuccess { got -> undo = { useCase.undo("c", got.mapTo(HashSet()) { it.id }).getOrThrow() } }
                5 -> useCase.stop("c", today)
                6 -> useCase.goOn("c")
                7 -> if (book.isClosed) if (random.nextBoolean()) useCase.settle("c", today) else useCase.unsettle("c")
                8, 9 -> useCase.payOpen("c", if (random.nextBoolean()) book.worth.abs() else part, how())
                    .onSuccess { paid -> undo = { useCase.undo("c", paid.mapTo(HashSet()) { it.id }).getOrThrow() } }
                10 -> book.payments.randomOrNull(random)?.let { payment ->
                    val removed = useCase.undo("c", setOf(payment.id)).getOrThrow()!!
                    undo = { useCase.putBack(removed).getOrThrow() }
                }
                11 -> {
                    val member = book.members.random(random)
                    val target = book.swapTargets(member, today).randomOrNull(random) ?: return
                    val before = useCase.move("c", member.id, target, today).getOrThrow()
                    undo = { useCase.undoMove(before).getOrThrow() }
                }
                12 -> {
                    val circle = book.circle.copy(rounds = (book.circle.rounds + random.nextInt(-2, 3)).coerceAtLeast(2))
                    if (!book.isClosed && CircleBook(circle, book.members).problem(2) == null) useCase.edit(circle, book.members)
                    undo = null
                }
            }
        }

        suspend fun check() {
            val book = book()
            val own = book.mine.mapTo(HashSet()) { it.id }
            val history = store.transactions.values.filterNot { it.isDeleted }.changesByWallet()["cash"] ?: BigDecimal.ZERO
            assertAmount("The balance", store.balanceOf("cash"), start + history)

            // The wallet and the circle name the same transactions, for the same amounts, and only for the user's own money
            val booked = book.payments.filter { it.transactionId != null }
            assertThat(booked.map { it.memberId }.toSet() - own).isEmpty()
            assertThat(store.transactions.values.filterNot { it.isDeleted }.map { it.id }).containsExactlyElementsIn(booked.map { it.transactionId }.toSet())
            booked.groupBy { it.transactionId }.forEach { (id, parts) ->
                assertAmount("A transaction", store.transactions.getValue(id!!).amount, parts.map { it.amount }.total())
            }

            fun sum(direction: CirclePaymentDirection) = book.payments.filter { it.memberId in own && it.direction == direction }.map { it.amount }.total()
            val difference = sum(CirclePaymentDirection.PAID_IN) - sum(CirclePaymentDirection.GOT_POT)
            assertAmount("The worth", book.worth, if (book.circle.settledDay == null) difference else BigDecimal.ZERO)
            assertAmount("What was given up", book.worth + book.givenUp, difference)

            // Nobody has paid or got more than their share
            for (member in book.members) {
                val payments = book.payments.filter { it.memberId == member.id }
                val got = payments.filter { it.direction == CirclePaymentDirection.GOT_POT }.map { it.amount }.total()
                assertThat(got).isAtMost(book.potOf(member))
                payments.filter { it.direction == CirclePaymentDirection.PAID_IN }.groupBy { it.round }.forEach { (round, paid) ->
                    assertThat(round).isIn(1..book.circle.rounds)
                    assertThat(paid.map { it.amount }.total()).isAtMost(book.shareOf(member))
                }
            }

            // What is still planned, with the pots that have no turn yet, brings everything to zero
            val open = book.copy(circle = book.circle.copy(closedDay = null, settledDay = null))
            val planned = open.planned(Long.MAX_VALUE).map { if (it.direction == CirclePaymentDirection.PAID_IN) it.amount else it.amount.negate() }.total()
            val withoutTurn = book.mine.filter { it.place == null }.map(book::potLeft).total()
            assertAmount("What is planned", planned - withoutTurn, difference.negate())

            if (book.isOver) assertThat(book.worth.signum()).isEqualTo(0)
            assertThat(book.problem(2)).isNull()
        }

        private fun assertAmount(what: String, actual: BigDecimal, expected: BigDecimal) =
            assertWithMessage(what).that(actual).isEquivalentAccordingToCompareTo(expected)
    }

    @Test
    fun `whatever is done, nothing is lost and nothing is planned twice`() = runTest {
        repeat(400) { seed ->
            val life = Life(Random(seed))
            try {
                life.begin()
                life.check()
                repeat(40) {
                    life.undo = null
                    val before = life.book()
                    life.act()
                    life.check()
                    val undo = life.undo
                    if (undo != null && life.random.nextInt(3) == 0) {
                        life.log += "undone"
                        undo()
                        life.check()
                        assertThat(life.book().payments.sortedBy { it.id }).isEqualTo(before.payments.sortedBy { it.id })
                        assertThat(life.book().members).containsExactlyElementsIn(before.members)
                    }
                }
                val last = life.book()
                val deleted = life.useCase.delete("c").getOrThrow()
                assertThat(life.store.balanceOf("cash")).isEquivalentAccordingToCompareTo(life.start)
                life.useCase.restore(deleted).getOrThrow()
                life.check()
                assertThat(life.book().payments).isEqualTo(last.payments)
            } catch (e: Throwable) {
                throw AssertionError("Life $seed:\n${life.log.joinToString("\n")}", e)
            }
        }
    }
}
