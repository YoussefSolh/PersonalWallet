package com.youssefsolh.personalwallet.presentation.photos

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.photos.SharedPhotoProvider
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.confirmTick
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock

/** What there is to see of a photo right now. */
sealed interface PhotoPicture {
    data object Loading : PhotoPicture
    data class Ready(val bitmap: ImageBitmap) : PhotoPicture

    /** Its file is missing or damaged. */
    data object Damaged : PhotoPicture
}

/** What the photos of a record, and the viewer that opens from them, can ask for. */
class RecordPhotosActions(
    val onTakePhoto: () -> Unit = {},
    val onChoosePhoto: () -> Unit = {},
    val onShare: (Attachment) -> Unit = {},
    val onDelete: (Attachment) -> Unit = {},
    val onUndoDelete: () -> Unit = {}
)

/**
 * The photos of a transaction or of a debt with a person: small previews, "Add photo", and a viewer
 * that opens from a preview. Adding and deleting take effect at once.
 *
 * [recordId] can be the id of a record that is not saved yet. Its photos are kept until it is saved
 * under that id, and thrown away when the screen is closed without saving. [onHasPhotosChanged] is
 * for a screen that wants to know whether there is something to lose, also while one is being added.
 */
@Composable
fun RecordPhotos(recordId: String, modifier: Modifier = Modifier, onHasPhotosChanged: (Boolean) -> Unit = {}) {
    key(recordId) {
        val viewModel = hiltViewModel<RecordPhotosViewModel, RecordPhotosViewModel.Factory>(key = recordId) { it.create(recordId) }
        RecordPhotos(viewModel, modifier, onHasPhotosChanged)
    }
}

@Composable
internal fun RecordPhotos(viewModel: RecordPhotosViewModel, modifier: Modifier, onHasPhotosChanged: (Boolean) -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val hasPhotos = state.photos.isNotEmpty() || state.adding > 0
    val currentOnHasPhotosChanged by rememberUpdatedState(onHasPhotosChanged)
    LaunchedEffect(hasPhotos) { currentOnHasPhotosChanged(hasPhotos) }
    val context = LocalContext.current
    val view = LocalView.current
    val shareTitle = stringResource(R.string.photos_share)
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { }
    }

    val camera = rememberLauncherForActivityResult(remember { TakePhoto() }, viewModel::onShotTaken)
    val picker = rememberLauncherForActivityResult(remember { ActivityResultContracts.PickVisualMedia() }) { picture ->
        if (picture != null) viewModel.onPicked(picture)
    }
    val hasCamera = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val actions = remember(viewModel) {
        RecordPhotosActions(
            onTakePhoto = {
                val address = viewModel.prepareShot()
                if (address != null && !leave { camera.launch(address) }) viewModel.onNoCamera()
            },
            onChoosePhoto = { leave { picker.launch(PickVisualMediaRequest(ImageOnly)) } },
            onShare = { photo -> leave { context.startActivity(shareRequest(context, photo, shareTitle)) } },
            onDelete = { photo ->
                view.confirmTick()
                viewModel.delete(photo)
            },
            onUndoDelete = viewModel::undoDelete
        )
    }

    // The id and not the place, which changes when another photo is deleted
    var openedId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.isLoading, state.photos.isEmpty()) {
        if (!state.isLoading && state.photos.isEmpty()) openedId = null
    }

    val previewSize = with(LocalDensity.current) { PREVIEW_SIZE.roundToPx() }
    RecordPhotosContent(
        state = state,
        actions = actions,
        onOpen = { openedId = it.id },
        picture = { photo -> rememberPicture(photo) { viewModel.load(it, shortSide = previewSize) } },
        hasCamera = hasCamera,
        modifier = modifier
    )
    openedId?.takeIf { state.photos.isNotEmpty() }?.let { id ->
        PhotoViewer(
            state = state,
            openedId = id,
            actions = actions,
            onClose = { openedId = null },
            picture = { photo -> rememberPicture(photo) { viewModel.load(it) } }
        )
    }
}

/** Decrypts a photo when it comes into view, and forgets the picture when it is out of sight. */
@Composable
private fun rememberPicture(photo: Attachment, load: suspend (Attachment) -> ImageBitmap?): PhotoPicture {
    val picture by produceState<PhotoPicture>(PhotoPicture.Loading, photo) {
        value = load(photo)?.let { PhotoPicture.Ready(it) } ?: PhotoPicture.Damaged
    }
    return picture
}

/** Opens a screen of another app. Returns false when there is none. The app does not ask to be unlocked right after that. */
private fun leave(open: () -> Unit): Boolean = try {
    open()
    AppLock.expectReturn()
    true
} catch (e: ActivityNotFoundException) {
    Log.w("RecordPhotos", "No app for this", e)
    false
}

/** The camera app gets access to the one file it writes. Newer versions of Android leave saying so to the app. */
private class TakePhoto : ActivityResultContracts.TakePicture() {
    override fun createIntent(context: Context, input: Uri): Intent = super.createIntent(context, input)
        .giveAccessTo(input, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
}

private fun shareRequest(context: Context, photo: Attachment, title: String): Intent {
    val address = SharedPhotoProvider.addressOf(context, photo)
    val send = Intent(Intent.ACTION_SEND)
        .setType(SharedPhotoProvider.MIME_TYPE)
        .putExtra(Intent.EXTRA_STREAM, address)
        .giveAccessTo(address, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return Intent.createChooser(send, title)
}

private fun Intent.giveAccessTo(address: Uri, access: Int): Intent = addFlags(access).apply {
    clipData = ClipData.newRawUri(null, address)
}

private val PREVIEW_SIZE = 88.dp

/** The photos of a record, drawn from state alone so they can be previewed and screenshot-tested. */
@Composable
fun RecordPhotosContent(
    state: RecordPhotosUiState,
    actions: RecordPhotosActions,
    onOpen: (Attachment) -> Unit,
    picture: @Composable (Attachment) -> PhotoPicture,
    modifier: Modifier = Modifier,
    hasCamera: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.photos.isNotEmpty() || state.adding > 0) {
            // As many as a record can have fit next to each other, so nothing is hidden at the side
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val place = Modifier.weight(1f, fill = false).widthIn(max = PREVIEW_SIZE).aspectRatio(1f)
                state.photos.forEachIndexed { index, photo ->
                    key(photo.id) {
                        Preview(picture(photo), number = index + 1, count = state.photos.size, onOpen = { onOpen(photo) }, modifier = place)
                    }
                }
                repeat(state.adding) { AddingPhoto(place) }
            }
        }
        if (state.canUndo) UndoRow(actions.onUndoDelete)
        state.message?.let { InlineError(it) }
        when {
            state.isLoading -> {}
            state.hasRoom -> AddPhotoButton(actions, hasCamera)
            else -> Text(
                text = stringResource(R.string.photos_full, AttachmentRepository.MAX_PER_RECORD),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Preview(picture: PhotoPicture, number: Int, count: Int, onOpen: () -> Unit, modifier: Modifier) {
    val description = stringResource(
        if (picture == PhotoPicture.Damaged) R.string.photos_position_damaged else R.string.photos_position,
        number,
        count
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .clickable(onClickLabel = stringResource(R.string.photos_open), role = Role.Button, onClick = onOpen)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center
        ) {
            when (picture) {
                PhotoPicture.Loading -> {}
                PhotoPicture.Damaged -> Icon(Icons.Default.BrokenImage, contentDescription = null)
                is PhotoPicture.Ready -> Image(
                    bitmap = picture.bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun AddingPhoto(modifier: Modifier) {
    val label = stringResource(R.string.photos_adding)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.semantics {
            contentDescription = label
            liveRegion = LiveRegionMode.Polite
        }
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
    }
}

/** "Photo deleted", with the way back. */
@Composable
internal fun UndoRow(onUndo: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.photos_deleted),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier
                .weight(1f)
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        TextButton(onClick = onUndo) { Text(stringResource(R.string.action_undo)) }
    }
}

@Composable
private fun AddPhotoButton(actions: RecordPhotosActions, hasCamera: Boolean) {
    var choosing by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { if (hasCamera) choosing = true else actions.onChoosePhoto() }) {
            Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Text(text = stringResource(R.string.photos_add), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
        }
        DropdownMenu(expanded = choosing, onDismissRequest = { choosing = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.photos_take)) },
                leadingIcon = { Icon(Icons.Default.PhotoCamera, contentDescription = null) },
                onClick = {
                    choosing = false
                    actions.onTakePhoto()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.photos_choose)) },
                leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                onClick = {
                    choosing = false
                    actions.onChoosePhoto()
                }
            )
        }
    }
}
