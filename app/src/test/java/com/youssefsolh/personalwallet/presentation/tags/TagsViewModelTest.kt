package com.youssefsolh.personalwallet.presentation.tags

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.repository.TagRepositoryImpl
import com.youssefsolh.personalwallet.domain.usecase.ChangeTagUseCase
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.RoomWallet
import com.youssefsolh.personalwallet.testutil.RoomWallet.Companion.expense
import com.youssefsolh.personalwallet.testutil.finish
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.Executors

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TagsViewModelTest {

    private val room = RoomWallet()
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val repository = TagRepositoryImpl(room.database.tagDao(), room.owner)
    private lateinit var viewModel: TagsViewModel

    @Before
    fun setUp() = runBlocking<Unit> {
        Dispatchers.setMain(main)
        room.setUp()
        room.add(expense("a", "1.00").copy(tags = listOf("Zoo", "École"))).getOrThrow()
        room.add(expense("b", "1.00", time = 2_000).copy(tags = listOf("Farm"))).getOrThrow()
        viewModel = TagsViewModel(repository, ChangeTagUseCase(repository, room.runner))
        waitFor { it.names == listOf("École", "Farm", "Zoo") }
    }

    @After
    fun tearDown() {
        viewModel.finish()
        Dispatchers.resetMain()
        main.close()
        room.close()
    }

    private val TagsUiState.names get() = tags.map { it.name }

    private fun waitFor(condition: (TagsUiState) -> Boolean): TagsUiState =
        runBlocking { withTimeout(10_000) { viewModel.uiState.first(condition) } }

    @Test
    fun `a renamed tag, and back`() {
        viewModel.rename("Zoo", "Animals")
        val state = waitFor { it.message != null && "Animals" in it.names }
        assertThat(state.message).isEqualTo(uiText(R.string.tag_renamed))
        viewModel.undo(state.undoable!!)
        waitFor { it.names == listOf("École", "Farm", "Zoo") }
    }

    @Test
    fun `the name of another tag says that the two are one now`() {
        viewModel.rename("Zoo", "farm")
        val state = waitFor { it.message != null && it.names == listOf("École", "Farm") }
        assertThat(state.message).isEqualTo(uiText(R.string.tags_joined))
        assertThat(state.tags.last().uses).isEqualTo(2)
    }

    @Test
    fun `a deleted tag, and back`() {
        viewModel.delete("Zoo")
        val state = waitFor { it.message != null && it.names == listOf("École", "Farm") }
        assertThat(state.message).isEqualTo(uiText(R.string.tag_deleted))
        viewModel.undo(state.undoable!!)
        waitFor { "Zoo" in it.names }
        viewModel.onMessageShown()
        assertThat(viewModel.uiState.value.undoable).isNull()
    }

    @Test
    fun `the same name again does nothing`() {
        viewModel.rename("Zoo", " Zoo ")
        viewModel.rename("Zoo", "")
        assertThat(viewModel.uiState.value.isBusy).isFalse()
        assertThat(viewModel.uiState.value.message).isNull()
    }
}
