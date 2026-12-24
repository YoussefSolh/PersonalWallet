package com.youssefsolh.personalwallet.domain.exporting

import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.util.CategoryTree
import com.youssefsolh.personalwallet.domain.util.cutTo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * What wallets are called in the tables. In a spreadsheet only the name tells two of them apart, so
 * no two have the same one: next to "Cash" there are "Cash (EUR)" and "Cash (2)".
 *
 * Wallets the user has deleted keep their names as well, because the history is full of them.
 */
class WalletNames(wallets: List<Wallet>, private val nameOfUnknown: String) {

    private val names = HashMap<String, String>()

    // Spreadsheets take "Cash" and "cash" for the same
    private val taken = HashSet<String>()
    private val currencies = HashMap<String, MutableSet<String>>()

    init {
        // Those the user still has come first, the oldest before all others. And a name that a wallet
        // really has goes before one that only came about here
        wallets.sortedBy { it.isDeleted }.filterNot(::keepsName).forEach { names[it.id] = nameWithMore(nameOf(it), it.currency) }
    }

    /** Also for a wallet that there is no trace of any more, for example after a restore. */
    fun of(walletId: String): String = names.getOrPut(walletId) {
        if (taken.add(nameOfUnknown.folded())) nameOfUnknown else nameWithMore(nameOfUnknown, currency = null)
    }

    private fun nameOf(wallet: Wallet) = wallet.name.trim().ifEmpty { nameOfUnknown }

    private fun keepsName(wallet: Wallet): Boolean {
        val name = nameOf(wallet)
        if (!taken.add(name.folded())) return false
        names[wallet.id] = name
        currencies[name.folded()] = hashSetOf(wallet.currency)
        return true
    }

    private fun nameWithMore(name: String, currency: String?): String {
        val isOnlyOneInCurrency = currency != null && currencies.getOrPut(name.folded()) { HashSet() }.add(currency)
        val withCurrency = if (isOnlyOneInCurrency) sequenceOf("$name ($currency)") else emptySequence()
        val withNumber = generateSequence(2) { it + 1 }.map { "$name ($it)" }
        return (withCurrency + withNumber).first { taken.add(it.folded()) }
    }

    private fun String.folded() = lowercase(Locale.ROOT)
}

/** What categories are called in the tables, with the main category in a column of its own. */
class CategoryNames(categories: List<Category>, private val words: ExportWords) {

    private val tree = CategoryTree(categories)
    private val categories = categories.associateBy { it.id }
    private val names = HashMap<String, String>()

    fun main(id: String): String = of(tree.mainIdOf(id))

    /** Empty for a category that belongs to no other. */
    fun sub(id: String): String = if (tree.mainIdOf(id) == id) "" else of(id)

    /** The category together with the one it belongs to. */
    fun withMain(id: String): Set<String> = setOf(id, tree.mainIdOf(id))

    private fun of(id: String): String = names.getOrPut(id) { words.ofCategory(id, categories[id]?.name) }
}

/**
 * What the pictures are called: the day and what the user wrote, "2026-03-15 Lunch with Sam.jpg", so
 * that one can be found without the table and the folder is in the order of time.
 */
class PhotoNames(photos: List<Attachment>, zone: TimeZone = TimeZone.getDefault()) {

    private val photos = photos.groupBy { it.recordId }
    private val taken = HashSet<String>()
    private val days = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }

    /** All pictures that were given a name. */
    val named: Map<String, Attachment> get() = given
    private val given = LinkedHashMap<String, Attachment>()

    /** Gives names to the photos of a transaction or a debt. To be asked once for each. */
    fun of(recordId: String, date: Long, text: String): List<String> = photos[recordId].orEmpty().map { photo ->
        val name = (days.format(Date(date)) + " " + text.withoutSigns().cutTo(MAX_LENGTH)).trim()
        val numbered = sequenceOf(name) + generateSequence(2) { it + 1 }.map { "$name $it" }
        (numbered.first { taken.add(it.lowercase(Locale.ROOT)) } + ".jpg").also { given[it] = photo }
    }

    /**
     * Without the signs that some system does not allow in the name of a file. The comma goes as well:
     * it stands between two names in the table.
     */
    private fun String.withoutSigns(): String =
        map { if (it in SIGNS || it.isISOControl() || it.isWhitespace()) ' ' else it }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    private companion object {
        const val SIGNS = "\\/:*?\"<>|,;"

        /** A name may have 255 bytes, and a letter of most scripts has three. */
        const val MAX_LENGTH = 60
    }
}
