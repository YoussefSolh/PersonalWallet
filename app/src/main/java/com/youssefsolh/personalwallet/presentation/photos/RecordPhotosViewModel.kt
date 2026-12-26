package com.youssefsolh.personalwallet.presentation.photos

import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.photos.PictureReducer
import com.youssefsolh.personalwallet.data.photos.orStorageFull
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.receipt.PictureContents
import com.youssefsolh.personalwallet.domain.receipt.PictureReader
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.repository.PictureSource
import com.youssefsolh.personalwallet.domain.util.resultOf
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * The photos of one record, for [RecordPhotos].
 *
 * What is begun here is also finished when the screen is closed meanwhile: a photo that is still
 * being made small belongs to the entry that was saved in that moment.
 */
@HiltViewModel(assistedFactory = RecordPhotosViewModel.Factory::class)
class RecordPhotosViewModel @AssistedInject constructor(
    @Assisted private val recordId: String,
    private val attachments: AttachmentRepository,
    private val inbox: PictureInbox,
    private val afterClosing: AfterClosing,
    private val pictureReader: PictureReader,
    private val savedState: SavedStateHandle
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(recordId: String): RecordPhotosViewModel
    }

    /** All of it in one place, so that the screen never shows a step in between. */
    private data class Known(
        /** What the database reports. Null until it has answered. */
        val stored: List<Attachment>? = null,
        /** New ones, or ones that are back again, which it has not reported yet. */
        val added: List<Attachment> = emptyList(),
        /** They can be brought back, the last one first. */
        val deleted: List<Attachment> = emptyList(),
        val adding: Int = 0,
        val message: UiText? = null
    ) {
        fun report(photos: List<Attachment>): Known {
            val reported = photos.map { it.id }.toSet()
            return copy(stored = photos, added = added.filterNot { it.id in reported })
        }

        fun toUiState(): RecordPhotosUiState {
            val gone = deleted.map { it.id }.toSet()
            val photos = (stored.orEmpty() + added).distinctBy { it.id }.filterNot { it.id in gone }.sortedBy { it.createdAt }
            return RecordPhotosUiState(
                photos = photos,
                adding = adding,
                canUndo = deleted.isNotEmpty() && photos.size + adding < AttachmentRepository.MAX_PER_RECORD,
                message = message,
                isLoading = stored == null
            )
        }
    }

    private val known = MutableStateFlow(Known())

    val uiState: StateFlow<RecordPhotosUiState> = channelFlow {
        launch {
            attachments.observePhotos(recordId)
                .catch { emit(emptyList()) }
                .collect { photos -> known.update { it.report(photos) } }
        }
        known.collect { send(it.toUiState()) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_WATCHING_MILLIS), RecordPhotosUiState())

    private val _newPhotos = Channel<Attachment>(Channel.UNLIMITED)

    /** Each photo that was just added, once: for a form that looks at what is on it, see [contentsOf]. */
    val newPhotos: Flow<Attachment> = _newPhotos.receiveAsFlow()

    private val work = SupervisorJob(afterClosing.scope.coroutineContext[Job])
    private val workScope = CoroutineScope(afterClosing.scope.coroutineContext + work)
    private val deleting = Mutex()
    private var isClosed = false

    /**
     * Android asks for the state of a screen when the app goes to the background. From then on it can
     * close the screen and bring it back later, and only [onShown] tells that it did not.
     */
    private var mayComeBack = false

    init {
        savedState.setSavedStateProvider(BACKGROUND) {
            mayComeBack = true
            Bundle.EMPTY
        }
    }

    fun onShown() {
        mayComeBack = false
    }

    /** Returns the address the camera app is to write to, or null when there can't be one. */
    fun prepareShot(): Uri? {
        discardShot()
        return try {
            val shot = inbox.prepareShot()
            savedState[SHOT] = shot
            inbox.addressOf(shot)
        } catch (e: IOException) {
            tell(e.orStorageFull().toUiText(R.string.photos_add_failed))
            null
        }
    }

    /** The camera app is closed again. [taken] is false when the user went back without a picture. */
    fun onShotTaken(taken: Boolean) {
        if (!taken) return discardShot()
        val shot = savedState.remove<String>(SHOT) ?: return
        try {
            add(inbox.take(shot))
        } catch (e: IOException) {
            Log.w(TAG, "The picture from the camera is not there", e)
            tell(uiText(R.string.photos_add_failed))
        }
    }

    fun onNoCamera() {
        discardShot()
        tell(uiText(R.string.photos_no_camera))
    }

    private fun discardShot() {
        savedState.remove<String>(SHOT)?.let(inbox::discard)
    }

    fun onPicked(picture: Uri) = add(inbox.picked(picture))

    private fun add(picture: PictureSource) {
        known.update { it.copy(adding = it.adding + 1, message = null) }
        workScope.launch {
            attachments.add(recordId, picture).fold(
                onSuccess = { photo ->
                    known.update { it.copy(adding = it.adding - 1, added = if (photo in it.stored.orEmpty()) it.added else it.added + photo) }
                    _newPhotos.trySend(photo)
                },
                onFailure = { e ->
                    Log.w(TAG, "Adding a photo failed", e)
                    known.update { it.copy(adding = it.adding - 1, message = e.toUiText(R.string.photos_add_failed)) }
                    if (isClosed) afterClosing.tell(uiText(R.string.photos_add_failed_closed))
                }
            )
        }
    }

    fun delete(photo: Attachment) {
        if (photo in known.value.deleted) return
        known.update { it.copy(deleted = it.deleted + photo, message = null) }
        change(R.string.photos_delete_failed, { attachments.delete(photo) }) { it.copy(deleted = it.deleted - photo) }
    }

    fun undoDelete() {
        val photo = known.value.deleted.lastOrNull() ?: return
        known.update { it.copy(deleted = it.deleted - photo, added = it.added + photo, message = null) }
        change(R.string.photos_undo_failed, { attachments.undoDelete(photo) }) {
            it.copy(deleted = it.deleted + photo, added = it.added - photo)
        }
    }

    /** One after the other, so that a deletion is through before it is undone. [takeBack] is for when it fails. */
    private fun change(@StringRes failure: Int, work: suspend () -> Result<Unit>, takeBack: (Known) -> Known) {
        workScope.launch {
            deleting.withLock { work() }.onFailure { e ->
                Log.w(TAG, "Deleting a photo or undoing it failed", e)
                known.update { takeBack(it).copy(message = e.toUiText(failure)) }
            }
        }
    }

    private fun tell(message: UiText) = known.update { it.copy(message = message) }

    /** The picture, reduced to about [shortSide] pixels for a preview. Null when it is missing or damaged. */
    suspend fun load(photo: Attachment, shortSide: Int = Int.MAX_VALUE): ImageBitmap? {
        val jpeg = attachments.read(photo).getOrNull() ?: return null
        return withContext(Dispatchers.Default) { PictureReducer.decode(jpeg, shortSide)?.asImageBitmap() }
    }

    /** What can be read on a photo. Nothing when it is missing or damaged. */
    suspend fun contentsOf(photo: Attachment): PictureContents =
        attachments.read(photo).getOrNull()?.let { pictureReader.read(it) } ?: PictureContents()

    override fun onCleared() {
        isClosed = true
        val isClosedForGood = !mayComeBack
        if (isClosedForGood) discardShot()
        afterClosing.scope.launch {
            work.complete()
            work.join()
            resultOf {
                attachments.finishDeleting(known.value.deleted)
                if (isClosedForGood) attachments.discardUnsaved(recordId)
            }.onFailure { Log.w(TAG, "Clearing away photos failed. It is tried again when the app starts", it) }
        }
    }

    private companion object {
        const val TAG = "RecordPhotosViewModel"
        const val KEEP_WATCHING_MILLIS = 5_000L

        /** In the saved state: the picture that is awaited from the camera app. */
        const val SHOT = "shot"
        const val BACKGROUND = "background"
    }
}

data class RecordPhotosUiState(
    val photos: List<Attachment> = emptyList(),
    /** How many pictures are just being made small and encrypted. */
    val adding: Int = 0,
    val canUndo: Boolean = false,
    val message: UiText? = null,
    val isLoading: Boolean = true
) {
    val hasRoom: Boolean get() = photos.size + adding < AttachmentRepository.MAX_PER_RECORD
}
