package com.youssefsolh.personalwallet.presentation.photos

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Attachment
import com.youssefsolh.personalwallet.testutil.TestPictures
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** What fingers do in the viewer: turn the page, enlarge a picture and move it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoViewerTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Application = ApplicationProvider.getApplicationContext()
    private val photos = List(3) { Attachment("$it", "t", "$it.photo", "key", "sum", 1L, createdAt = it.toLong()) }
    private var state by mutableStateOf(RecordPhotosUiState(photos, isLoading = false))
    private val picture by lazy { PhotoPicture.Ready(TestPictures.plain(900, 1200).asImageBitmap()) }

    private fun show(opened: Attachment) {
        val actions = RecordPhotosActions(onDelete = { state = state.copy(photos = state.photos - it) })
        rule.setContent { PhotoViewerContent(state, opened.id, actions, onClose = {}, picture = { picture }) }
    }

    private fun text(@StringRes id: Int, vararg values: Any) = context.getString(id, *values)

    private fun assertPage(number: Int, count: Int = photos.size) =
        rule.onNodeWithText(text(R.string.photos_viewer_title, number, count)).assertIsDisplayed()

    /** The picture on the page, not the title above it, which is read out in the same way. */
    private fun picture(number: Int) = rule.onNode(
        hasContentDescription(text(R.string.photos_position, number, state.photos.size)) and
            SemanticsMatcher("can be enlarged") { it.config.getOrNull(SemanticsActions.OnClick) != null }
    )

    private fun touch(number: Int, gesture: TouchInjectionScope.() -> Unit) {
        picture(number).performTouchInput(gesture)
        rule.waitForIdle()
    }

    /** As a screen reader tells it. */
    private fun isEnlarged(number: Int): Boolean =
        picture(number).fetchSemanticsNode().config[SemanticsActions.OnClick].label == text(R.string.photos_zoom_out)

    @Test
    fun `a swipe turns the page, and moves the picture instead when that is enlarged`() {
        show(photos[0])
        assertPage(1)
        touch(1) { swipeLeft() }
        assertPage(2)

        touch(2) { doubleClick(center) }
        assertThat(isEnlarged(2)).isTrue()
        touch(2) { swipeLeft() }
        touch(2) { swipeLeft() }
        assertPage(2)

        touch(2) { doubleClick(center) }
        assertThat(isEnlarged(2)).isFalse()
        touch(2) { swipeRight() }
        assertPage(1)
    }

    /** Both fingers begin [from] the middle and end at [to], in parts of the width. */
    private fun TouchInjectionScope.twoFingers(from: Float, to: Float) = pinch(
        start0 = center - Offset(width * from, 0f),
        end0 = center - Offset(width * to, 0f),
        start1 = center + Offset(width * from, 0f),
        end1 = center + Offset(width * to, 0f)
    )

    @Test
    fun `two fingers enlarge a picture and make it small again`() {
        show(photos[1])
        touch(2) { twoFingers(from = 0.1f, to = 0.4f) }
        assertThat(isEnlarged(2)).isTrue()
        touch(2) { twoFingers(from = 0.4f, to = 0.05f) }
        assertThat(isEnlarged(2)).isFalse()
        assertPage(2)
    }

    @Test
    fun `when a photo is deleted, the one next to it is shown`() {
        show(photos[2])
        val delete = rule.onNodeWithContentDescription(text(R.string.photos_delete))
        assertPage(3)
        delete.performClick()
        assertPage(2, count = 2)
        delete.performClick()
        rule.waitForIdle()
        assertThat(state.photos).containsExactly(photos[0])
        picture(1).assertIsDisplayed()
    }
}
