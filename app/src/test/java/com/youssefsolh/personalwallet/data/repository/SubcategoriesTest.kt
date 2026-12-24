package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.DataOwner
import com.youssefsolh.personalwallet.data.local.RoomTransactionRunner
import com.youssefsolh.personalwallet.data.local.WalletDatabase
import com.youssefsolh.personalwallet.data.local.entity.toEntity
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.TransactionType.EXPENSE
import com.youssefsolh.personalwallet.domain.model.TransactionType.INCOME
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateCategoryUseCase
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The rules for subcategories, on a real database in memory. */
@RunWith(RobolectricTestRunner::class)
class SubcategoriesTest {

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(),
        WalletDatabase::class.java
    ).allowMainThreadQueries().build()

    private val owner: DataOwner = mockk { coEvery { id() } returns "alex" }
    private val runner = RoomTransactionRunner(database, owner)
    private val categories = CategoryRepositoryImpl(database.categoryDao(), owner)

    private val create = CreateCategoryUseCase(categories, runner)
    private val update = UpdateCategoryUseCase(categories, runner)
    private val delete = DeleteCategoryUseCase(categories, runner)

    @After
    fun close() = database.close()

    private fun category(id: String, parent: String? = null, type: TransactionType = EXPENSE) =
        Category(id = id, name = id, icon = "x", color = "#FFFFFF", type = type, isCustom = true, parentId = parent)

    private suspend fun parentOf(id: String) = categories.getCategoryById(id)!!.parentId

    private suspend fun assertRefused(change: suspend () -> Unit) {
        val error = try {
            change()
            null
        } catch (e: DomainException) {
            e.error
        }
        assertThat(error).isEqualTo(DomainError.CATEGORY_PARENT_NOT_POSSIBLE)
    }

    @Test
    fun `a category belongs to a main category of its own type, and only one level deep`() = runBlocking {
        create(category("transport"))
        create(category("fuel", parent = "transport"))
        create(category("pay", type = INCOME))
        assertThat(parentOf("fuel")).isEqualTo("transport")

        // Below a subcategory, below another type, below something that does not exist, below itself
        assertRefused { create(category("diesel", parent = "fuel")) }
        assertRefused { create(category("bonus", parent = "transport", type = INCOME)) }
        assertRefused { create(category("lost", parent = "gone")) }
        assertRefused { update(category("transport", parent = "transport")) }
        // Something belongs to it already
        create(category("travel"))
        assertRefused { update(category("transport", parent = "travel")) }
        assertThat(categories.getCategoryById("diesel")).isNull()
        assertThat(parentOf("transport")).isNull()

        update(category("fuel", parent = "travel"))
        assertThat(parentOf("fuel")).isEqualTo("travel")
        update(category("fuel"))
        assertThat(parentOf("fuel")).isNull()
    }

    @Test
    fun `a built-in category can have subcategories of the user`() = runBlocking {
        val builtIn = Category(id = "expense_transport", name = "Transportation", icon = "x", color = "#FFFFFF", type = EXPENSE, isDefault = true)
        val ofTheApp = SystemCategories.all().first { it.id == SystemCategories.ADJUSTMENT_EXPENSE }
        database.categoryDao().insertCategory(builtIn.toEntity("default"))
        database.categoryDao().insertCategory(ofTheApp.toEntity("default"))

        create(category("fuel", parent = "expense_transport"))
        assertThat(parentOf("fuel")).isEqualTo("expense_transport")
        assertRefused { create(category("odd", parent = ofTheApp.id)) }
    }

    @Test
    fun `when a main category is deleted, what belonged to it stands on its own`() = runBlocking {
        create(category("transport"))
        create(category("fuel", parent = "transport"))
        create(category("other"))
        create(category("child", parent = "other"))

        delete("transport").getOrThrow()

        val left = categories.getCategoriesByType(EXPENSE).first()
        assertThat(left.map { it.id }).containsExactly("fuel", "other", "child")
        assertThat(parentOf("fuel")).isNull()
        assertThat(parentOf("child")).isEqualTo("other")
        // Earlier entries still find its name
        assertThat(categories.getCategoryById("transport")).isNull()
        assertThat(categories.getCategoryEvenIfDeleted("transport")!!.name).isEqualTo("transport")
        assertThat(categories.getCategoryEvenIfDeleted("transport")!!.isDeleted).isTrue()
    }

    @Test
    fun `a deleted category comes back with what belonged to it`() = runBlocking {
        create(category("transport"))
        create(category("fuel", parent = "transport"))
        create(category("tickets", parent = "transport"))
        create(category("travel"))
        val deleted = delete("transport").getOrThrow()
        // One of them has found another place in the meantime
        update(category("tickets", parent = "travel"))

        delete.undo(deleted).getOrThrow()

        assertThat(categories.getCategoryById("transport")!!.name).isEqualTo("transport")
        assertThat(parentOf("fuel")).isEqualTo("transport")
        assertThat(parentOf("tickets")).isEqualTo("travel")
    }

    @Test
    fun `a deleted subcategory comes back where it was, if that is still a main category`() = runBlocking {
        create(category("transport"))
        create(category("fuel", parent = "transport"))
        create(category("diesel", parent = "transport"))
        create(category("travel"))
        delete.undo(delete("fuel").getOrThrow()).getOrThrow()
        assertThat(parentOf("fuel")).isEqualTo("transport")

        val fuel = delete("fuel").getOrThrow()
        delete("diesel").getOrThrow()
        update(category("transport", parent = "travel"))
        delete.undo(fuel).getOrThrow()
        assertThat(parentOf("fuel")).isNull()

        // The same when its main category is gone altogether
        update(category("transport"))
        update(category("fuel", parent = "transport"))
        val again = delete("fuel").getOrThrow()
        delete("transport").getOrThrow()
        delete.undo(again).getOrThrow()
        assertThat(parentOf("fuel")).isNull()
    }

    @Test
    fun `it also comes back when the deleted ones have been cleared away in the meantime`() = runBlocking {
        create(category("transport"))
        create(category("fuel", parent = "transport"))
        val transport = categories.getCategoryById("transport")
        val deleted = delete("transport").getOrThrow()
        assertThat(database.categoryDao().deleteForGood(deletedBefore = Long.MAX_VALUE)).isEqualTo(1)

        delete.undo(deleted).getOrThrow()

        assertThat(categories.getCategoryById("transport")).isEqualTo(transport)
        assertThat(parentOf("fuel")).isEqualTo("transport")
    }

    @Test
    fun `a category that is not there is not deleted`() = runBlocking {
        val error = delete("gone").exceptionOrNull() as DomainException
        assertThat(error.error).isEqualTo(DomainError.CATEGORY_NOT_FOUND)
    }
}
