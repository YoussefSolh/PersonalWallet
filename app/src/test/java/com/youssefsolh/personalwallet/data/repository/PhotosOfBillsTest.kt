package com.youssefsolh.personalwallet.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.RoomDataMaintenance
import com.youssefsolh.personalwallet.data.photos.PhotoStore
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.model.TransactionFilter
import com.youssefsolh.personalwallet.domain.sharing.FriendPart
import com.youssefsolh.personalwallet.domain.usecase.RecentlyDeletedUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedSharing
import com.youssefsolh.personalwallet.domain.usecase.Sharing
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.TestPictures
import java.io.File
import java.math.BigDecimal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** Photos on the debt of a friend: they come back with everything that can be undone, and go once nothing can. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotosOfBillsTest {

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val room = RoomWallet()
    private val store = PhotoStore(context)
    private val photos = AttachmentRepositoryImpl(context, room.database.attachmentDao(), store, PictureInbox(context), room.owner, room.runner)
    private val maintenance = RoomDataMaintenance(room.database)
    private val day = 24L * 60 * 60 * 1000

    @Before
    fun setUp() = runBlocking { room.setUp() }

    @After
    fun close() {
        room.close()
        File(context.noBackupFilesDir, "photos").deleteRecursively()
    }

    private fun friends(vararg names: String) = Sharing.PaidByMe(names.map { FriendPart(it, BigDecimal("15.00")) })

    private fun dinner(mine: String) = expense("dinner", mine).copy(sharedTotal = BigDecimal("45.00"))

    /** A dinner with Anna and Ben, with a photo on what Anna owes. */
    private suspend fun dinnerWithPhoto(): Attachment {
        room.shared.save(null, dinner("15.00"), friends("Anna", "Ben")).getOrThrow()
        val anna = room.debts.getAll().first().single { it.debt.person == "Anna" }.debt
        return photos.add(anna.id, TestPictures.source(TestPictures.jpeg(TestPictures.plain(200, 100)))).getOrThrow()
    }

    private suspend fun takeOutAnna(): SavedSharing = room.shared.save(room.stored("dinner"), dinner("30.00"), friends("Ben")).getOrThrow()

    private suspend fun requirePhoto(photo: Attachment) {
        val anna = room.debts.getAll().first().single { it.debt.person == "Anna" }.debt
        assertThat(anna.id).isEqualTo(photo.recordId)
        assertThat(anna.expenseId).isEqualTo("dinner")
        assertThat(photos.observePhotos(anna.id).first().map { it.id }).containsExactly(photo.id)
        assertThat(photos.read(photo).getOrThrow()).isNotEmpty()
    }

    /** What the app does each day. */
    private suspend fun clearAway(now: Long) {
        maintenance.clearDeleted(now)
        photos.clearAway(now)
    }

    @Test
    fun `whoever is taken out comes back with the photo`() = runBlocking<Unit> {
        val photo = dinnerWithPhoto()
        val saved = takeOutAnna()
        assertThat(room.debts.getAll().first().map { it.debt.person }).containsExactly("Ben")
        clearAway(System.currentTimeMillis() + 3 * day)
        room.shared.undo(saved).getOrThrow()
        requirePhoto(photo)
        room.assertBalances("cash" to "55.00")
    }

    @Test
    fun `a bill that moves to a wallet in another currency and back has its photos again`() = runBlocking<Unit> {
        room.addWallet("trip", "500.00", "EUR")
        val photo = dinnerWithPhoto()
        val saved = room.shared.save(room.stored("dinner"), dinner("15.00").copy(fromWalletId = "trip"), friends("Anna", "Ben")).getOrThrow()
        room.assertBalances("cash" to "100.00", "trip" to "455.00")
        room.shared.undo(saved).getOrThrow()
        requirePhoto(photo)
        room.assertBalances("cash" to "55.00", "trip" to "500.00")
    }

    @Test
    fun `whoever was taken out does not come back with the expense`() = runBlocking<Unit> {
        dinnerWithPhoto()
        takeOutAnna()
        val deleted = room.shared.delete(room.stored("dinner")).getOrThrow()!!
        room.shared.undoDelete(deleted).getOrThrow()
        assertThat(room.debts.getAll().first().map { it.debt.person }).containsExactly("Ben")
        room.assertBalances("cash" to "55.00")
    }

    @Test
    fun `after thirty days the photo and its file are gone`() = runBlocking<Unit> {
        val photo = dinnerWithPhoto()
        takeOutAnna()
        clearAway(System.currentTimeMillis() + 29 * day)
        assertThat(store.has(photo)).isTrue()
        clearAway(System.currentTimeMillis() + 31 * day)
        assertThat(store.has(photo)).isFalse()
        assertThat(photos.observePhotos(photo.recordId).first()).isEmpty()
        room.assertBalances("cash" to "55.00")
    }

    @Test
    fun `a deleted expense keeps the photos of its debts until it is deleted for good`() = runBlocking<Unit> {
        val photo = dinnerWithPhoto()
        val page = RecentlyDeletedUseCase(room.transactions, room.wallets, photos, room.list, room.shared, room.runner)
        room.shared.delete(room.stored("dinner")).getOrThrow()
        clearAway(System.currentTimeMillis() + 3 * day)
        page.putBack(setOf("dinner")).getOrThrow()
        requirePhoto(photo)

        room.shared.delete(room.stored("dinner")).getOrThrow()
        page.deleteForGood(setOf("dinner")).getOrThrow()
        assertThat(store.has(photo)).isFalse()
        assertThat(room.transactions.search(TransactionFilter(deletedSince = 0L)).first()).isEmpty()
    }
}
