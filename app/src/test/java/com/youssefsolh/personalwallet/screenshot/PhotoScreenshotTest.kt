package com.youssefsolh.personalwallet.screenshot

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.presentation.photos.PhotoViewerContent
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosActions
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosContent
import com.youssefsolh.personalwallet.presentation.photos.RecordPhotosUiState
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtContent
import org.junit.Before
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The photos of an entry or a debt: the previews, the viewer, and what both say when something is missing or full. */
class PhotoScreenshotTest : ScreenPictures() {

    /** Like the setting that removes animations. The circle that turns while a photo is added would never come to rest. */
    @Before
    fun removeAnimations() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Composable
    private fun Previews(state: RecordPhotosUiState, modifier: Modifier = Modifier) =
        RecordPhotosContent(state, RecordPhotosActions(), onOpen = {}, picture = { PhotoSamples.picture(it) }, modifier = modifier)

    @Composable
    private fun EveryState() = Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        with(PhotoSamples) { listOf(none, adding, three, full, deleted, failed) }.forEach { state ->
            Previews(state)
            HorizontalDivider()
        }
    }

    @Composable
    private fun Viewer(state: RecordPhotosUiState, openedId: String) =
        PhotoViewerContent(state, openedId, RecordPhotosActions(), onClose = {}, picture = { PhotoSamples.picture(it) })

    @Test
    @Config(qualifiers = "+h1040dp")
    fun previews() = capture("photos") { EveryState() }

    @Test
    @Config(qualifiers = "+h1040dp")
    fun previewsInArabic() = captureArabic("photos") { EveryState() }

    @Test
    @Config(qualifiers = "+h1300dp")
    fun previewsWithLargeText() = captureLargeText("photos") { EveryState() }

    @Test
    fun viewer() = capture("photo_viewer") { Viewer(PhotoSamples.three, openedId = "fuel") }

    @Test
    fun viewerInArabic() = captureArabic("photo_viewer") { Viewer(PhotoSamples.deleted, openedId = "dinner") }

    @Test
    fun viewerWithLargeText() = captureLargeText("photo_viewer") { Viewer(PhotoSamples.deleted, openedId = "note") }

    @Test
    fun viewerWithDamagedPhoto() = capture("photo_viewer_damaged") { Viewer(PhotoSamples.full, openedId = "damaged") }

    @Test
    @Config(qualifiers = "+h900dp")
    fun formOfAnEntry() = capture("add_transaction_photos") {
        AddTransactionContent(
            state = EntrySampleData.editing,
            actions = AddTransactionActions(),
            onNavigateBack = {},
            onNavigateToAddCategory = {},
            photos = { Previews(PhotoSamples.adding, Modifier.padding(horizontal = 16.dp)) }
        )
    }

    @Test
    @Config(qualifiers = "+h900dp")
    fun pageOfADebt() = capture("person_debt_photos") {
        PersonDebtContent(
            state = SampleData.personDebt,
            actions = PersonDebtActions(),
            onNavigateBack = {},
            onEdit = {},
            photos = { Previews(PhotoSamples.three) }
        )
    }

    @Test
    @Config(qualifiers = "+h1700dp")
    fun backup() = capture("backup_photos") {
        BackupContent(state = SampleData.backup.copy(hasPhotos = true), actions = BackupActions(), onNavigateBack = {})
    }
}
