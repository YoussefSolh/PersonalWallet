package com.youssefsolh.personalwallet.presentation.circles

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.util.RIGHT_TO_LEFT_MARK
import com.youssefsolh.personalwallet.screenshot.CircleSampleData
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale
import java.util.TimeZone

/** What an organiser sends to the group. */
@RunWith(RobolectricTestRunner::class)
class CircleMessageTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val previousLocale = Locale.getDefault()
    private val previousTimeZone = TimeZone.getDefault()

    @Before
    fun fixRegion() {
        Locale.setDefault(Locale.US)
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun restoreRegion() {
        Locale.setDefault(previousLocale)
        TimeZone.setDefault(previousTimeZone)
    }

    @Test
    fun `it says who has not paid, and speaks of nobody as me`() {
        val state = CircleSampleData.organised
        assertThat(state.book!!.message(4, state.unit, context)).isEqualTo(
            """
            Family
            Round 4 of 6 · Mar 15, 2026
            A whole share: $100.00
            Gets the money: Samir

            Not paid yet:
            • Mona
            • Sara
            • Huda (half a share)

            Paid:
            • Ali
            • Samir
            • Omar (half a share)
            • Ali
            """.trimIndent()
        )
    }

    @Test
    fun `without a name the user is the organiser`() {
        val book = CircleSampleData.organised.book!!
        val unnamed = book.copy(members = book.members.map { if (it.isMe) it.copy(name = "") else it })
        assertThat(unnamed.message(4, CircleSampleData.organised.unit, context)).contains("• Organiser")
    }

    @Test
    fun `when everybody has paid there are no lists`() {
        val state = CircleSampleData.organised
        assertThat(state.book!!.message(1, state.unit, context).lines().last()).isEqualTo("Everybody has paid.")
    }

    @Test
    fun `in Arabic every line runs from right to left`() {
        RuntimeEnvironment.setQualifiers("+ar-ldrtl")
        val state = CircleSampleData.organisedInArabic
        val lines = state.book!!.message(4, state.unit, context).lines().filter { it.isNotEmpty() }
        assertThat(lines.all { it.first() == RIGHT_TO_LEFT_MARK }).isTrue()
        assertThat(lines.any { "منى" in it }).isTrue()
    }
}
