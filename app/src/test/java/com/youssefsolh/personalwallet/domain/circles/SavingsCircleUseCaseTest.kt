package com.youssefsolh.personalwallet.domain.circles

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.CircleMember
import com.youssefsolh.personalwallet.domain.model.CirclePaymentDirection
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.domain.model.RecurrenceFrequency
import com.youssefsolh.personalwallet.domain.model.SavingsCircle
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.domain.util.changesByWallet
import com.youssefsolh.personalwallet.testutil.FakeCircles
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class SavingsCircleUseCaseTest {

    private val store = InMemoryWalletStore()
    private val circles = FakeCircles()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val deleteTransaction = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val useCase = SavingsCircleUseCase(
        circles, store.transactionRepository, store.walletRepository,
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards),
        deleteTransaction,
        UndoDeleteTransactionUseCase(store.transactionRepository, updater, store.runner),
        store.runner
    )

    private fun day(text: String) = LocalDate.parse(text).toEpochDay()
    private val today = day("2026-03-15")

    private fun circle(organiser: Boolean = false, rounds: Int = 5) = SavingsCircle(
        id = "c", name = "Family", currency = "USD", contribution = BigDecimal("100"), frequency = RecurrenceFrequency.MONTHLY,
        startDay = day("2026-01-31"), rounds = rounds, isOrganiser = organiser
    )

    private fun me(place: Int?, id: String = "me", half: Boolean = false) = CircleMember(id, "c", "", isMe = true, place = place, isHalf = half)
    private fun other(name: String, place: Int?) = CircleMember(name, "c", name, place = place)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addCurrency("EUR", "0.5")
        store.addWallet("cash", "1000")
        store.addWallet("trip", "1000", "EUR")
    }

    private suspend fun add(vararg members: CircleMember, organiser: Boolean = false, upToDate: Boolean = false) =
        useCase.create(circle(organiser), members.toList(), upToDate, today).getOrThrow()

    private suspend fun book() = circles.getById("c")!!.book()

    private fun assertAmount(actual: BigDecimal, expected: String) = assertThat(actual).isEquivalentAccordingToCompareTo(BigDecimal(expected))

    /** The balance is always what the wallet had and what has happened in it. */
    private fun assertCash(expected: String) {
        assertAmount(store.balanceOf("cash"), expected)
        val history = store.transactions.values.filterNot { it.isDeleted }.changesByWallet()["cash"] ?: BigDecimal.ZERO
        assertAmount(BigDecimal("1000") + history, expected)
    }

    private fun errorOf(result: Result<*>) = (result.exceptionOrNull() as DomainException).error

    private val cash = HowPaid(day("2026-03-15"), "cash")

    @Test
    fun `money that is paid in leaves the wallet and stays the user's`() = runTest {
        add(me(3))
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        assertCash("900")
        assertAmount(book().worth, "100")
        val transaction = store.transactions.values.single()
        assertThat(transaction.categoryId).isEqualTo(SystemCategories.CIRCLE_PAID_IN)
        assertThat(transaction.categoryId in SystemCategories.notInReports).isTrue()
        assertThat(transaction.description).isEqualTo("Family")
    }

    @Test
    fun `the pot comes in, and its owner owes the rest`() = runTest {
        add(me(1))
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        useCase.getPot("c", setOf("me"), cash).getOrThrow()
        assertCash("1400")
        assertAmount(book().worth, "-400")
        assertThat(store.transactions.values.last().categoryId in SystemCategories.notInReports).isTrue()
        // Wallets and circle together are what they were
        assertAmount(store.balanceOf("cash") + book().worth, "1000")
    }

    @Test
    fun `a payment that was kept back is written down with the pot`() = runTest {
        add(me(1))
        useCase.getPot("c", setOf("me"), cash, keptBack = true).getOrThrow()
        assertCash("1400")
        assertAmount(book().missing(book().mine.single(), 1), "0")
        assertThat(book().payments.map { it.direction }).containsExactly(CirclePaymentDirection.GOT_POT, CirclePaymentDirection.PAID_IN)
    }

    @Test
    fun `two shares are paid with one transaction and taken back together`() = runTest {
        add(me(1), me(2, id = "me2", half = true))
        val paid = useCase.payIn("c", 1, setOf("me", "me2"), cash).getOrThrow()
        assertThat(paid.map { it.amount.toInt() }).containsExactly(100, 50)
        assertThat(store.transactions).hasSize(1)
        assertCash("850")

        val removed = useCase.undo("c", setOf(paid.first().id)).getOrThrow()!!
        assertCash("1000")
        assertThat(book().payments).isEmpty()
        useCase.putBack(removed).getOrThrow()
        useCase.putBack(removed).getOrThrow()
        assertCash("850")
        assertThat(book().payments).hasSize(2)
    }

    @Test
    fun `answering twice pays once`() = runTest {
        add(me(1))
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        assertThat(useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()).isEmpty()
        assertCash("900")
    }

    @Test
    fun `a part can be paid, but not more than is missing`() = runTest {
        add(me(1))
        useCase.payIn("c", 1, setOf("me"), cash, BigDecimal("30")).getOrThrow()
        assertThat(errorOf(useCase.payIn("c", 1, setOf("me"), cash, BigDecimal("71")))).isEqualTo(DomainError.PAYMENT_TOO_LARGE)
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        assertCash("900")
    }

    @Test
    fun `a wallet in another currency is refused, and nothing is written down`() = runTest {
        add(me(1))
        assertThat(errorOf(useCase.payIn("c", 1, setOf("me"), HowPaid(today, "trip")))).isEqualTo(DomainError.WALLET_CURRENCY_DIFFERS)
        assertThat(book().payments).isEmpty()
    }

    @Test
    fun `what others pay changes no wallet`() = runTest {
        add(me(1), other("Ali", 2), organiser = true)
        val paid = useCase.payIn("c", 1, setOf("Ali"), cash.copy(method = CirclePaymentMethod.CASH)).getOrThrow()
        assertThat(paid.single().transactionId).isNull()
        assertCash("1000")
        useCase.correct("c", setOf(paid.single().id), day("2026-03-12"), CirclePaymentMethod.TRANSFER).getOrThrow()
        with(book().payments.single()) {
            assertThat(day).isEqualTo(day("2026-03-12"))
            assertThat(method).isEqualTo(CirclePaymentMethod.TRANSFER)
        }
    }

    @Test
    fun `a circle that began earlier can be up to date from the start`() = runTest {
        // Rounds on 31 January and 28 February are over, that of 31 March is still to come
        add(me(2), other("Ali", 1), organiser = true, upToDate = true)
        assertCash("1000")
        assertThat(store.transactions).isEmpty()
        assertAmount(book().worth, "-300")
        assertThat(book().unpaid(1)).isEmpty()
        assertThat(book().unpaid(3)).hasSize(2)
        assertThat(book().isHandedOver(1)).isTrue()
        assertThat(book().isHandedOver(2)).isTrue()
    }

    @Test
    fun `turns are changed and changed back`() = runTest {
        add(me(1), other("Ali", 4), organiser = true)
        val member = book().mine.single()
        val target = book().swapTargets(member, today).first { it.place == 4 }
        val before = useCase.move("c", "me", target, today).getOrThrow()
        assertThat(book().members.associate { it.id to it.place }).containsExactly("me", 4, "Ali", 1)
        useCase.undoMove(before).getOrThrow()
        assertThat(book().members.associate { it.id to it.place }).containsExactly("me", 1, "Ali", 4)
    }

    @Test
    fun `what a stopped group owes is paid back in parts`() = runTest {
        add(me(5))
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        useCase.payIn("c", 2, setOf("me"), cash).getOrThrow()
        useCase.stop("c", today).getOrThrow()
        assertThat(useCase.payIn("c", 3, setOf("me"), cash).isFailure).isTrue()
        assertAmount(book().worth, "200")

        useCase.payOpen("c", BigDecimal("150"), cash).getOrThrow()
        assertCash("950")
        assertAmount(book().worth, "50")
        assertThat(errorOf(useCase.payOpen("c", BigDecimal("51"), cash))).isEqualTo(DomainError.PAYMENT_TOO_LARGE)

        useCase.settle("c", today).getOrThrow()
        assertAmount(book().worth, "0")
        useCase.unsettle("c").getOrThrow()
        assertAmount(book().worth, "50")
        useCase.goOn("c").getOrThrow()
        assertThat(book().isClosed).isFalse()
    }

    @Test
    fun `whoever got the pot can pay after the group has stopped`() = runTest {
        add(me(1))
        useCase.getPot("c", setOf("me"), cash).getOrThrow()
        useCase.stop("c", today).getOrThrow()
        useCase.payOpen("c", BigDecimal("500"), cash).getOrThrow()
        assertCash("1000")
        assertThat(book().isOver).isTrue()
    }

    @Test
    fun `deleting takes everything out of the wallets, and undoing puts it back`() = runTest {
        add(me(1))
        useCase.getPot("c", setOf("me"), cash, keptBack = true).getOrThrow()
        val deleted = useCase.delete("c").getOrThrow()
        assertThat(circles.getById("c")).isNull()
        assertCash("1000")
        useCase.restore(deleted).getOrThrow()
        useCase.restore(deleted).getOrThrow()
        assertCash("1400")
        assertAmount(book().worth, "-400")
    }

    @Test
    fun `its transactions can only be deleted from the circle`() = runTest {
        add(me(1))
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        assertThat(errorOf(deleteTransaction(store.transactions.values.single()))).isEqualTo(DomainError.TRANSACTION_BELONGS_TO_CIRCLE)
        assertCash("900")
    }

    @Test
    fun `after a payment the amount stays, and the name goes to the transactions`() = runTest {
        add(me(1))
        useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        assertThat(useCase.edit(circle().copy(contribution = BigDecimal("200")), listOf(me(1))).isFailure).isTrue()
        assertThat(useCase.edit(circle(), listOf(other("Ali", 1))).isFailure).isTrue()
        useCase.edit(circle().copy(name = "Colleagues", contribution = BigDecimal("100.00")), listOf(me(2), other("Ali", 1))).getOrThrow()
        assertThat(store.transactions.values.single().description).isEqualTo("Colleagues")
        assertThat(book().members).hasSize(2)
        assertThat(book().mine.single().place).isEqualTo(2)
    }

    @Test
    fun `a turn whose pot was handed over stays`() = runTest {
        add(me(1))
        useCase.getPot("c", setOf("me"), cash).getOrThrow()
        assertThat(useCase.edit(circle(), listOf(me(3))).isFailure).isTrue()
    }

    @Test
    fun `what was paid after the stop counts for the missing rounds when the group goes on`() = runTest {
        useCase.create(circle(rounds = 10), listOf(me(1)), upToDate = false, today = today).getOrThrow()
        useCase.getPot("c", setOf("me"), cash).getOrThrow()
        for (round in 1..3) useCase.payIn("c", round, setOf("me"), cash).getOrThrow()
        useCase.stop("c", today).getOrThrow()
        val paid = useCase.payOpen("c", BigDecimal("450"), cash).getOrThrow()
        assertThat(paid.map { it.round to it.amount.toInt() }).containsExactly(4 to 100, 5 to 100, 6 to 100, 7 to 100, 8 to 50).inOrder()
        assertThat(paid.map { it.transactionId }.distinct()).hasSize(1)
        assertCash("1250")

        useCase.goOn("c").getOrThrow()
        assertAmount(book().worth, "-250")
        assertAmount(book().planned(Long.MAX_VALUE).fold(BigDecimal.ZERO) { sum, plan -> sum + plan.amount }, "250")

        // One payment, whichever round of it is taken back
        val removed = useCase.undo("c", setOf(paid[2].id)).getOrThrow()!!
        assertThat(removed.payments).hasSize(5)
        assertAmount(book().worth, "-700")
        assertCash("1700")
        useCase.putBack(removed).getOrThrow()
        assertAmount(book().worth, "-250")
        assertCash("1250")
    }

    @Test
    fun `what came back after the stop is taken off the pots when the group goes on`() = runTest {
        useCase.create(circle(rounds = 4), listOf(me(4), me(3, id = "half", half = true)), upToDate = false, today = today).getOrThrow()
        for (round in 1..3) useCase.payIn("c", round, setOf("me", "half"), cash).getOrThrow()
        useCase.stop("c", today).getOrThrow()
        val back = useCase.payOpen("c", BigDecimal("350"), cash).getOrThrow()
        assertThat(back.map { Triple(it.memberId, it.round, it.amount.toInt()) })
            .containsExactly(Triple("half", 3, 200), Triple("me", 4, 150)).inOrder()
        useCase.goOn("c").getOrThrow()
        val pots = book().planned(Long.MAX_VALUE).filter { it.direction == CirclePaymentDirection.GOT_POT }
        assertThat(pots.map { it.round to it.amount.toInt() }).containsExactly(4 to 250)
    }

    @Test
    fun `there can't be fewer rounds than the money was handed over for`() = runTest {
        useCase.create(circle(rounds = 4), listOf(me(1)), upToDate = false, today = today).getOrThrow()
        useCase.getPot("c", setOf("me"), cash).getOrThrow()
        assertThat(useCase.edit(circle(rounds = 3), listOf(me(1))).isFailure).isTrue()
        useCase.edit(circle(rounds = 5), listOf(me(1))).getOrThrow()
        assertThat(book().circle.rounds).isEqualTo(5)
    }

    @Test
    fun `a payment is not put back when something else was paid for it after the stop`() = runTest {
        add(me(1))
        useCase.getPot("c", setOf("me"), cash).getOrThrow()
        val paid = useCase.payIn("c", 1, setOf("me"), cash).getOrThrow()
        val removed = useCase.undo("c", setOf(paid.single().id)).getOrThrow()!!
        useCase.stop("c", today).getOrThrow()
        useCase.payOpen("c", BigDecimal("500"), cash).getOrThrow()
        assertThat(errorOf(useCase.putBack(removed))).isEqualTo(DomainError.UNDO_NOT_POSSIBLE)
        assertAmount(book().worth, "0")
    }
}
