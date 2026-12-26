package com.youssefsolh.personalwallet.longuse

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import kotlinx.coroutines.flow.first
import java.math.BigDecimal
// Comparing with the bank, and what was deleted lately

/** Ticks what is found at the bank, one by one or all at once, and books what is left over. */
suspend fun Person.lookAtTheBank() {
    if (books().entries.isEmpty()) write(TransactionType.EXPENSE)
    val books = books()
    val wallet = books.everyday().pick() ?: return
    val id = wallet.text("id")
    val here = books.entriesOf(id)
    when (random.nextInt(4)) {
        0 -> {
            note("all of ${wallet["name"]} is there")
            val ticked = expect { app.compare.tickAll(id, clock.now) }!!
            // Nothing can be there that is still to come
            val open = here.filter { !it.isSet("isChecked") && dayOf(it.time("timestamp")) <= dayOf(clock.now) }
            assertThat(ticked).containsExactlyElementsIn(open.map { it["id"] })
            mayTakeBack(books) { app.compare.untick(ticked) }
        }
        1 -> {
            val coin = wallet.text("currency")
            val difference = anyAmount(books.decimals(coin)).let { if (oneIn(2)) it else it.negate() }
            note("$difference $coin left over in ${wallet["name"]}")
            val changes = mapOf(id to difference)
            val booked = expect(books.refusesAmount(difference.abs(), coin, changes), changes) {
                app.compare.adjust(id, difference, app.compare.observe(id, clock.now).first()!!.amount, clock.now)
            } ?: return
            assertThat(books().entry(booked.id).isSet("isChecked")).isTrue()
            offerUndo(booked.id, books, previous = null)
        }
        else -> {
            val entry = here.pick() ?: return
            val isFound = !entry.isSet("isChecked")
            note("${entry["type"]} ${entry["amount"]} in ${wallet["name"]} " + if (isFound) "is there" else "is not there after all")
            expect { app.compare.tick(entry.text("id"), isFound) }
            assertThat(books().entry(entry.text("id")).isSet("isChecked")).isEqualTo(isFound)
        }
    }
}

/** From the page with what was deleted lately: one or several at once. */
suspend fun Person.putBack() {
    suspend fun offered() = app.recentlyDeleted.observe(clock.now).first().entries
    pickOrMake(::offered) { deleteEntry() } ?: return
    val before = books()
    val rows = before.mine("transactions").associateBy { it.text("id") }
    fun settledDebt(id: String): String? = rows.getValue(id).takeIf { it["categoryId"] == SystemCategories.SETTLEMENT }?.get("relatedTransactionId")
    // Only one of several that have settled the same debt can come back, and which one is of no interest here
    val chosen = offered().shuffled(random).take(random.nextInt(1, 5)).distinctBy { settledDebt(it.id) ?: it.id }
    note(chosen.joinToString { entry -> rows.getValue(entry.id).let { "${it["type"]} ${it["amount"]}" } + if (entry.fee != null) " with a fee" else "" })

    // What settled a debt can only come back while that is open, or comes back as well
    val (coming, staying) = chosen.partition { entry ->
        val debtId = settledDebt(entry.id) ?: return@partition true
        val debt = before.entries.firstOrNull { it["id"] == debtId }
        if (debt == null) chosen.any { it.id == debtId } else debt.isSet("isDebt") && !debt.isSet("debtSettled")
    }
    val returning = coming.flatMap { listOfNotNull(it.id, it.fee?.id) + before.deletedWithBill(it.id) }.map(rows::getValue)
        // What a friend has paid back into a wallet that is gone went with that
        .filter { it["categoryId"] !in SystemCategories.personDebtIds || before.wallet(it["fromWalletId"] ?: it["toWalletId"]) != null }
    val changes = before.wallets.associate { wallet ->
        val id = wallet.text("id")
        id to returning.fold(BigDecimal.ZERO) { sum, row -> sum + before.effect(row, id) }
    }
    val refusal = before.refusesAmount(BigDecimal.ZERO, before.default!!.text("code"), changes)
    val stayed = expect(refusal, changes) { app.recentlyDeleted.putBack(chosen.map { it.id }.toSet()) } ?: return
    assertWithMessage("Those that have to stay").that(stayed).isEqualTo(staying.size)
    val after = books()
    assertThat(after.entries.map { it["id"] }).containsExactlyElementsIn(before.entries.map { it["id"] } + returning.map { it["id"] })
    for (entry in coming) settledDebt(entry.id)?.let { assertThat(after.entry(it).isSet("debtSettled")).isTrue() }
}

/** Some of them, or those that can't be put back any more. Nobody can see any difference elsewhere. */
suspend fun Person.deleteForGood() {
    if (app.recentlyDeleted.observe(clock.now).first().entries.isEmpty()) {
        deleteEntry()
        note("; ")
    }
    val page = app.recentlyDeleted.observe(clock.now).first()
    val ids = if (oneIn(3)) page.lostIds.toSet() else page.entries.shuffled(random).take(random.nextInt(1, 5)).map { it.id }.toSet()
    note("${ids.size} of ${page.entries.size + page.lostIds.size}")
    if (ids.isEmpty()) return
    val before = books()
    expect { app.recentlyDeleted.deleteForGood(ids) }
    val after = books()
    before.requireSame(after, "Deleting for good")
    // Deleted at the same moment as its transfer, also where the page can't offer it any more because its wallet is gone
    val rows = before.mine("transactions").associateBy { it["id"] }
    val fees = rows.values.filter { before.isFee(it) && it.isSet("isDeleted") && it["relatedTransactionId"] in ids && rows[it["relatedTransactionId"]]?.get("updatedAt") == it["updatedAt"] }
        .map { it["id"] }
    val ofBills = ids.flatMap(before::deletedWithBill).toSet()
    assertThat(after.all("transactions").map { it["id"] })
        .containsExactlyElementsIn(before.all("transactions").map { it["id"] } - ids - fees.toSet() - ofBills)
}
