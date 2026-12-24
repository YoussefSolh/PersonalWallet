package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateCategoryUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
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
class AddCategoryViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(testDispatcher)

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    private val createCategoryUseCase: CreateCategoryUseCase = mockk(relaxed = true)
    private val updateCategoryUseCase: UpdateCategoryUseCase = mockk(relaxed = true)
    private val getCategoryByIdUseCase: GetCategoryByIdUseCase = mockk()
    private val viewModel by lazy {
        AddCategoryViewModel(createCategoryUseCase, updateCategoryUseCase, getCategoryByIdUseCase)
    }
    private val state get() = viewModel.uiState.value

    private val hobbies = Category(
        id = "c1",
        name = "Hobbies",
        icon = "🎨",
        color = "#009688",
        type = TransactionType.EXPENSE,
        isCustom = true
    )

    @Test
    fun `a name is required`() = runTest(testDispatcher) {
        viewModel.start(null)
        viewModel.onNameChanged("   ")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.nameError).isEqualTo(UiText.Resource(R.string.error_category_name_required))
        coVerify(exactly = 0) { createCategoryUseCase(any()) }
    }

    @Test
    fun `tapping save twice creates one category`() = runTest(testDispatcher) {
        viewModel.start(null)
        viewModel.onNameChanged(" Hobbies ")
        viewModel.onTypeChanged(TransactionType.INCOME)
        viewModel.save()
        viewModel.save()
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.isSaved).isTrue()
        coVerify(exactly = 1) {
            createCategoryUseCase(match { it.name == "Hobbies" && it.type == TransactionType.INCOME && it.isCustom })
        }
    }

    @Test
    fun `editing keeps the id and the type`() = runTest(testDispatcher) {
        coEvery { getCategoryByIdUseCase("c1") } returns hobbies
        viewModel.start("c1")
        advanceUntilIdle()
        assertThat(state.name).isEqualTo("Hobbies")

        viewModel.onTypeChanged(TransactionType.INCOME)
        viewModel.onNameChanged("Painting")
        viewModel.save()
        advanceUntilIdle()

        coVerify {
            updateCategoryUseCase(
                match { it.id == "c1" && it.name == "Painting" && it.type == TransactionType.EXPENSE }
            )
        }
    }

    @Test
    fun `a category that is gone can not be edited`() = runTest(testDispatcher) {
        coEvery { getCategoryByIdUseCase("c1") } returns null
        viewModel.start("c1")
        advanceUntilIdle()

        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_category_not_found))
    }

    @Test
    fun `a failed save can be tried again`() = runTest(testDispatcher) {
        coEvery { createCategoryUseCase(any()) } throws IllegalStateException("disk")
        viewModel.start(null)
        viewModel.onNameChanged("Hobbies")
        viewModel.save()
        advanceUntilIdle()

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.category_save_failed))
        assertThat(state.isSaving).isFalse()
        assertThat(state.isSaved).isFalse()
    }
}
