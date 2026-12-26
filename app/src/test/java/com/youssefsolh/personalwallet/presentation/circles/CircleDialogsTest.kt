package com.youssefsolh.personalwallet.presentation.circles

import android.content.Intent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.circles.SwapTarget
import com.youssefsolh.personalwallet.domain.model.CirclePaymentMethod
import com.youssefsolh.personalwallet.screenshot.CircleSampleData
import com.youssefsolh.personalwallet.testutil.FixedTime
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/** The dialogs on the page of a savings circle: what they show, and what they hand on. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h3000dp")
class CircleDialogsTest {

    @get:Rule
    val time = FixedTime(locale = Locale.US)

    @get:Rule
    val compose = createComposeRule()

    private val state = CircleSampleData.organised
    private val corrected = mutableListOf<Triple<Set<String>, Long, CirclePaymentMethod?>>()
    private val takenBack = mutableListOf<Set<String>>()
    private val moved = mutableListOf<Pair<String, SwapTarget>>()

    private fun open() = compose.setContent {
        CircleContent(
            state,
            CircleActions(
                onCorrect = { ids, day, method -> corrected += Triple(ids, day, method) },
                onTakeBack = { takenBack += it },
                onMove = { member, target -> moved += member.id to target }
            ),
            CircleNavigation()
        )
    }

    private fun scrollTo(text: String) = compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))

    @Test
    fun `another turn says with whom it is exchanged`() {
        open()
        scrollTo("Round 6 · Mar 29, 2026")
        compose.onNodeWithText("Round 6 · Mar 29, 2026").performClick()
        compose.onNodeWithText("New turn for: Ali").assertExists()
        // The turns whose money was handed over are not among them
        assertThat(compose.onAllNodesWithText("In exchange with: Mona").fetchSemanticsNodes()).isEmpty()
        compose.onNodeWithText("In exchange with: Samir").performClick()
        compose.waitForIdle()
        val (id, target) = moved.single()
        assertThat(id).isEqualTo("f")
        assertThat(target.place).isEqualTo(4)
        compose.onNodeWithText("New turn for: Ali").assertDoesNotExist()
    }

    @Test
    fun `how it was paid can be corrected`() {
        open()
        compose.onNodeWithText("Paid on Mar 15, 2026 · Transfer").performClick()
        compose.onNodeWithText("Transfer").assertIsSelected()
        compose.onNodeWithText("Cash").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertThat(corrected).containsExactly(Triple(setOf("c-4"), state.today, CirclePaymentMethod.CASH))
        compose.onNodeWithText("How it was paid").assertDoesNotExist()
    }

    @Test
    fun `a payment of somebody else can be taken back there`() {
        open()
        compose.onNodeWithText("Paid on Mar 15, 2026 · Transfer").performClick()
        compose.onNodeWithText("Take back").performClick()
        compose.waitForIdle()
        assertThat(takenBack).containsExactly(setOf("c-4"))
    }

    @Test
    fun `the message is shown before it is sent, and sent as it was shown`() {
        open()
        compose.onNodeWithText("Send the list").performClick()
        val text = state.book!!.message(4, state.unit, ApplicationProvider.getApplicationContext())
        compose.onNodeWithText(text).assertExists()
        compose.onNodeWithText("Send").performClick()
        compose.waitForIdle()
        val chooser = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>()).nextStartedActivity
        @Suppress("DEPRECATION")
        val request = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertThat(request.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(text)
        assertThat(request.type).isEqualTo("text/plain")
    }
}
