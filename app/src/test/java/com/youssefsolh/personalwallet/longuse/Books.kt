package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.testutil.AppWithoutScreens
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.math.BigDecimal
import java.math.BigInteger

/**
 * What is in the database at one moment, read past everything the app makes of it, and what follows
 * from it, worked out in the simplest way there is. The app has to come to the same numbers.
 */
class Books private constructor(private val tables: Map<String, List<Row>>, private val owner: String) {

    class Row(private val columns: Map<String, String?>) {
        operator fun get(column: String): String? = columns.getValue(column)
        fun text(column: String): String = checkNotNull(this[column]) { "$column is missing in $columns" }
        fun number(column: String): BigDecimal = BigDecimal(text(column))
        fun numberOrNull(column: String): BigDecimal? = this[column]?.let(::BigDecimal)
        fun time(column: String): Long = text(column).toLong()
        fun isSet(column: String): Boolean = text(column) == "1"

        /** For a wallet. A credit card is none. */
        val isGoal: Boolean get() = text("kind") in setOf("SAVINGS", "FINISHED_GOAL")

        /** Two rows say the same when only the time of their last change differs, or the zeros at the end of a number. */
        val meaning: String = columns.filterKeys { it !in CHANGED && (columns["categoryId"] != "loan_repaid" || it !in WORKED_OUT) }.entries.joinToString { (column, value) ->
            "$column=" + if (column in NUMBERS && value != null) BigDecimal(value).stripTrailingZeros().toPlainString() else value
        }
    }

    fun all(table: String): List<Row> = tables.getValue(table)

    /** Of the debts only those that were not deleted together with a shared expense, and what was paid for them. */
    fun mine(table: String): List<Row> = all(table).filter { it["userId"] == owner }.let { rows ->
        when (table) {
            "person_debts" -> rows.filterNot { it.isSet("isDeleted") }
            "debt_payments" -> mine("person_debts").map { it["id"] }.toSet().let { debts ->
                val there = rows.filter { it["debtId"] in debts }
                val halves = there.mapNotNull { it["setOffId"] }.groupingBy { it }.eachCount()
                // One half does not count while the debt with the other one is deleted
                there.filter { it["setOffId"] == null || halves[it["setOffId"]] == 2 }
            }
            else -> rows
        }
    }

    /** Circles, loans or belongings that were not deleted. */
    fun living(table: String): List<Row> = mine(table).filterNot { it.isSet("isDeleted") }

    /** Whether a loan books this entry as its interest. Its category does not tell. */
    fun isInterest(entry: Row): Boolean {
        val loans = living("loans").map { it["id"] }.toSet()
        return mine("loan_payments").any { it["interestTransactionId"] == entry["id"] && it["loanId"] in loans }
    }

    val wallets: List<Row> = mine("wallets").filterNot { it.isSet("isDeleted") }
    val entries: List<Row> = mine("transactions").filterNot { it.isSet("isDeleted") }
    /** The built-in ones belong to nobody. */
    val categories: List<Row> = all("categories").filter { it["userId"] == owner || it["userId"] == "default" }
    val coins: Map<String, Row> = all("currencies").associateBy { it.text("code") }
    val default: Row? = coins.values.firstOrNull { it.isSet("is_default") }

    fun wallet(id: String?): Row? = wallets.firstOrNull { it["id"] == id }

    /** What was lent and paid back with a deleted bill, and is still kept. */
    fun deletedWithBill(id: String): List<String> {
        val debts = all("person_debts").filter { it["userId"] == owner && it["expenseId"] == id && it.isSet("isDeleted") }
        val paid = all("debt_payments").filter { payment -> debts.any { it["id"] == payment["debtId"] } }
        val ids = (debts + paid).mapNotNull { it["transactionId"] }
        return mine("transactions").filter { it.isSet("isDeleted") }.map { it.text("id") }.filter { it in ids }
    }

    fun entry(id: String): Row = entries.first { it["id"] == id }

    /** What a transfer has cost is an expense that names it. */
    fun isFee(entry: Row): Boolean = entry["type"] == "EXPENSE" && entry["relatedTransactionId"] != null
    fun feeOf(entry: Row): Row? = entries.firstOrNull { isFee(it) && it["relatedTransactionId"] == entry["id"] }

    /** All that has gone in or out of a wallet. */
    fun entriesOf(walletId: String): List<Row> = entries.filter { it["fromWalletId"] == walletId || it["toWalletId"] == walletId }
    fun balance(walletId: String): BigDecimal = checkNotNull(wallet(walletId)) { "The wallet is gone" }.number("balance")

    /** What an entry does to the wallet with this id. */
    fun effect(entry: Row, walletId: String): BigDecimal {
        val amount = entry.number("amount")
        val leaves = entry["type"] != "INCOME" && entry["fromWalletId"] == walletId
        val arrives = entry["type"] != "EXPENSE" && entry["toWalletId"] == walletId
        val arrived = if (arrives) entry.numberOrNull("destination_amount") ?: amount else BigDecimal.ZERO
        return if (leaves) arrived - amount else arrived
    }

    /** The currency an entry is in: that of its wallet, or the one that was noted, once the wallet is gone. */
    fun coinOf(entry: Row): String {
        val walletId = if (entry["type"] == "INCOME") entry["toWalletId"] else entry["fromWalletId"]
        return wallet(walletId)?.text("currency") ?: entry.text("original_currency")
    }

    /**
     * What an amount in the currency [from] is in the currency [to]: calculated with whole numbers
     * only, and half a unit counts as one. Null when nobody knows.
     */
    fun worth(amount: BigDecimal, from: String, to: String): BigDecimal? {
        if (from == to) return amount
        return converted(amount, rate(from) ?: return null, rate(to) ?: return null, coins.getValue(to).text("decimals").toInt())
    }

    /** The same with rates of another day. */
    fun converted(amount: BigDecimal, fromRate: BigDecimal, toRate: BigDecimal, decimals: Int): BigDecimal? {
        if (fromRate.signum() <= 0 || toRate.signum() <= 0) return null
        val (amountUnits, amountPlaces) = whole(amount)
        val (fromUnits, fromPlaces) = whole(fromRate)
        val (toUnits, toPlaces) = whole(toRate)
        val counter = amountUnits.abs() * toUnits * BigInteger.TEN.pow(fromPlaces + decimals)
        val divisor = fromUnits * BigInteger.TEN.pow(amountPlaces + toPlaces)
        val (units, rest) = counter.divideAndRemainder(divisor)
        val rounded = if (rest + rest >= divisor) units + BigInteger.ONE else units
        return BigDecimal(if (amount.signum() < 0) rounded.negate() else rounded, decimals)
    }

    /** The one that counts: the second one, when that is switched on, otherwise the first. */
    fun rate(code: String): BigDecimal? {
        val coin = coins[code] ?: return null
        return if (coin.isSet("uses_second_rate")) coin.number("second_rate") else firstRate(code)
    }

    fun firstRate(code: String): BigDecimal? {
        val coin = coins[code] ?: return null
        return if (coin.isSet("is_default")) BigDecimal.ONE else coin.number("exchange_rate_to_default").takeIf { it.signum() > 0 }
    }

    /** What an amount is at the first rates, or at the second ones of those that have one. */
    fun worthAt(second: Boolean, amount: BigDecimal, from: String, to: String): BigDecimal? {
        fun rate(code: String) = coins[code]?.numberOrNull("second_rate")?.takeIf { second } ?: firstRate(code)
        return converted(amount, rate(from) ?: return null, rate(to) ?: return null, coins.getValue(to).text("decimals").toInt())
    }

    private fun whole(number: BigDecimal): Pair<BigInteger, Int> =
        number.setScale(maxOf(number.scale(), 0)).let { it.unscaledValue() to it.scale() }

    /** What was earned or spent, without what only changed a balance. */
    fun reported(type: String, from: Long, to: Long): List<Row> = entries.filter {
        it["type"] == type && it["categoryId"] !in NOT_REPORTED && it.time("timestamp") in from..to
    }

    /** What these entries add up to in the default currency, and the currencies that are missing in it. */
    fun sum(entries: List<Row>): Pair<BigDecimal, Set<String>> {
        val target = checkNotNull(default) { "There is no default currency" }.text("code")
        val missing = sortedSetOf<String>()
        val sum = entries.fold(BigDecimal.ZERO) { sum, entry ->
            val coin = coinOf(entry)
            sum + (worth(entry.number("amount"), coin, target) ?: BigDecimal.ZERO.also { missing += coin })
        }
        return sum to missing
    }

    /** What an entry is for: its parts, or all of it for its own category. */
    fun shares(entry: Row): List<Pair<String, BigDecimal>> = entry["parts"]?.let { text ->
        Json.parseToJsonElement(text).jsonArray.map { it.jsonObject }.map { part ->
            part.getValue("categoryId").jsonPrimitive.content to BigDecimal(part.getValue("amount").jsonPrimitive.content)
        }
    } ?: listOf(entry.text("categoryId") to entry.number("amount"))

    fun isIn(entry: Row, categoryIds: Set<String>): Boolean = shares(entry).any { it.first in categoryIds }

    /** What the entries add up to in some categories: of each one the worth up to and with a part, less the worth without it. */
    fun sumIn(categoryIds: Set<String>, entries: List<Row>): BigDecimal {
        val target = checkNotNull(default) { "There is no default currency" }.text("code")
        return entries.fold(BigDecimal.ZERO) { sum, entry ->
            var until = BigDecimal.ZERO
            shares(entry).fold(sum) { sumSoFar, (categoryId, amount) ->
                val without = worth(until, coinOf(entry), target) ?: return@fold sumSoFar
                until += amount
                val with = checkNotNull(worth(until, coinOf(entry), target))
                if (categoryId in categoryIds) sumSoFar + with - without else sumSoFar
            }
        }
    }

    /** A main category with everything below it. */
    fun withSubcategories(id: String): Set<String> =
        categories.filter { it["parentId"] == id }.map { it.text("id") }.toSet() + id

    /** What can be seen somewhere. A deleted entry is only kept for a while with its photos, so that nothing else refers to what is gone. */
    private fun visible(table: String): Set<String> {
        val deleted = all("transactions").filter { it.isSet("isDeleted") }.map { it["id"] }.toSet()
        val withThem = PARENTS.values.toSet().flatMap { parent -> all(parent).filter { it.isSet("isDeleted") }.map { it["id"] } }.toSet()
        return all(table).filterNot { table == "transactions" && it["id"] in deleted || table == "attachments" && it["recordId"] in deleted }
            .filterNot { table in PARENTS.values && it["id"] in withThem || PARENT_COLUMNS[table]?.let { column -> it[column] in withThem } == true }
            .map { it.meaning }.toSet()
    }

    /** Fails and names the rows that differ, unless both books say the same. */
    fun requireSame(other: Books, what: String, except: Set<String> = emptySet()) {
        for (table in TABLES - except) {
            val here = visible(table)
            val there = other.visible(table)
            if (here != there) {
                throw AssertionError(
                    "$what: $table differs.\n  was: ${(here - there).joinToString("\n       ")}\n  is:  ${(there - here).joinToString("\n       ")}"
                )
            }
        }
    }

    /** Whatever else happened, this has to be true. */
    fun requireSound() {
        for (wallet in all("wallets")) {
            val id = wallet.text("id")
            val history = all("transactions").filter { !it.isSet("isDeleted") && it["userId"] == wallet["userId"] }
            // A deleted wallet has lost its own entries, so nothing is left to compare it with
            if (wallet.isSet("isDeleted")) continue
            val sum = history.fold(wallet.number("openingBalance")) { sum, entry -> sum + effect(entry, id) }
            assertWithMessage("Balance of ${wallet["name"]}, from its start and its entries").that(sum)
                .isEquivalentAccordingToCompareTo(wallet.number("balance"))
        }
        requireNothingIsLost()
    }

    /** Every record belongs to somebody, and what it refers to is there. */
    private fun requireNothingIsLost() {
        for (table in TABLES - "currencies") {
            for (row in all(table)) {
                val owner = row.text("userId")
                // Each restore puts one more "replaced" in front
                val isKnown = owner.replace("replaced_by_restore:", "") == this.owner || table == "categories" && owner == "default"
                assertWithMessage("Whose is this in $table: ${row.meaning}").that(isKnown).isTrue()
            }
        }
        assertWithMessage("Default currencies").that(coins.values.count { it.isSet("is_default") }).isEqualTo(1)
        assertWithMessage("Rate of the default currency").that(default!!.number("exchange_rate_to_default"))
            .isEquivalentAccordingToCompareTo(BigDecimal.ONE)

        val categories = this.categories.associateBy { it["id"] }
        for (coin in coins.values.filter { it.isSet("uses_second_rate") }) {
            assertWithMessage("Second rate in use").that(coin.number("second_rate").signum()).isEqualTo(1)
        }
        assertWithMessage("Second rate of the default currency").that(default["second_rate"]).isNull()
        for (wallet in wallets) requireThere(wallet, wallet["currency"] in coins, "its currency")
        val cards = mine("debit_cards").associateBy { it["id"] }
        for (card in cards.values) if (!card.isSet("isDeleted")) requireThere(card, wallet(card["walletId"]) != null, "its account")
        for (entry in entries) {
            requireThere(entry, entry["categoryId"] in categories, "its category")
            if (entry["parts"] != null) {
                val shares = shares(entry)
                requireThere(entry, shares.all { it.first in categories }, "the category of a part")
                assertWithMessage("Parts of ${entry.meaning}").that(shares.size).isAtLeast(2)
                assertWithMessage("Category of ${entry.meaning}").that(shares.first().first).isEqualTo(entry["categoryId"])
                assertWithMessage("Parts of ${entry.meaning}").that(shares.all { it.second.signum() > 0 }).isTrue()
                assertWithMessage("Parts of ${entry.meaning}").that(shares.map { it.second }.reduce(BigDecimal::add))
                    .isEquivalentAccordingToCompareTo(entry.number("amount"))
            }
            if (entry["type"] == "INCOME") requireThere(entry, wallet(entry["toWalletId"]) != null, "its wallet")
            val isPaidByOthers = entry["fromWalletId"] == null && entry["sharedTotal"] != null
            if (entry["type"] == "EXPENSE" && !isPaidByOthers) requireThere(entry, wallet(entry["fromWalletId"]) != null, "its wallet")
            if (entry["sharedTotal"] != null && !isPaidByOthers) {
                val lent = mine("person_debts").filter { it["expenseId"] == entry["id"] }.map { it["transactionId"] }
                val all = entries.filter { it["id"] in lent }.fold(entry.number("amount")) { sum, part -> sum + part.number("amount") }
                assertWithMessage("The parts of ${entry.meaning}").that(all).isEquivalentAccordingToCompareTo(entry.number("sharedTotal"))
            }
            entry["debitCardId"]?.let { id ->
                val card = cards[id]
                requireThere(entry, card != null, "its debit card")
                assertWithMessage("The account of the card of ${entry.meaning}").that(card!!["walletId"])
                    .isEqualTo(entry[if (entry["type"] == "INCOME") "toWalletId" else "fromWalletId"])
            }
            if (entry.isSet("debtSettled")) {
                requireThere(entry, entries.any { it["id"] == entry["relatedTransactionId"] }, "what settled it")
            }
        }
        for (transfer in entries.filter { it["type"] == "TRANSFER" }) {
            val fees = entries.filter { isFee(it) && it["relatedTransactionId"] == transfer["id"] }
            assertWithMessage("Fees of ${transfer.meaning}").that(fees.size).isAtMost(1)
        }
        for (fee in entries.filter(::isFee)) {
            val transfer = entries.firstOrNull { it["id"] == fee["relatedTransactionId"] && it["type"] == "TRANSFER" }
            requireThere(fee, transfer != null, "its transfer")
            assertWithMessage("Wallet and time of a fee").that(listOf(fee["fromWalletId"], fee["timestamp"]))
                .isEqualTo(listOf(transfer!!["fromWalletId"], transfer["timestamp"]))
        }
        for (category in categories.values) {
            val parentId = category["parentId"] ?: continue
            val parent = categories[parentId]
            requireThere(category, parent != null && parent["type"] == category["type"] && parent["parentId"] == null, "its main category")
        }
        for (budget in mine("budgets")) {
            requireThere(budget, budget["categoryId"] == "all_spending" || budget["categoryId"] in categories, "its category")
            requireThere(budget, budget["currency"] in coins, "its currency")
        }
        for (rule in mine("recurring_transactions")) requireThere(rule, rule["categoryId"] in categories, "its category")
        // It may be deleted or of an account that was changed since, but there is one to come back to
        for (rule in mine("recurring_transactions")) rule["debitCardId"]?.let { requireThere(rule, it in cards, "its debit card") }

        val debts = mine("person_debts").associateBy { it["id"] }
        for (debt in debts.values) requireThere(debt, debt["currency"] in coins, "its currency")
        for (payment in mine("debt_payments")) requireThere(payment, payment["debtId"] in debts, "its debt")
        for ((id, debt) in debts) {
            val paid = mine("debt_payments").filter { it["debtId"] == id }.fold(BigDecimal.ZERO) { sum, payment -> sum + payment.number("amount") }
            assertWithMessage("Paid back more than there was: ${debt.meaning}").that(paid).isAtMost(debt.number("amount"))
        }
        val booked = (mine("person_debts") + mine("debt_payments")).mapNotNull { it["transactionId"] }.toSet()
        for (entry in entries) if (entry["categoryId"] in DEBT_CATEGORIES) requireThere(entry, entry["id"] in booked, "its debt")

        for ((child, parent) in PARENTS) {
            val ids = all(parent).map { it["id"] to it["userId"] }.toSet()
            for (row in all(child)) requireThere(row, row[PARENT_COLUMNS.getValue(child)] to row["userId"] in ids, "its row in $parent")
        }
        val shares = all("circle_members").map { it["id"] to it["circleId"] }.toSet()
        for (payment in all("circle_payments")) requireThere(payment, payment["memberId"] to payment["circleId"] in shares, "its share")
        for (table in listOf("savings_circles", "loans", "belongings")) for (row in living(table)) requireThere(row, row["currency"] in coins, "its currency")
        val ofCircles = mine("circle_payments").map { it["transactionId"] }.toSet()
        for (entry in entries) if (entry["categoryId"] in CIRCLE_CATEGORIES) requireThere(entry, entry["id"] in ofCircles, "its circle")
        val ofLoans = (mine("loan_payments").map { it["transactionId"] } + mine("loans").map { it["receivedTransactionId"] }).toSet()
        for (entry in entries) if (entry["categoryId"] in LOAN_CATEGORIES) requireThere(entry, entry["id"] in ofLoans, "its loan")
    }

    private fun requireThere(row: Row, isThere: Boolean, what: String) =
        assertWithMessage("$what is missing for ${row.meaning}").that(isThere).isTrue()

    companion object {
        val TABLES = listOf(
            "wallets", "transactions", "categories", "currencies", "budgets", "recurring_transactions", "person_debts", "debt_payments",
            "attachments", "debit_cards", "savings_circles", "circle_members", "circle_payments", "loans", "loan_payments", "belongings",
            "belonging_values"
        )

        /** What goes and comes back with a record of another table, and the column that names it. */
        private val PARENTS = mapOf(
            "debt_payments" to "person_debts", "circle_members" to "savings_circles", "circle_payments" to "savings_circles",
            "loan_payments" to "loans", "belonging_values" to "belongings"
        )
        private val PARENT_COLUMNS = mapOf(
            "debt_payments" to "debtId", "circle_members" to "circleId", "circle_payments" to "circleId", "loan_payments" to "loanId",
            "belonging_values" to "belongingId"
        )
        private val CHANGED = setOf("updatedAt", "updated_at")

        /** What a loan says about the recurring transaction that asks for its payments. It follows from the loan, for the time zone of the moment. */
        private val WORKED_OUT = setOf("startDate", "endDate", "frequency")
        private val NUMBERS = setOf(
            "balance", "openingBalance", "goalAmount", "creditLimit", "interestRate", "lowBalance", "openingOnBill", "instalmentTotal", "amount", "destination_amount", "amount_in_default_currency", "exchange_rate",
            "exchange_rate_to_default", "sharedTotal", "previousAmount", "contribution", "borrowed", "owedAtStart", "ratePerYear", "payment", "principal",
            "interest", "extra", "quantity", "value"
        )
        private val DEBT_CATEGORIES = setOf("debt_lent", "debt_borrowed", "debt_repaid_to_me", "debt_repaid_by_me")
        private val CIRCLE_CATEGORIES = setOf("circle_paid_in", "circle_pot")
        private val LOAN_CATEGORIES = setOf("loan_received", "loan_repaid")
        val NOT_REPORTED = DEBT_CATEGORIES + CIRCLE_CATEGORIES + LOAN_CATEGORIES + setOf("adjustment_income", "adjustment_expense")

        suspend fun of(app: AppWithoutScreens): Books =
            Books(TABLES.associateWith { table -> app.rows("SELECT * FROM $table").map(::Row) }, app.owner.id())
    }
}
