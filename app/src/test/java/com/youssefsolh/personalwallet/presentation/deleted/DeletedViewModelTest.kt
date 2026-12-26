package com.youssefsolh.personalwallet.presentation.deleted

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.repository.AttachmentRepository
import com.youssefsolh.personalwallet.domain.usecase.DeleteWalletUseCase
import com.youssefsolh.personalwallet.domain.usecase.RecentlyDeletedUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.finish
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Choosing some of what was deleted, and what is said afterwards. On a real database that tells the page about every change. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DeletedViewModelTest {

    private val room = RoomWallet()
    private val attachments: AttachmentRepository = mockk(relaxed = true)
    private lateinit var viewModel: DeletedViewModel

    @Before
    fun setUp() = runBlocking {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        room.setUp()
        listOf("shop", "coffee", "bus").forEach { room.add(expense(it, "10.00")).getOrThrow() }
        room.add(expense("rent", "600.00", from = "bank")).getOrThrow()
        listOf("shop", "coffee", "bus").forEach { room.delete(room.stored(it)).getOrThrow() }
        viewModel = DeletedViewModel(
            RecentlyDeletedUseCase(room.transactions, room.wallets, attachments, room.list, room.shared, room.runner), Dispatchers.IO
        )
    }

    @After
    fun tearDown() {
        viewModel.finish()
        Dispatchers.resetMain()
        room.close()
    }

    private fun waitFor(condition: (DeletedUiState) -> Boolean): DeletedUiState =
        runBlocking { withTimeout(10_000) { viewModel.uiState.first(condition) } }

    private fun show() {
        viewModel.onShown()
        waitFor { !it.isLoading }
    }

    @Test
    fun `chosen ones come back and leave the list`() = runBlocking {
        show()
        assertThat(viewModel.uiState.value.entries).hasSize(3)
        viewModel.onToggled("shop")
        viewModel.onToggled("bus")
        viewModel.onToggled("coffee")
        viewModel.onToggled("coffee")
        assertThat(viewModel.uiState.value.chosen).containsExactly("shop", "bus")

        viewModel.putBack()
        // A second tap that comes too soon
        viewModel.putBack()

        val after = waitFor { it.message != null && it.entries.size == 1 }
        assertThat(after.message).isEqualTo(UiText.Counted(R.plurals.deleted_put_back, 2))
        assertThat(after.chosen).isEmpty()
        assertThat(after.isWorking).isFalse()
        room.assertBalances("cash" to "80.00")
        viewModel.onMessageShown()
        assertThat(viewModel.uiState.value.message).isNull()
    }

    @Test
    fun `a second tap before the list has followed does nothing`() {
        val slowList: RecentlyDeletedUseCase = mockk()
        coEvery { slowList.observe(any()) } returns emptyFlow()
        coEvery { slowList.putBack(any()) } returns Result.success(0)
        val page = DeletedViewModel(slowList, Dispatchers.IO)
        page.onToggled("shop")

        page.putBack()
        assertThat(page.uiState.value.message).isEqualTo(UiText.Counted(R.plurals.deleted_put_back, 1))
        page.putBack()

        coVerify(exactly = 1) { slowList.putBack(any()) }
        page.finish()
    }

    @Test
    fun `all are chosen with one tap, or none`() {
        show()
        viewModel.onToggled("bus")
        viewModel.onAllToggled()
        assertThat(viewModel.uiState.value.chosen).containsExactly("shop", "coffee", "bus")
        assertThat(viewModel.uiState.value.areAllChosen).isTrue()
        viewModel.onAllToggled()
        assertThat(viewModel.uiState.value.chosen).isEmpty()
    }

    @Test
    fun `deleted for good are the chosen ones, or those that nobody can put back`() = runBlocking {
        DeleteWalletUseCase(room.wallets, room.transactions, room.debitCards, room.runner, room.debts)("bank").getOrThrow()
        show()
        assertThat(viewModel.uiState.value.lostIds).containsExactly("rent")
        viewModel.onToggled("shop")

        viewModel.deleteForGood(DeletedForGood.LOST)
        val withoutLost = waitFor { it.lostIds.isEmpty() && it.message != null }
        assertThat(withoutLost.message).isEqualTo(uiText(R.string.deleted_for_good_done))
        assertThat(withoutLost.entries).hasSize(3)
        assertThat(withoutLost.chosen).containsExactly("shop")

        viewModel.deleteForGood(DeletedForGood.CHOSEN)
        waitFor { it.entries.size == 2 }
        room.assertBalances("cash" to "100.00")
    }

    @Test
    fun `a failure is explained, and the choice stays`() {
        val broken: RecentlyDeletedUseCase = mockk()
        coEvery { broken.observe(any()) } throws IllegalStateException("disk")
        val failing = DeletedViewModel(broken, Dispatchers.IO)
        failing.onShown()
        val state = runBlocking { withTimeout(10_000) { failing.uiState.first { it.loadError != null } } }
        assertThat(state.loadError).isEqualTo(uiText(R.string.deleted_load_failed))

        coEvery { broken.putBack(any()) } returns Result.failure(IllegalStateException("disk full"))
        failing.onToggled("shop")
        failing.putBack()
        assertThat(failing.uiState.value.chosen).containsExactly("shop")
        assertThat(failing.uiState.value.message).isEqualTo(uiText(R.string.deleted_change_failed))
        assertThat(failing.uiState.value.isWorking).isFalse()
        failing.finish()
    }
}
