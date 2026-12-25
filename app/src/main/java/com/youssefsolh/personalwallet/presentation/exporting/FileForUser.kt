package com.youssefsolh.personalwallet.presentation.exporting

import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.exporting.ExportFolder
import com.youssefsolh.personalwallet.presentation.photos.AfterClosing
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.toUiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/**
 * A file that a screen has made for the user, until it is saved or sent. It waits in the app's private
 * folder, and goes when the screen is closed. Only one that was sent stays for a day, because the
 * other app may still be reading it.
 *
 * It is known again when Android closes the app in the background: while a place for the file is
 * chosen, another app is in front.
 */
class FileForUser(
    private val folder: ExportFolder,
    private val afterClosing: AfterClosing,
    private val savedState: SavedStateHandle
) {
    private var path: String?
        get() = savedState[PATH]
        set(value) {
            savedState[PATH] = value
        }
    private var wasSent: Boolean
        get() = savedState[SENT] ?: false
        set(value) {
            savedState[SENT] = value
        }

    private var saving: Job? = null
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

    /** Whether one was made. It can be gone by now, see [find]. */
    val wasMade: Boolean get() = path != null

    fun keep(file: File) {
        path = folder.pathOf(file)
        wasSent = false
    }

    /** Null when it is gone: it waits for a day, and the phone can clear it away when it needs room. */
    fun find(): File? = path?.let(folder::find).also { if (it == null) path = null }

    /**
     * Puts a copy in the [place] that the user has chosen, and hands over what came of it. It gets
     * there even if the screen is closed meanwhile. Returns false when there is no file any more.
     */
    fun save(place: Uri, onDone: (UiText) -> Unit): Boolean {
        val file = find()
        if (file == null) {
            afterClosing.scope.launch { folder.discard(place) }
            return false
        }
        saving = afterClosing.scope.launch {
            val message = folder.copyTo(place, file).fold(
                onSuccess = { uiText(R.string.export_saved) },
                onFailure = { e ->
                    Log.w(TAG, "Saving the file failed", e)
                    e.toUiText(R.string.export_save_failed)
                }
            )
            if (isClosed) afterClosing.tell(message) else onDone(message)
        }
        return true
    }

    /** Returns the address under which another app can read the file, or null when it is gone. */
    fun send(): Uri? {
        val file = find() ?: return null
        wasSent = true
        return folder.addressOf(file)
    }

    /** The screen is in front. */
    fun onShown() {
        mayComeBack = false
    }

    /** The screen is gone for good, or Android has closed it and may bring it back. */
    fun onCleared() {
        isClosed = true
        val made = path ?: return
        if (wasSent || mayComeBack) return
        afterClosing.scope.launch {
            saving?.join()
            folder.find(made)?.let { folder.delete(it) }
        }
    }

    private companion object {
        const val TAG = "FileForUser"
        const val PATH = "file"
        const val SENT = "file_was_sent"
        const val BACKGROUND = "background"
    }
}
