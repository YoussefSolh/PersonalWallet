package com.youssefsolh.personalwallet.presentation.photos

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.uiText

/** Shows the photos of a record large, over the whole screen, beginning with [openedId]. */
@Composable
fun PhotoViewer(
    state: RecordPhotosUiState,
    openedId: String,
    actions: RecordPhotosActions,
    onClose: () -> Unit,
    picture: @Composable (Attachment) -> PhotoPicture
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        DarkSurroundings()
        PhotoViewerContent(state, openedId, actions, onClose, picture)
    }
}

/** Black up to the edges of the screen, with light icons in the bars of the system. */
@Composable
private fun DarkSurroundings() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window ?: return
    SideEffect {
        window.setDimAmount(1f)
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }
}

/** The same in the light and in the dark theme: around a picture nothing should be bright. */
private val WhiteOnBlack = darkColorScheme(
    primary = Color.White,
    surface = Color.Black,
    onSurface = Color.White,
    onSurfaceVariant = Color.White
)

/** The viewer, drawn from state alone so it can be previewed and screenshot-tested. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoViewerContent(
    state: RecordPhotosUiState,
    openedId: String,
    actions: RecordPhotosActions,
    onClose: () -> Unit,
    picture: @Composable (Attachment) -> PhotoPicture
) {
    val photos = state.photos
    val pager = rememberPagerState(initialPage = photos.indexOfFirst { it.id == openedId }.coerceAtLeast(0)) { photos.size }
    val current = photos.getOrNull(pager.currentPage) ?: photos.lastOrNull() ?: return
    var isZoomed by remember { mutableStateOf(false) }
    val damaged = remember { mutableStateListOf<String>() }

    MaterialTheme(colorScheme = WhiteOnBlack) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.safeDrawingPadding()) {
                TopAppBar(
                    title = {
                        if (photos.size > 1) {
                            val place = stringResource(R.string.photos_position, photos.indexOf(current) + 1, photos.size)
                            Text(
                                text = stringResource(R.string.photos_viewer_title, photos.indexOf(current) + 1, photos.size),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.semantics { contentDescription = place }
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close))
                        }
                    },
                    actions = {
                        IconButton(onClick = { actions.onShare(current) }, enabled = current.id !in damaged) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.photos_share))
                        }
                        IconButton(onClick = { actions.onDelete(current) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.photos_delete))
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0)
                )
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.weight(1f),
                    // A finger that moves an enlarged picture must not turn the page
                    userScrollEnabled = !isZoomed,
                    key = { photos[it].id }
                ) { page ->
                    val photo = photos[page]
                    val place = stringResource(R.string.photos_position, page + 1, photos.size)
                    Box(modifier = Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
                        when (val shown = picture(photo)) {
                            PhotoPicture.Loading -> LoadingState()
                            PhotoPicture.Damaged -> {
                                DamagedPhoto()
                                LaunchedEffect(photo.id) { damaged += photo.id }
                            }
                            is PhotoPicture.Ready -> ZoomablePicture(
                                bitmap = shown.bitmap,
                                description = place,
                                onZoomChanged = { if (page == pager.currentPage) isZoomed = it }
                            )
                        }
                    }
                }
                state.message?.let { Text(text = it.asString(), modifier = Modifier.padding(16.dp)) }
                if (state.canUndo) UndoRow(actions.onUndoDelete, modifier = Modifier.padding(start = 16.dp, end = 8.dp))
            }
        }
    }
}

@Composable
private fun ZoomablePicture(bitmap: ImageBitmap, description: String, onZoomChanged: (Boolean) -> Unit) {
    val zoom = remember(bitmap) { ZoomState(bitmap.width, bitmap.height) }
    val action = stringResource(if (zoom.isZoomed) R.string.photos_zoom_out else R.string.photos_zoom_in)
    LaunchedEffect(zoom.isZoomed) { onZoomChanged(zoom.isZoomed) }
    Image(
        bitmap = bitmap,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .semantics {
                contentDescription = description
                role = Role.Image
                // Two fingers are taken when a screen reader is on
                onClick(label = action) {
                    zoom.toggle()
                    true
                }
            }
            .zoomable(zoom)
    )
}

@Composable
private fun DamagedPhoto() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Default.BrokenImage, contentDescription = null, modifier = Modifier.size(56.dp))
        Text(text = uiText(R.string.error_photo_damaged).asString(), textAlign = TextAlign.Center)
    }
}
