package com.youssefsolh.personalwallet.domain.importing

import java.math.BigDecimal
import kotlin.math.abs

/** One of the two rows that some apps write for a transfer: money out of one wallet, or into the other. */
internal class TransferLeg(
    /** Its place among the rows of the file. */
    val row: Int,
    val isOut: Boolean,
    val wallet: FileWallet,
    val amount: BigDecimal,
    val millis: Long,
    /** The name of the wallet on the other side, or empty when the row does not tell it. */
    val otherWallet: String
)

/** Finds the two rows of each transfer. */
internal object TransferPairs {

    /** The incoming row for each outgoing one that has one. [onLook] is told each time two rows are compared. */
    fun find(legs: List<TransferLeg>, onLook: () -> Unit = {}): Map<TransferLeg, TransferLeg> {
        val pairs = HashMap<TransferLeg, TransferLeg>()
        val used = HashSet<TransferLeg>()

        fun match(outgoing: List<TransferLeg>, incoming: List<TransferLeg>, maxGap: Long, agrees: (TransferLeg, TransferLeg) -> Boolean) {
            val ins = incoming.sortedBy { it.millis }
            var first = 0
            for (out in outgoing.sortedBy { it.millis }) {
                if (out in pairs) continue
                while (first < ins.size && (ins[first] in used || ins[first].millis < out.millis - maxGap)) first++
                val best = (first until minOf(ins.size, first + MAX_CANDIDATES)).asSequence()
                    .map { ins[it] }
                    .onEach { onLook() }
                    .takeWhile { it.millis <= out.millis + maxGap }
                    .filter { it !in used && it.wallet != out.wallet && namesAgree(out, it) && agrees(out, it) }
                    .minWithOrNull(compareBy({ abs(it.millis - out.millis) }, { abs(it.row - out.row) }))
                    ?: continue
                pairs[out] = best
                used.add(best)
            }
        }

        // The same amount at the same time first, then up to a day apart: some apps let both sides have their own date
        val byAmount = legs.groupBy { it.wallet.currency to it.amount.stripTrailingZeros() }.values
            .map { same -> same.partition { it.isOut } }
            .filter { (out, into) -> out.isNotEmpty() && into.isNotEmpty() }
        for (maxGap in listOf(SAME_TIME, NEXT_DAY)) {
            byAmount.forEach { (out, into) -> match(out, into, maxGap) { _, _ -> true } }
        }
        // Between currencies the amounts differ, so something else has to say that the rows belong together
        val (out, into) = legs.filter { it !in pairs && it !in used }.partition { it.isOut }
        match(out, into, SAME_TIME) { from, to ->
            from.wallet.currency != to.wallet.currency &&
                (abs(from.row - to.row) == 1 || from.otherWallet.isNotEmpty() || to.otherWallet.isNotEmpty())
        }
        return pairs
    }

    /** What the rows say about each other must not be wrong. Most say nothing. */
    private fun namesAgree(out: TransferLeg, into: TransferLeg): Boolean =
        (out.otherWallet.isEmpty() || out.otherWallet.fold() == into.wallet.name.fold()) &&
            (into.otherWallet.isEmpty() || into.otherWallet.fold() == out.wallet.name.fold())

    private const val SAME_TIME = 3 * 60_000L

    /** A day and the hour that some days have more. */
    private const val NEXT_DAY = 25 * 3_600_000L

    /** So that a file of nothing but equal transfers does not take forever. */
    private const val MAX_CANDIDATES = 200
}
