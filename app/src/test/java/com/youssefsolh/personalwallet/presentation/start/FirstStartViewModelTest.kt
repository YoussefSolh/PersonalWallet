package com.youssefsolh.personalwallet.presentation.start

import androidx.lifecycle.SavedStateHandle
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.PhoneRegion
import com.youssefsolh.personalwallet.domain.usecase.SetUpUseCase
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstStartViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val setUp: SetUpUseCase = mockk()
    private val region: PhoneRegion = mockk()
    private val savedState = SavedStateHandle()

    private val viewModel by lazy { FirstStartViewModel(setUp, region, savedState) }
    private val state get() = viewModel.uiState.value

    private val euro = CatalogCurrency("EUR", "Euro", "€", 2)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { region.countries() } returns listOf("DE")
        coEvery { setUp(any(), any()) } returns Result.success(Unit)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the currency is filled in from where the phone is, and can be changed`() {
        assertThat(state.currencyCode).isEqualTo("EUR")

        viewModel.chooseCurrency("CHF")
        assertThat(state.currencyCode).isEqualTo("CHF")
        // Also after Android closed the app in between
        assertThat(FirstStartViewModel(setUp, region, savedState).uiState.value.currencyCode).isEqualTo("CHF")
    }

    @Test
    fun `starting sets the app up once, however often it is tapped`() = runTest(testDispatcher) {
        viewModel.start(euro, "Cash")
        viewModel.start(euro, "Cash")
        advanceUntilIdle()
        assertThat(state.isReady).isTrue()

        viewModel.start(euro, "Cash")
        advanceUntilIdle()
        coVerify(exactly = 1) { setUp(euro, "Cash") }
    }

    @Test
    fun `when it does not work the user can try again`() = runTest(testDispatcher) {
        coEvery { setUp(any(), any()) } returns Result.failure(IllegalStateException("disk full"))
        viewModel.start(euro, "Cash")
        advanceUntilIdle()
        assertThat(state.error).isEqualTo(UiText.Resource(R.string.first_start_failed))
        assertThat(state.isStarting).isFalse()
        assertThat(state.isReady).isFalse()

        coEvery { setUp(any(), any()) } returns Result.success(Unit)
        viewModel.start(euro, "Cash")
        assertThat(state.error).isNull()
        advanceUntilIdle()
        assertThat(state.isReady).isTrue()
    }
}
