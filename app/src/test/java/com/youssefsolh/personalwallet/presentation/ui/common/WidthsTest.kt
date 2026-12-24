package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertTopPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** No line gets longer than one can read, and what is left of a wide window is on both sides of it. */
@RunWith(RobolectricTestRunner::class)
class WidthsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun showList() = rule.setContent { PageList { item { Text("Line", Modifier.fillMaxWidth()) } } }

    private fun showParts() = rule.setContent {
        PageInTwoParts(first = { Text("First", Modifier.fillMaxWidth()) }, second = { Text("Second", Modifier.fillMaxWidth()) })
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `on a phone everything is as wide as the screen`() {
        showList()
        rule.onNodeWithText("Line").assertWidthIsEqualTo(360.dp).assertLeftPositionInRootIsEqualTo(0.dp)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `on a tablet a list stays in the middle`() {
        showList()
        rule.onNodeWithText("Line").assertWidthIsEqualTo(PAGE_WIDTH).assertLeftPositionInRootIsEqualTo((1280.dp - PAGE_WIDTH) / 2)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `so does a page of text`() {
        rule.setContent { Text("Text", Modifier.verticalScroll(rememberScrollState()).inTheMiddle()) }
        rule.onNodeWithText("Text").assertWidthIsEqualTo(PAGE_WIDTH).assertLeftPositionInRootIsEqualTo((1280.dp - PAGE_WIDTH) / 2)
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp-land")
    fun `where there is room for two parts they are side by side`() {
        showParts()
        rule.onNodeWithText("First").assertTopPositionInRootIsEqualTo(0.dp).assertWidthIsEqualTo((1200.dp - 16.dp) / 2)
        rule.onNodeWithText("Second").assertTopPositionInRootIsEqualTo(0.dp).assertLeftPositionInRootIsEqualTo((1200.dp + 16.dp) / 2)
    }

    @Test
    @Config(qualifiers = "w674dp-h842dp")
    fun `otherwise the second part is below the first`() {
        showParts()
        val first = rule.onNodeWithText("First").assertWidthIsEqualTo(PAGE_WIDTH).getUnclippedBoundsInRoot()
        val second = rule.onNodeWithText("Second").assertWidthIsEqualTo(PAGE_WIDTH).getUnclippedBoundsInRoot()
        assertThat(second.top).isAtLeast(first.bottom)
    }
}
