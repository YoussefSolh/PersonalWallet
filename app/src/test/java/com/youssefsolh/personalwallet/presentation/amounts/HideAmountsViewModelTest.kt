package com.youssefsolh.personalwallet.presentation.amounts

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.reminders.ReminderNotifier
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.testutil.MemorySettings
import com.youssefsolh.personalwallet.testutil.ShownAmounts
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class HideAmountsViewModelTest {

    @get:Rule
    val shownAmounts = ShownAmounts()

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    @get:Rule
    val folder = TemporaryFolder()

    private val settings = MemorySettings()
    private val note by lazy { File(folder.root, "hidden") }
    private val notifier: ReminderNotifier = mockk(relaxed = true)

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `amounts are shown until the user hides them, and it stays that way`() = runTest(dispatcher) {
        assertThat(HiddenAmountsStore(settings, note).areHidden.first()).isFalse()

        val viewModel = HideAmountsViewModel(HiddenAmountsStore(settings, note), notifier)
        viewModel.setHidden(true)
        // Before anything has been written
        assertThat(areAmountsHidden).isTrue()
        verify(exactly = 1) { notifier.coverNames() }
        testScheduler.advanceUntilIdle()
        assertThat(HiddenAmountsStore(settings, note).areHidden.first()).isTrue()

        viewModel.setHidden(false)
        testScheduler.advanceUntilIdle()
        assertThat(areAmountsHidden).isFalse()
        assertThat(HiddenAmountsStore(settings, note).areHidden.first()).isFalse()
        verify(exactly = 1) { notifier.coverNames() }
    }

    @Test
    fun `they are hidden also when that can't be saved`() = runTest(dispatcher) {
        val full: HiddenAmountsStore = mockk { coEvery { setHidden(any()) } throws IOException("disk full") }

        HideAmountsViewModel(full, notifier).setHidden(true)
        testScheduler.advanceUntilIdle()

        assertThat(areAmountsHidden).isTrue()
    }

    @Test
    fun `they stay hidden when the settings have lost everything`() = runTest(dispatcher) {
        HiddenAmountsStore(settings, note).setHidden(true)
        assertThat(HiddenAmountsStore(MemorySettings(), note).areHidden.first()).isTrue()
        HiddenAmountsStore(settings, note).setHidden(false)
        assertThat(HiddenAmountsStore(MemorySettings(), note).areHidden.first()).isFalse()
    }
}
