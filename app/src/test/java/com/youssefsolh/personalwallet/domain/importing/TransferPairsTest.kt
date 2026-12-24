package com.youssefsolh.personalwallet.domain.importing

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.math.BigDecimal

class TransferPairsTest {

    private val hour = 3_600_000L
    private var row = 0

    private fun leg(amount: String, wallet: String, at: Long = 0L, other: String = "", currency: String = "EUR") = TransferLeg(
        row = row++,
        isOut = amount.startsWith("-"),
        wallet = FileWallet(wallet, currency),
        amount = BigDecimal(amount).abs(),
        millis = at,
        otherWallet = other
    )

    /** By their places in the list. */
    private fun pairs(vararg legs: TransferLeg): List<Pair<Int, Int>> =
        TransferPairs.find(legs.toList()).map { (out, into) -> legs.indexOf(out) to legs.indexOf(into) }.sortedBy { it.first }

    @Test
    fun `the same amount at the same time belongs together, in either order`() {
        assertThat(pairs(leg("-50", "A"), leg("50.00", "B"), leg("20", "C"), leg("-20", "A"))).containsExactly(0 to 1, 3 to 2).inOrder()
    }

    @Test
    fun `the closest in time wins, and a day apart is still a pair`() {
        assertThat(pairs(leg("-50", "A", at = 0), leg("50", "B", at = 24 * hour), leg("50", "B", at = 1_000))).containsExactly(0 to 2)
        assertThat(pairs(leg("-50", "A", at = 0), leg("50", "B", at = 24 * hour))).containsExactly(0 to 1)
        assertThat(pairs(leg("-50", "A", at = 0), leg("50", "B", at = 49 * hour))).isEmpty()
    }

    @Test
    fun `not within one wallet, and not against what the rows say`() {
        assertThat(pairs(leg("-50", "A"), leg("50", "A"))).isEmpty()
        assertThat(pairs(leg("-50", "A", other = "C"), leg("50", "B"), leg("50", "C", at = 2 * hour))).containsExactly(0 to 2)
        assertThat(pairs(leg("-50", "A"), leg("50", "B", other = "X"))).isEmpty()
    }

    @Test
    fun `other currencies only next to each other or by name`() {
        assertThat(pairs(leg("-50", "A"), leg("55", "B", currency = "USD"))).containsExactly(0 to 1)
        assertThat(pairs(leg("-50", "A"), leg("-1", "Z", at = 5 * hour), leg("55", "B", currency = "USD"))).isEmpty()
        assertThat(pairs(leg("-50", "A", other = "B"), leg("-1", "Z", at = 5 * hour), leg("55", "B", currency = "USD"))).containsExactly(0 to 2)
        assertThat(pairs(leg("-50", "A"), leg("55", "B"))).isEmpty()
    }

    @Test
    fun `every row belongs to one transfer at most`() {
        val legs = (0 until 30).flatMap { day -> listOf(leg("-10", "A", at = day * 24 * hour), leg("10", "B", at = day * 24 * hour)) }
        assertThat(pairs(*legs.toTypedArray())).isEqualTo((0 until 60 step 2).map { it to it + 1 })
    }

    /** Counted, not timed: how long the same work takes depends on what else the computer does. Comparing each with each would be 5 billion. */
    @Test
    fun `fifty thousand equal transfers do not take forever`() {
        var looks = 0
        val count = { check(++looks <= 50_000 * 1_000) { "Too much work" } }
        val legs = (0 until 50_000).flatMap { listOf(leg("-10", "A"), leg("10", "B")) }
        assertThat(TransferPairs.find(legs, count)).hasSize(50_000)
        looks = 0
        val impossible = (0 until 50_000).flatMap { listOf(leg("-10", "A"), leg("10", "A")) }
        assertThat(TransferPairs.find(impossible, count)).isEmpty()
        assertThat(looks).isGreaterThan(0)
    }
}
