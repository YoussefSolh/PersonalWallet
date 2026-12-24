package com.youssefsolh.personalwallet.presentation.help

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.LastExits
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class CrashReportViewModelTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private val exits: LastExits = mockk(relaxed = true)
    private val notes by lazy { CrashNotes(temporary.root, "App: 1.0.0 (12)\n") }

    @Before
    fun setMain() = Dispatchers.setMain(dispatcher)

    @After
    fun resetMain() = Dispatchers.resetMain()

    private fun open() = CrashReportViewModel(notes, exits, dispatcher)

    @Test
    fun `it shows exactly what is sent, and then Home has nothing to tell any more`() = runTest(dispatcher) {
        notes.write(IllegalStateException())
        val state = open().uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.report).isEqualTo(notes.report())
        assertThat(notes.hasNew.first()).isFalse()
    }

    @Test
    fun `why the app ended is asked first, and a failure there does not hide the report`() = runTest(dispatcher) {
        every { exits.look() } answers { notes.write("freeze", System.currentTimeMillis(), "") }
        assertThat(open().uiState.value.report).contains("What: freeze")

        every { exits.look() } throws SecurityException()
        assertThat(open().uiState.value.report).contains("What: freeze")
    }

    @Test
    fun `deleting removes the notes and closes the screen`() = runTest(dispatcher) {
        notes.write(IllegalStateException())
        val viewModel = open()
        viewModel.delete()
        assertThat(viewModel.uiState.value.isDeleted).isTrue()
        assertThat(notes.isEmpty).isTrue()
    }

    @Test
    fun `without a note there is no report`() = runTest(dispatcher) {
        val state = open().uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.report).isEmpty()
        assertThat(state.isDeleted).isFalse()
    }
}
