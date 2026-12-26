package com.youssefsolh.personalwallet.domain.importing

import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.withNote
import java.math.BigDecimal
import java.util.TimeZone

/** What an import has to know about a transaction the app already has. */
class SavedEntry(
    val id: String,
    val time: Long,
    val type: TransactionType,
    val amount: BigDecimal,
    /** Of a transfer: what arrived. */
    val destinationAmount: BigDecimal?,
    val fromWalletId: String?,
    val toWalletId: String?,
    val description: String,
    val parts: List<TransactionPart> = emptyList(),
    /** Of a bill that was paid for friends as well: the user's own part. The [amount] is the whole then, as at the bank. */
    val ownPart: BigDecimal? = null,
    /** What the [amount] is in. */
    val currency: String = ""
) {
    /** What it changed in the balances, by wallet id. */
    inline fun forEachChange(action: (walletId: String, change: BigDecimal) -> Unit) {
        if (type != TransactionType.INCOME) fromWalletId?.let { action(it, amount.negate()) }
        if (type != TransactionType.EXPENSE) toWalletId?.let { action(it, destinationAmount ?: amount) }
    }
}

/** What these transactions changed in each wallet's balance, by wallet id. */
fun Iterable<SavedEntry>.changes(): Map<String, BigDecimal> {
    val changes = HashMap<String, BigDecimal>()
    forEach { entry -> entry.forEachChange { walletId, change -> changes[walletId] = (changes[walletId] ?: BigDecimal.ZERO) + change } }
    return changes
}

/**
 * Finds entries of a file among the transactions the app has: the same wallet, the same day, the
 * same change of the balance and the same description. Two coffees on one day are two entries, so
 * each transaction stands for one entry of the file only.
 */
internal class KnownEntries(saved: List<SavedEntry>, private val zone: TimeZone) {

    private data class Change(val walletId: String, val day: Long, val change: BigDecimal)

    /** How many transactions there are, by their changes and then by their descriptions. */
    private val all = HashMap<Change, MutableMap<String, Int>>()
    private val ids = saved.mapTo(HashSet()) { it.id }

    init {
        for (entry in saved) {
            if (entry.type == TransactionType.EXPENSE && entry.fromWalletId == null) {
                all.getOrPut(key(outsideOf(entry.currency), entry.time, entry.amount.negate())) { HashMap(2) }.merge(entry.description.fold())
            }
            entry.forEachChange { walletId, change ->
                all.getOrPut(key(walletId, entry.time, change)) { HashMap(2) }.merge(entry.description.fold())
                // In the tables of this app the own part stands by itself
                entry.ownPart?.let { all.getOrPut(key(walletId, entry.time, it.negate())) { HashMap(2) }.merge(entry.description.fold()) }
                // The short table of a wallet has only its parts, and nothing that says which of them belong together
                for (part in entry.parts) {
                    val changeOfPart = if (change.signum() < 0) part.amount.negate() else part.amount
                    all.getOrPut(key(walletId, entry.time, changeOfPart)) { HashMap(2) }.merge(withNote(entry.description, part.description).fold())
                }
            }
        }
    }

    /** What somebody else has paid is in no wallet, so its currency stands for one. */
    private fun outsideOf(currency: String) = "outside $currency" // not UI text

    private fun key(walletId: String, time: Long, change: BigDecimal) = Change(walletId, localDay(time, zone), change.stripTrailingZeros())

    private fun MutableMap<String, Int>.merge(description: String) = put(description, (get(description) ?: 0) + 1)

    /** Goes through a file once, and remembers which transactions it has already met. */
    inner class Search {
        private val used = HashMap<Pair<Change, String>, Int>()

        /** [changes] are what the entry would change in wallets the app has. All of them have to be known. */
        fun has(entry: FileEntry, changes: List<Pair<String, BigDecimal>>): Boolean {
            if (entry.id != null && entry.id in ids) return true
            val places = if (entry.isPaidByOthers) listOf(outsideOf(entry.wallet.currency) to entry.amount.negate()) else changes
            if (places.isEmpty() || all.isEmpty()) return false
            val keys = places.map { (walletId, change) -> key(walletId, entry.time, change) }
            if (keys.any { it !in all }) return false
            val description = entry.description.fold()
            val found = keys.map { it to description }
            if (found.any { (key, text) -> (used[key to text] ?: 0) >= (all.getValue(key)[text] ?: 0) }) return false
            found.forEach { used[it] = (used[it] ?: 0) + 1 }
            return true
        }
    }
}

/** The number of a day in the time zone, counted from the 1st of January 1970. */
internal fun localDay(time: Long, zone: TimeZone): Long = Math.floorDiv(time + zone.getOffset(time), 86_400_000L)
