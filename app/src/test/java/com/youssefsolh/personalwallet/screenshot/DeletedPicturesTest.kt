package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.presentation.deleted.DeletedActions
import com.youssefsolh.personalwallet.presentation.deleted.DeletedContent
import com.youssefsolh.personalwallet.presentation.deleted.DeletedUiState
import org.junit.Test
import org.robolectric.annotation.Config

/** What was deleted in the last days. */
class DeletedPicturesTest : ScreenPictures() {

    @Composable
    private fun Page(state: DeletedUiState) = DeletedContent(state = state, actions = DeletedActions(), onNavigateBack = {})

    @Test
    fun page() = capture("deleted_page") { Page(DeletedSamples.page) }

    @Test
    fun chosen() = capture("deleted_chosen") { Page(DeletedSamples.chosen) }

    @Test
    fun chosenInArabic() = captureArabic("deleted_chosen") { Page(DeletedSamples.chosen) }

    @Test
    fun chosenInLargeText() = captureLargeText("deleted_chosen") { Page(DeletedSamples.chosen) }

    /** A phone held sideways. */
    @Test
    @Config(qualifiers = "+w800dp-h360dp-land")
    fun chosenInLandscape() = capture("deleted_landscape") { Page(DeletedSamples.chosen) }

    @Test
    fun empty() = capture("deleted_empty") { Page(DeletedUiState(isLoading = false)) }
}
