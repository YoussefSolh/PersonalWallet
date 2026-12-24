package com.youssefsolh.personalwallet.presentation.home

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeletedTransaction
import com.youssefsolh.personalwallet.domain.usecase.UndoDeleteTransactionUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal

/** Deleting from any list, and taking it back. */
@OptIn(ExperimentalCoroutinesApi::class)
class TransactionActionsViewModelTest {

    private val delete: DeleteTransactionUseCase = mockk()
    private val undo: UndoDeleteTransactionUseCase = mockk()
    private val viewModel by lazy { TransactionActionsViewModel(delete, undo) }
    private val state get() = viewModel.uiState.value

    private val lunch = Transaction(
        id = "lunch", amount = BigDecimal("50.00"), type = TransactionType.EXPENSE, description = "Lunch",
        categoryId = "food", fromWalletId = "cash", toWalletId = null
    )

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun `deleting says so and offers a way back`() {
        coEvery { delete(lunch) } returns Result.success(DeletedTransaction(lunch))
        coEvery { undo(DeletedTransaction(lunch)) } returns Result.success(Unit)

        viewModel.delete(lunch)
        assertThat(state).isEqualTo(
            TransactionActionsState(UiText.Resource(R.string.transaction_deleted), DeletedTransaction(lunch))
        )

        viewModel.undo(DeletedTransaction(lunch))
        coVerify { undo(DeletedTransaction(lunch)) }
        viewModel.onMessageShown()
        assertThat(state).isEqualTo(TransactionActionsState())
    }

    @Test
    fun `a refused delete explains why and offers no way back`() {
        coEvery { delete(lunch) } returns Result.failure(DomainException(DomainError.DEBT_SETTLED_CANNOT_DELETE))

        viewModel.delete(lunch)

        assertThat(state).isEqualTo(TransactionActionsState(UiText.Resource(R.string.error_debt_settled_delete)))
    }

    @Test
    fun `what was already gone can not be brought back`() {
        coEvery { delete(lunch) } returns Result.success(null)

        viewModel.delete(lunch)

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.transaction_deleted))
        assertThat(state.undoable).isNull()
    }

    @Test
    fun `a second tap leaves the way back that the first one offers`() {
        coEvery { delete(lunch) } returnsMany listOf(Result.success(DeletedTransaction(lunch)), Result.success(null))

        viewModel.delete(lunch)
        viewModel.delete(lunch)

        assertThat(state.undoable).isEqualTo(DeletedTransaction(lunch))
    }

    @Test
    fun `an undo that is no longer possible is explained`() {
        coEvery { undo(DeletedTransaction(lunch)) } returns Result.failure(DomainException(DomainError.UNDO_NOT_POSSIBLE))

        viewModel.undo(DeletedTransaction(lunch))

        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_undo_not_possible))
    }
}
