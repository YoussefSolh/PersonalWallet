package com.youssefsolh.personalwallet.presentation.photos

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.Look
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
class AfterClosingTest {

    @Test
    fun `a message that comes after the screen has closed goes by the chosen icons`() {
        val app: Application = ApplicationProvider.getApplicationContext()
        for ((drawn, name) in listOf(true to "Holiday", false to "🏖️ Holiday")) {
            val look: LookSettings = mockk { every { look } returns MutableStateFlow(Look(drawnIcons = drawn)) }
            AfterClosing(app, look).tell(UiText.GoalName("🏖️ Holiday"))
            assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo(name)
        }
    }
}
