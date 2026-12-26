package com.youssefsolh.personalwallet.presentation.photos

import android.annotation.SuppressLint
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** On Robolectric for its Bundle, which holds the state of a screen that Android closed. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecordPhotosViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val attachments = FakeAttachments()
    private val toldLater = mutableListOf<UiText>()
    private val address: Uri = mockk()
    private val picture: PictureSource = mockk(relaxed = true)
    private val inbox: PictureInbox = mockk(relaxed = true) {
        every { prepareShot() } returns "shot.jpg"
        every { addressOf("shot.jpg") } returns address
        every { take(any()) } returns picture
        every { picked(any()) } returns picture
    }
    private val afterClosing = AfterClosing(CoroutineScope(dispatcher)) { toldLater += it }

    /** Holds what it is given in memory, and can be made to wait or to fail. */
    private class FakeAttachments : AttachmentRepository {
        val stored = MutableStateFlow(emptyList<Attachment>())

        /** The database tells of a change a moment later. While this is set, it has not told yet. */
        var isSilent = false
        val calls = mutableListOf<String>()
        var addingWaitsFor: CompletableDeferred<Unit>? = null
        var failure: Exception? = null
        private var next = 1

        private fun <T> result(value: () -> T): Result<T> = failure?.let { Result.failure(it) } ?: Result.success(value())

        override fun observePhotos(recordId: String) = stored.filterNot { isSilent }.map { all -> all.filter { it.recordId == recordId } }
        override fun observeRecordsWithPhotos() = stored.map { all -> all.map { it.recordId }.toSet() }
        override suspend fun add(recordId: String, picture: PictureSource): Result<Attachment> {
            addingWaitsFor?.await()
            return result { photo("new ${next++}", recordId).also { photo -> stored.update { it + photo } } }.also { calls += "added" }
        }
        override suspend fun read(photo: Attachment): Result<ByteArray> = result { ByteArray(0) }
        override suspend fun delete(photo: Attachment): Result<Unit> =
            result { stored.update { it - photo } }.also { calls += "deleted ${photo.id}" }
        override suspend fun undoDelete(photo: Attachment): Result<Unit> =
            result { stored.update { all -> (all + photo).sortedBy { it.createdAt } } }.also { calls += "brought back ${photo.id}" }
        override suspend fun finishDeleting(photos: List<Attachment>) { calls += "gone for good ${photos.map { it.id }}" }
        override suspend fun discardUnsaved(recordId: String) { calls += "closed $recordId" }
        override suspend fun countMissing() = 0
        override suspend fun clearAway(now: Long) = Unit
    }

    private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
        RecordPhotosViewModel("t", attachments, inbox, afterClosing, { PictureContents(listOf("a code")) }, savedState)

    private fun RecordPhotosViewModel.close() = ViewModelStore().also { it.put("photos", this) }.clear()

    /** Android closes the app while another one is in front, and the user comes back. */
    @SuppressLint("RestrictedApi")
    private fun SavedStateHandle.afterProcessDeath(): SavedStateHandle =
        SavedStateHandle.createHandle(savedStateProvider().saveState(), null)

    /** While somebody looks at the screen. */
    private fun TestScope.watch(viewModel: RecordPhotosViewModel) = backgroundScope.launch(dispatcher) { viewModel.uiState.collect {} }

    private val RecordPhotosViewModel.state get() = uiState.value

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the photos of the record are shown, and no others`() = runTest(dispatcher) {
        attachments.stored.value = listOf(photo("a"), photo("b", recordId = "u"))
        val viewModel = viewModel()
        assertThat(viewModel.state.isLoading).isTrue()
        watch(viewModel)
        assertThat(viewModel.state).isEqualTo(RecordPhotosUiState(photos = listOf(photo("a")), isLoading = false))
    }

    @Test
    fun `each new photo is there to be read once, and those from before are not`() = runTest(dispatcher) {
        attachments.stored.value = listOf(photo("a"))
        val viewModel = viewModel()
        watch(viewModel)
        val new = mutableListOf<Attachment>()
        backgroundScope.launch(dispatcher) { viewModel.newPhotos.collect { new += it } }
        assertThat(new).isEmpty()

        viewModel.onPicked(address)
        assertThat(new.map { it.id }).containsExactly("new 1")
        assertThat(viewModel.contentsOf(new.single()).codes).containsExactly("a code")

        attachments.failure = IOException("gone")
        assertThat(viewModel.contentsOf(new.single())).isEqualTo(PictureContents())
    }

    @Test
    fun `a chosen picture takes its place at once and is added when it is ready`() = runTest(dispatcher) {
        attachments.stored.value = List(4) { photo("$it") }
        val ready = CompletableDeferred<Unit>().also { attachments.addingWaitsFor = it }
        val viewModel = viewModel()
        watch(viewModel)

        viewModel.onPicked(address)
        assertThat(viewModel.state.adding).isEqualTo(1)
        assertThat(viewModel.state.hasRoom).isFalse()

        ready.complete(Unit)
        assertThat(viewModel.state.adding).isEqualTo(0)
        assertThat(viewModel.state.photos).hasSize(5)
    }

    /** Otherwise the new photo would be gone again for a moment, and everything below it would jump. */
    @Test
    fun `a photo stays in its place until the database tells of it`() = runTest(dispatcher) {
        val viewModel = viewModel()
        val seen = mutableListOf<Int>()
        backgroundScope.launch(dispatcher) { viewModel.uiState.collect { if (!it.isLoading) seen += it.photos.size + it.adding } }

        attachments.isSilent = true
        viewModel.onPicked(address)
        assertThat(viewModel.state.photos.map { it.id }).containsExactly("new 1")
        viewModel.delete(viewModel.state.photos.single())
        viewModel.undoDelete()
        assertThat(viewModel.state.photos.map { it.id }).containsExactly("new 1")

        attachments.isSilent = false
        attachments.stored.update { it + photo("another") }
        assertThat(viewModel.state.photos.map { it.id }).containsExactly("new 1", "another")
        assertThat(seen.filterIndexed { index, count -> index == 0 || seen[index - 1] != count }).containsExactly(0, 1, 0, 1, 2).inOrder()
    }

    @Test
    fun `what went wrong is said, and gone with the next try`() = runTest(dispatcher) {
        val viewModel = viewModel()
        watch(viewModel)
        attachments.failure = DomainException(DomainError.STORAGE_FULL)
        viewModel.onPicked(address)
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.error_storage_full))
        attachments.failure = IOException("read failed")
        viewModel.onPicked(address)
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.photos_add_failed))
        assertThat(viewModel.state.adding).isEqualTo(0)

        attachments.failure = null
        viewModel.onPicked(address)
        assertThat(viewModel.state.message).isNull()
        assertThat(toldLater).isEmpty()
    }

    // ---- The camera

    @Test
    fun `a picture from the camera is added, a cancelled one is thrown away`() = runTest(dispatcher) {
        val viewModel = viewModel()
        watch(viewModel)
        assertThat(viewModel.prepareShot()).isEqualTo(address)
        viewModel.onShotTaken(false)
        verify(exactly = 1) { inbox.discard("shot.jpg") }
        assertThat(viewModel.state.photos).isEmpty()

        viewModel.prepareShot()
        viewModel.onShotTaken(true)
        verify(exactly = 1) { inbox.take("shot.jpg") }
        assertThat(viewModel.state.photos).hasSize(1)
        // The answer to a question nobody asked
        viewModel.onShotTaken(true)
        assertThat(viewModel.state.photos).hasSize(1)
    }

    @Test
    fun `a camera app that says yes and brings nothing ends in a message`() = runTest(dispatcher) {
        every { inbox.take(any()) } throws IOException("No such file")
        val viewModel = viewModel()
        watch(viewModel)
        viewModel.prepareShot()
        viewModel.onShotTaken(true)
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.photos_add_failed))
        assertThat(viewModel.state.adding).isEqualTo(0)
    }

    @Test
    fun `without a camera app nothing is left behind`() = runTest(dispatcher) {
        val viewModel = viewModel()
        watch(viewModel)
        viewModel.prepareShot()
        viewModel.onNoCamera()
        verify(exactly = 1) { inbox.discard("shot.jpg") }
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.photos_no_camera))
    }

    @Test
    fun `without room on the phone the camera is not opened`() = runTest(dispatcher) {
        every { inbox.prepareShot() } throws IOException("open failed: ENOSPC (No space left on device)")
        val viewModel = viewModel()
        watch(viewModel)
        assertThat(viewModel.prepareShot()).isNull()
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.error_storage_full))
    }

    /** Phones with little memory do this most of the time. */
    @Test
    fun `when Android closes the app behind the camera, the picture still arrives`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        attachments.stored.value = listOf(photo("added before"))
        val before = viewModel(savedState)
        watch(before)
        before.onShown()
        before.prepareShot()
        val saved = savedState.afterProcessDeath()
        // With "Don't keep activities" the screen is closed in good order, although it comes back
        before.close()

        verify(exactly = 0) { inbox.discard(any()) }
        assertThat(attachments.calls).containsNoneOf("closed t", "gone for good [added before]")

        val after = viewModel(saved)
        watch(after)
        after.onShotTaken(true)
        verify(exactly = 1) { inbox.take("shot.jpg") }
        assertThat(after.state.photos.map { it.id }).containsExactly("added before", "new 1").inOrder()
    }

    // ---- Deleting

    @Test
    fun `a deleted photo is gone at once and can be brought back`() = runTest(dispatcher) {
        val photos = List(3) { photo("$it", createdAt = it.toLong()) }
        attachments.stored.value = photos
        val viewModel = viewModel()
        watch(viewModel)

        viewModel.delete(photos[0])
        viewModel.delete(photos[2])
        viewModel.delete(photos[2])
        assertThat(viewModel.state.photos).containsExactly(photos[1])
        assertThat(viewModel.state.canUndo).isTrue()

        viewModel.undoDelete()
        assertThat(viewModel.state.photos).containsExactly(photos[1], photos[2]).inOrder()
        viewModel.undoDelete()
        assertThat(viewModel.state.photos).isEqualTo(photos)
        assertThat(viewModel.state.canUndo).isFalse()
        viewModel.undoDelete()
        assertThat(attachments.calls).containsExactly("deleted 0", "deleted 2", "brought back 2", "brought back 0").inOrder()
    }

    @Test
    fun `a photo that can not be deleted is shown again`() = runTest(dispatcher) {
        attachments.stored.value = listOf(photo("a"))
        val viewModel = viewModel()
        watch(viewModel)
        attachments.failure = IllegalStateException("database is locked")
        viewModel.delete(photo("a"))
        assertThat(viewModel.state.photos).containsExactly(photo("a"))
        assertThat(viewModel.state.canUndo).isFalse()
        assertThat(viewModel.state.message).isEqualTo(UiText.Resource(R.string.photos_delete_failed))
    }

    @Test
    fun `when its place is taken, a deleted photo is not offered again`() = runTest(dispatcher) {
        attachments.stored.value = List(5) { photo("$it") }
        val viewModel = viewModel()
        watch(viewModel)
        viewModel.delete(photo("0"))
        assertThat(viewModel.state.canUndo).isTrue()
        viewModel.onPicked(address)
        assertThat(viewModel.state.canUndo).isFalse()
        viewModel.delete(photo("1"))
        assertThat(viewModel.state.canUndo).isTrue()
    }

    // ---- Closing the screen

    @Test
    fun `closing the screen throws away what was not saved and what was deleted`() = runTest(dispatcher) {
        attachments.stored.value = listOf(photo("a"), photo("b"))
        val viewModel = viewModel()
        watch(viewModel)
        viewModel.prepareShot()
        viewModel.delete(photo("a"))
        viewModel.close()
        verify(exactly = 1) { inbox.discard("shot.jpg") }
        assertThat(attachments.calls).containsExactly("deleted a", "gone for good [a]", "closed t").inOrder()
    }

    @Test
    fun `a photo that is still being added when the entry is saved is not lost`() = runTest(dispatcher) {
        val ready = CompletableDeferred<Unit>().also { attachments.addingWaitsFor = it }
        val viewModel = viewModel()
        watch(viewModel)
        viewModel.onPicked(address)
        viewModel.close()
        assertThat(attachments.calls).isEmpty()

        ready.complete(Unit)
        assertThat(attachments.calls).containsExactly("added", "gone for good []", "closed t").inOrder()
        assertThat(toldLater).isEmpty()
    }

    @Test
    fun `if that photo can not be added, it is said on the next screen`() = runTest(dispatcher) {
        val ready = CompletableDeferred<Unit>().also { attachments.addingWaitsFor = it }
        val viewModel = viewModel()
        watch(viewModel)
        viewModel.onPicked(address)
        viewModel.close()
        attachments.failure = DomainException(DomainError.STORAGE_FULL)
        ready.complete(Unit)
        assertThat(toldLater).containsExactly(UiText.Resource(R.string.photos_add_failed_closed))
    }

    @Test
    fun `back in front, leaving the form is leaving it again`() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        val viewModel = viewModel(savedState)
        savedState.afterProcessDeath()
        viewModel.onShown()
        viewModel.close()
        assertThat(attachments.calls).contains("closed t")
    }
}

private fun photo(id: String, recordId: String = "t", createdAt: Long = 1L) =
    Attachment(id, recordId, fileName = "$id.photo", fileKey = "key", checksum = "sum", size = 1L, createdAt = createdAt)
