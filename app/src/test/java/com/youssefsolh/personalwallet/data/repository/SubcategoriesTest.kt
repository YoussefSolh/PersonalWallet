package com.youssefsolh.personalwallet.data.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.data.local.CurrentUserProvider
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
import com.youssefsolh.personalwallet.domain.model.User
import com.youssefsolh.personalwallet.domain.repository.AuthRepository
import com.youssefsolh.personalwallet.domain.usecase.CreateCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteCategoryUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateCategoryUseCase
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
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

    private val auth: AuthRepository = mockk()
    private val users = CurrentUserProvider(auth)
    private val runner = RoomTransactionRunner(database, users)
    private val categories = CategoryRepositoryImpl(database.categoryDao(), users)

    private val create = CreateCategoryUseCase(categories, runner)
    private val update = UpdateCategoryUseCase(categories, runner)
    private val delete = DeleteCategoryUseCase(categories, runner)

    @Before
    fun setup() {
        every { auth.getCurrentUser() } returns flowOf(User(id = "alex", email = "", displayName = null))
        coEvery { auth.getDeviceGuestId() } returns "guest_1"
    }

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
}
