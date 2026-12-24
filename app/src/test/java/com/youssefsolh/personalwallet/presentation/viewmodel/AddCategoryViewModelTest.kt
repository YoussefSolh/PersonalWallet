package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateCategoryUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
    private val getCategoriesUseCase: GetCategoriesUseCase = mockk()
    private val expenses = MutableStateFlow(emptyList<Category>())
    private val viewModel by lazy {
        coEvery { getCategoriesUseCase(TransactionType.EXPENSE) } returns expenses
        coEvery { getCategoriesUseCase(TransactionType.INCOME) } returns flowOf(listOf(pay))
        AddCategoryViewModel(createCategoryUseCase, updateCategoryUseCase, getCategoryByIdUseCase, getCategoriesUseCase)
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
    private val leisure = hobbies.copy(id = "leisure", name = "Leisure")
    private val painting = hobbies.copy(id = "painting", name = "Painting", parentId = "c1")
    private val pay = hobbies.copy(id = "pay", name = "Pay", type = TransactionType.INCOME)

    @Test
    fun `a new category can belong to a main category of its type`() = runTest(testDispatcher) {
        expenses.value = listOf(hobbies, painting, leisure)
        viewModel.start(null, TransactionType.EXPENSE, initialName = "Climbing")
        advanceUntilIdle()
        assertThat(state.name).isEqualTo("Climbing")
        assertThat(state.possibleParents).containsExactly(hobbies, leisure)

        // The choice does not carry over to another type
        viewModel.onParentChanged(hobbies)
        viewModel.onTypeChanged(TransactionType.INCOME)
        advanceUntilIdle()
        assertThat(state.parentId).isNull()
        assertThat(state.possibleParents).containsExactly(pay)

        viewModel.onTypeChanged(TransactionType.EXPENSE)
        advanceUntilIdle()
        viewModel.onParentChanged(leisure)
        viewModel.save()
        advanceUntilIdle()
        coVerify { createCategoryUseCase(match { it.name == "Climbing" && it.parentId == "leisure" }) }
    }

    @Test
    fun `a category others belong to can not belong to another one`() = runTest(testDispatcher) {
        expenses.value = listOf(hobbies, painting, leisure)
        coEvery { getCategoryByIdUseCase("c1") } returns hobbies
        viewModel.start("c1")
        advanceUntilIdle()
        assertThat(state.hasSubcategories).isTrue()
        assertThat(state.possibleParents).containsExactly(leisure)
    }

    @Test
    fun `editing a subcategory keeps it below its main category, or takes it out`() = runTest(testDispatcher) {
        expenses.value = listOf(hobbies, painting, leisure)
        coEvery { getCategoryByIdUseCase("painting") } returns painting
        viewModel.start("painting")
        // Saved before the other categories have been read
        viewModel.uiState.first { !it.isLoading }
        viewModel.save()
        advanceUntilIdle()
        coVerify { updateCategoryUseCase(match { it.id == "painting" && it.parentId == "c1" }) }
    }

    @Test
    fun `a subcategory can become a main category, and does when its main category is gone`() = runTest(testDispatcher) {
        expenses.value = listOf(painting, leisure)
        coEvery { getCategoryByIdUseCase("painting") } returns painting
        viewModel.start("painting")
        advanceUntilIdle()
        assertThat(state.parent).isNull()
        viewModel.save()
        advanceUntilIdle()
        coVerify { updateCategoryUseCase(match { it.id == "painting" && it.parentId == null }) }
    }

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
