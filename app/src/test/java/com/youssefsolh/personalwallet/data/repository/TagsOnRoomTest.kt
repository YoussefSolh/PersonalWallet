package com.youssefsolh.personalwallet.data.repository

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.model.BackupData
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.usecase.ChangeTagUseCase
import com.youssefsolh.personalwallet.domain.usecase.RecentlyDeletedUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.util.BackupFormat
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.transfer
import com.youssefsolh.personalwallet.testutil.photosOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal

/** Tags in a real database: renaming, joining and deleting them, and what happens to them on every other way. */
@RunWith(RobolectricTestRunner::class)
class TagsOnRoomTest {

    private val room = RoomWallet()
    private val tags = TagRepositoryImpl(room.database.tagDao(), room.owner)
    private val change = ChangeTagUseCase(tags, room.runner)

    @Before
    fun setUp() = runBlocking<Unit> {
        room.setUp()
        room.add(expense("hotel", "50.00", time = 1_000).copy(tags = listOf("Trip", "Rome"))).getOrThrow()
        room.add(expense("train", "20.00", time = 2_000).copy(tags = listOf("Trip"))).getOrThrow()
        room.add(expense("lunch", "5.00", time = 3_000).copy(tags = listOf("Work"))).getOrThrow()
        room.add(expense("milk", "2.00", time = 4_000)).getOrThrow()
        room.add(transfer("cash back", "30.00", time = 5_000).copy(tags = listOf("Trip"))).getOrThrow()
    }

    @After
    fun close() = room.close()

    private suspend fun inUse() = tags.observeTags().first().associate { it.name to it.uses }
    private suspend fun tagsOf(id: String) = room.stored(id).tags
    private suspend fun tagged(tag: String) = room.transactions.search(TransactionFilter(tagSpellings = setOf(tag))).first().map { it.id }

    @Test
    fun `the tags in use, the latest first, without those of deleted transactions`() = runBlocking<Unit> {
        assertThat(inUse()).containsExactly("Trip", 3, "Work", 1, "Rome", 1).inOrder()
        room.delete(room.stored("lunch")).getOrThrow()
        assertThat(inUse()).containsExactly("Trip", 3, "Rome", 1).inOrder()
    }

    @Test
    fun `renaming changes every transaction, and undoing puts all of them back`() = runBlocking<Unit> {
        val changes = change.rename("trip", " Holiday  2027 ").getOrThrow()
        assertThat(changes).hasSize(3)
        assertThat(tagsOf("hotel")).containsExactly("Holiday 2027", "Rome").inOrder()
        assertThat(tagged("Holiday 2027")).containsExactly("cash back", "train", "hotel").inOrder()
        assertThat(tagged("Trip")).isEmpty()
        room.assertBalances("cash" to "53.00", "bank" to "970.00")

        change.undo(changes).getOrThrow()
        assertThat(inUse()).containsExactly("Trip", 3, "Work", 1, "Rome", 1)
        assertThat(tagsOf("hotel")).containsExactly("Trip", "Rome").inOrder()
    }

    @Test
    fun `the name of another tag joins the two, and undoing parts them again`() = runBlocking<Unit> {
        val changes = change.rename("Trip", "ROME").getOrThrow()
        // Written as the one that was there
        assertThat(inUse()).containsExactly("Rome", 3, "Work", 1)
        assertThat(tagsOf("hotel")).containsExactly("Rome")

        change.undo(changes).getOrThrow()
        assertThat(inUse()).containsExactly("Trip", 3, "Work", 1, "Rome", 1)
        assertThat(tagsOf("hotel")).containsExactly("Trip", "Rome").inOrder()
    }

    @Test
    fun `only the capitals can be changed as well`() = runBlocking<Unit> {
        assertThat(change.rename("Trip", "TRIP").getOrThrow()).hasSize(3)
        assertThat(inUse().keys).contains("TRIP")
    }

    @Test
    fun `deleting a tag keeps the transactions`() = runBlocking<Unit> {
        val changes = change.delete("Trip").getOrThrow()
        assertThat(inUse()).containsExactly("Work", 1, "Rome", 1)
        assertThat(tagsOf("train")).isEmpty()
        room.assertBalances("cash" to "53.00", "bank" to "970.00")
        change.undo(changes).getOrThrow()
        assertThat(tagsOf("train")).containsExactly("Trip")
    }

    @Test
    fun `undoing leaves alone what has got other tags since`() = runBlocking<Unit> {
        val changes = change.delete("Trip").getOrThrow()
        room.update(room.stored("train"), room.stored("train").copy(tags = listOf("Work"))).getOrThrow()
        change.undo(changes).getOrThrow()
        assertThat(tagsOf("train")).containsExactly("Work")
        assertThat(tagsOf("hotel")).containsExactly("Trip", "Rome")
    }

    @Test
    fun `an empty name or a tag that is gone changes nothing`() = runBlocking<Unit> {
        assertThat(change.rename("Trip", " , ").isFailure).isTrue()
        assertThat(change.rename("Nothing", "Something").getOrThrow()).isEmpty()
        assertThat(inUse()).containsExactly("Trip", 3, "Work", 1, "Rome", 1)
    }

    @Test
    fun `a deleted transaction gets the new name too, and is kept no longer than before`() = runBlocking<Unit> {
        room.delete(room.stored("train")).getOrThrow()
        val deletedAt = room.transactions.getDeletedTransactionById("train")!!.updatedAt
        Thread.sleep(5)
        change.rename("Trip", "Holiday").getOrThrow()
        val deleted = room.transactions.getDeletedTransactionById("train")!!
        assertThat(deleted.tags).containsExactly("Holiday")
        assertThat(deleted.updatedAt).isEqualTo(deletedAt)

        val recentlyDeleted = RecentlyDeletedUseCase(room.transactions, room.wallets, photosOf(), room.list, room.undoDelete, room.runner)
        assertThat(recentlyDeleted.putBack(setOf("train")).getOrThrow()).isEqualTo(0)
        assertThat(tagsOf("train")).containsExactly("Holiday")
        room.assertBalances("cash" to "53.00", "bank" to "970.00")
    }

    @Test
    fun `tags stay when a transaction is changed, ticked, deleted and brought back`() = runBlocking<Unit> {
        val before = room.stored("hotel")
        room.update(before, before.copy(amount = BigDecimal("60.00"), tags = listOf("Trip"))).getOrThrow()
        assertThat(tagsOf("hotel")).containsExactly("Trip")
        room.undoSaved(SavedEntry(room.stored("hotel"), previous = before)).getOrThrow()
        assertThat(tagsOf("hotel")).containsExactly("Trip", "Rome").inOrder()

        room.transactions.setChecked(listOf("hotel"), true)
        val deletion = room.delete(room.stored("hotel")).getOrThrow()!!
        room.undoDelete(deletion).getOrThrow()
        assertThat(tagsOf("hotel")).containsExactly("Trip", "Rome").inOrder()
        assertThat(room.stored("hotel").isChecked).isTrue()
    }

    @Test
    fun `a page of a tag finds every way it is written, in one wallet or in all`() = runBlocking<Unit> {
        room.database.transactionDao().insertTransaction(expense("taxi", "1.00", time = 9_000).copy(tags = listOf("trip")).toEntity(RoomWallet.OWNER))
        val trip = tags.observeTags().first().first { it.name == "Trip" }
        assertThat(trip.uses).isEqualTo(4)
        assertThat(trip.spellings).containsExactly("Trip", "trip")
        val filter = TransactionFilter(tagSpellings = trip.spellings)
        assertThat(room.transactions.search(filter).first().map { it.id }).containsExactly("taxi", "cash back", "train", "hotel").inOrder()
        assertThat(room.transactions.search(filter.copy(walletId = "bank")).first().map { it.id }).containsExactly("cash back")
        assertThat(room.transactions.search(filter, limit = 2).first()).hasSize(2)
        val sums = room.sum(filter).first()
        assertThat(sums.moneyOut).isEqualTo(BigDecimal("71.00"))
        assertThat(sums.moved).isEqualTo(BigDecimal("30.00"))
    }

    @Test
    fun `a tag is not found by a part of it, but by the search`() = runBlocking<Unit> {
        room.add(expense("museum", "9.00").copy(tags = listOf("Trip to Málaga"), description = "")).getOrThrow()
        assertThat(tagged("Trip")).doesNotContain("museum")
        fun search(text: String) = runBlocking { room.transactions.search(TransactionFilter(text = text)).first().map { it.id } }
        assertThat(search("malaga")).containsExactly("museum")
        assertThat(search("#TRIP")).containsExactly("cash back", "train", "hotel", "museum")
        assertThat(search("trip rome")).isEmpty()
    }

    @Test
    fun `a backup keeps them within the limits`() = runBlocking<Unit> {
        val many = (1..30).map { "tag $it" } + "x".repeat(500)
        val stored = room.stored("hotel")
        val backup = BackupData(wallets = emptyList(), transactions = listOf(stored, stored.copy(id = "odd", tags = many)), categories = emptyList())
        val read = BackupFormat.decode(BackupFormat.encode(backup)).transactions
        assertThat(read.first().tags).containsExactly("Trip", "Rome").inOrder()
        assertThat(read.last().tags).hasSize(10)
    }
}
