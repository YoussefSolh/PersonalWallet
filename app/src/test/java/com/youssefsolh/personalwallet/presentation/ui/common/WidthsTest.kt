package com.youssefsolh.personalwallet.presentation.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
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
        Column {
            Text("Above", Modifier.asWideAsTwoParts())
            PageInTwoParts(first = { Text("First", Modifier.fillMaxWidth()) }, second = { Text("Second", Modifier.fillMaxWidth()) })
        }
    }

    private fun boundsOf(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot()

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
        rule.setContent {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).inTheMiddle()) { Text("Text", Modifier.fillMaxWidth()) }
        }
        rule.onNodeWithText("Text").assertWidthIsEqualTo(PAGE_WIDTH).assertLeftPositionInRootIsEqualTo((1280.dp - PAGE_WIDTH) / 2)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land")
    fun `and a field above a list`() {
        rule.setContent { Column { Text("Search", Modifier.inTheMiddle()) } }
        rule.onNodeWithText("Search").assertWidthIsEqualTo(PAGE_WIDTH).assertLeftPositionInRootIsEqualTo((1280.dp - PAGE_WIDTH) / 2)
    }

    @Test
    @Config(qualifiers = "w1200dp-h800dp-land")
    fun `where there is room for two parts they are side by side`() {
        showParts()
        val (above, first, second) = listOf("Above", "First", "Second").map(::boundsOf)
        assertThat(second.top).isEqualTo(first.top)
        assertThat(first.width).isEqualTo((1200.dp - 16.dp) / 2)
        assertThat(second.left).isEqualTo((1200.dp + 16.dp) / 2)
        assertThat(above.width).isEqualTo(1200.dp)
    }

    @Test
    @Config(qualifiers = "w674dp-h842dp")
    fun `otherwise the second part is below the first`() {
        showParts()
        val (above, first, second) = listOf("Above", "First", "Second").map(::boundsOf)
        assertThat(second.top).isAtLeast(first.bottom)
        for (part in listOf(above, first, second)) {
            assertThat(part.width).isEqualTo(PAGE_WIDTH)
            assertThat(part.left).isEqualTo((674.dp - PAGE_WIDTH) / 2)
        }
    }

    /** Half of a small screen that is split. Material would cut off both sides of a calendar there. */
    @Test
    @Config(qualifiers = "w320dp-h480dp")
    fun `a calendar gets smaller instead of losing its sides`() {
        rule.setContent {
            Row(Modifier.calendarFits().requiredWidth(360.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Sunday")
                Text("Saturday")
            }
        }
        for (side in listOf("Sunday", "Saturday")) {
            val node = rule.onNodeWithText(side).fetchSemanticsNode()
            // What is to be seen of it, compared with its size: all of it, only smaller
            assertThat(node.boundsInRoot.width / node.size.width).isWithin(0.03f).of(320f / 360f)
        }
    }
}
