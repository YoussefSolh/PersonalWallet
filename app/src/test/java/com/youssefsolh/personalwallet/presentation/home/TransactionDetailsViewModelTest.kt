package com.youssefsolh.personalwallet.presentation.home

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.ListedTransaction
import com.youssefsolh.personalwallet.domain.usecase.ListTransactionsUseCase
import com.youssefsolh.personalwallet.screenshot.HomeSamples
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The page with one transaction beside a list. */
@OptIn(ExperimentalCoroutinesApi::class)
class TransactionDetailsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val list: ListTransactionsUseCase = mockk()
    private val row = MutableStateFlow<ListedTransaction?>(HomeSamples.listed("saved"))

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `it follows the transaction until that is gone`() {
        coEvery { list.single("saved") } returns row
        val viewModel = TransactionDetailsViewModel(list, dispatcher)
        assertThat(viewModel.uiState.value.isGone).isFalse()
        viewModel.start("saved")
        viewModel.start("saved")
        assertThat(viewModel.uiState.value.row).isEqualTo(row.value)
        coVerify(exactly = 1) { list.single("saved") }

        row.value = null
        assertThat(viewModel.uiState.value.isGone).isTrue()
    }

    @Test
    fun `when it can not be read the page says so, and tries again when asked`() {
        coEvery { list.single("saved") } returns flow { throw IllegalStateException("disk") }
        val viewModel = TransactionDetailsViewModel(list, dispatcher)
        viewModel.start("saved")
        assertThat(viewModel.uiState.value.error).isNotNull()
        assertThat(viewModel.uiState.value.isGone).isFalse()

        coEvery { list.single("saved") } returns row
        viewModel.retry()
        assertThat(viewModel.uiState.value.row).isEqualTo(row.value)
    }
}
