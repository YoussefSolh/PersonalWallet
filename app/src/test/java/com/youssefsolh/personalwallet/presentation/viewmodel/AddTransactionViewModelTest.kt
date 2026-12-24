package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.testutil.LocaleRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.math.BigDecimal
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class AddTransactionViewModelTest {

    @get:Rule
    val locale = LocaleRule()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: AddTransactionViewModel
    private val addTransactionUseCase: AddTransactionUseCase = mockk()
    private val getCategoriesUseCase: GetCategoriesUseCase = mockk()
    private val getAllWalletsUseCase: GetAllWalletsUseCase = mockk()
    private val getTransactionByIdUseCase: GetTransactionByIdUseCase = mockk()
    private val updateTransactionUseCase: UpdateTransactionUseCase = mockk()

    private val everyday = Wallet(id = "w1", name = "Everyday", balance = BigDecimal("500.00"), currency = "USD", currencySymbol = "$")
    private val savings = Wallet(id = "w2", name = "Savings", balance = BigDecimal("900.00"), currency = "EUR", currencySymbol = "€")
    private val food = Category(id = "food", name = "Food", icon = "🍔", color = "#FF0000", type = TransactionType.EXPENSE)
    private val salary = Category(id = "salary", name = "Salary", icon = "💼", color = "#00FF00", type = TransactionType.INCOME)

    private val saved = slot<Transaction>()
    private val previousTimeZone = TimeZone.getDefault()

    @Before
    fun setup() {
        // Picking a date keeps the time of day, which daylight saving would make ambiguous
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Dispatchers.setMain(testDispatcher)
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(everyday, savings))
        coEvery { getCategoriesUseCase(TransactionType.EXPENSE) } returns flowOf(listOf(food))
        coEvery { getCategoriesUseCase(TransactionType.INCOME) } returns flowOf(listOf(salary))
        coEvery { addTransactionUseCase(capture(saved)) } returns Result.success(Unit)
        viewModel = AddTransactionViewModel(
            addTransactionUseCase,
            getCategoriesUseCase,
            getAllWalletsUseCase,
            getTransactionByIdUseCase,
            updateTransactionUseCase
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(previousTimeZone)
    }

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    private fun startNew() {
        viewModel.start("w1", null)
        idle()
    }

    private fun startEditing(transaction: Transaction, openedFrom: String = "w1") {
        coEvery { getTransactionByIdUseCase(transaction.id) } returns transaction
        viewModel.start(openedFrom, transaction.id)
        idle()
    }

    private fun stored(
        type: TransactionType = TransactionType.EXPENSE,
        from: String? = "w1",
        to: String? = null,
        categoryId: String = "food",
        description: String = "Lunch",
        isDebt: Boolean = false,
        debtSettled: Boolean = false
    ) = Transaction(
        id = "tx1",
        amount = BigDecimal("12.50"),
        type = type,
        description = description,
        categoryId = categoryId,
        fromWalletId = from,
        toWalletId = to,
        isDebt = isDebt,
        debtSettled = debtSettled,
        relatedTransactionId = "related",
        timestamp = 1_773_570_600_000L,
        createdAt = 1_000L,
        originalCurrency = "USD",
        defaultCurrency = "USD",
        amountInDefaultCurrency = BigDecimal("12.50"),
        destinationAmount = if (type == TransactionType.TRANSFER) BigDecimal("11.50") else null
    )

    @Test
    fun `a new transaction starts as an expense of the wallet it was opened from`() = runTest {
        startNew()

        val state = viewModel.uiState.value
        assertThat(state.isEditMode).isFalse()
        assertThat(state.isLoading).isFalse()
        assertThat(state.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(state.sourceWallet).isEqualTo(everyday)
        assertThat(state.otherWallets).containsExactly(savings)
        assertThat(state.categories).containsExactly(food)
        assertThat(state.selectedCategory).isNull()
    }

    @Test
    fun `changing the type loads its categories and drops the chosen one`() = runTest {
        startNew()
        viewModel.onCategorySelected(food)

        viewModel.onTypeSelected(TransactionType.INCOME)
        idle()

        val state = viewModel.uiState.value
        assertThat(state.type).isEqualTo(TransactionType.INCOME)
        assertThat(state.categories).containsExactly(salary)
        assertThat(state.categoryId).isNull()

        viewModel.onTypeSelected(TransactionType.TRANSFER)
        idle()
        assertThat(viewModel.uiState.value.categories).isEmpty()
    }

    @Test
    fun `a second tap on save after it worked does not save again`() = runTest {
        startNew()
        viewModel.onAmountChanged("12.50")
        viewModel.onCategorySelected(food)
        viewModel.save()
        idle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()

        // The screen is closing, but the button can still be hit
        viewModel.save()
        idle()

        coVerify(exactly = 1) { addTransactionUseCase(any()) }
    }

    @Test
    fun `an expense is saved against the source wallet`() = runTest {
        startNew()
        viewModel.onAmountChanged("12,5")
        viewModel.onCategorySelected(food)
        viewModel.onDescriptionChanged("  Lunch ")

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("12.50"))
        assertThat(saved.captured.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(saved.captured.description).isEqualTo("Lunch")
        assertThat(saved.captured.categoryId).isEqualTo("food")
        assertThat(saved.captured.fromWalletId).isEqualTo("w1")
        assertThat(saved.captured.toWalletId).isNull()
        assertThat(saved.captured.timestamp).isEqualTo(viewModel.uiState.value.timestamp)
    }

    /** Its photos are already kept under this id while the form is open. */
    @Test
    fun `a new transaction is saved under the id it had on the form`() = runTest {
        startNew()
        val recordId = viewModel.uiState.value.recordId
        viewModel.onAmountChanged("12.50")
        viewModel.onCategorySelected(food)
        viewModel.save()
        idle()
        assertThat(saved.captured.id).isEqualTo(recordId)
        // The next one gets another
        assertThat(AddTransactionUiState().recordId).isNotEqualTo(recordId)
    }

    @Test
    fun `income goes into the source wallet`() = runTest {
        startNew()
        viewModel.onTypeSelected(TransactionType.INCOME)
        idle()
        viewModel.onAmountChanged("2000")
        viewModel.onCategorySelected(salary)

        viewModel.save()
        idle()

        assertThat(saved.captured.type).isEqualTo(TransactionType.INCOME)
        assertThat(saved.captured.fromWalletId).isNull()
        assertThat(saved.captured.toWalletId).isEqualTo("w1")
    }

    @Test
    fun `the description can be left empty`() = runTest {
        startNew()
        viewModel.onAmountChanged("3")
        viewModel.onCategorySelected(food)

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.descriptionError).isNull()
        assertThat(saved.captured.description).isEmpty()
    }

    @Test
    fun `a transfer needs a destination and is saved with the transfer category`() = runTest {
        startNew()
        viewModel.onTypeSelected(TransactionType.TRANSFER)
        viewModel.onAmountChanged("40")

        viewModel.save()
        assertThat(viewModel.uiState.value.destinationError)
            .isEqualTo(UiText.Resource(R.string.error_destination_required))
        assertThat(viewModel.uiState.value.categoryError).isNull()

        viewModel.onDestinationSelected(savings)
        assertThat(viewModel.uiState.value.destinationError).isNull()
        viewModel.save()
        idle()

        assertThat(saved.captured.type).isEqualTo(TransactionType.TRANSFER)
        assertThat(saved.captured.categoryId).isEqualTo(SystemCategories.TRANSFER)
        assertThat(saved.captured.fromWalletId).isEqualTo("w1")
        assertThat(saved.captured.toWalletId).isEqualTo("w2")
        assertThat(saved.captured.destinationAmount).isNull()
    }

    @Test
    fun `problems are reported per field and nothing is saved`() = runTest {
        startNew()
        viewModel.onAmountChanged("0")

        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_not_positive))
        assertThat(state.categoryError).isEqualTo(UiText.Resource(R.string.error_category_required))
        assertThat(state.isSaved).isFalse()
        assertThat(state.isSaving).isFalse()
        coVerify(exactly = 0) { addTransactionUseCase(any()) }

        viewModel.onAmountChanged("5")
        assertThat(viewModel.uiState.value.amountError).isNull()
    }

    @Test
    fun `a refused save explains why and keeps the form`() = runTest {
        coEvery { addTransactionUseCase(any()) } returns Result.failure(DomainException(DomainError.WALLET_NOT_FOUND))
        startNew()
        viewModel.onAmountChanged("5")
        viewModel.onCategorySelected(food)

        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isSaved).isFalse()
        assertThat(state.isSaving).isFalse()
        assertThat(state.amount).isEqualTo("5")
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.error_wallet_not_found))
    }

    @Test
    fun `picking a date keeps the time of day`() = runTest {
        startNew()
        val before = viewModel.uiState.value.timestamp
        val pickedDay = PickerDates.toPickerMillis(before) - 3L * 24 * 60 * 60 * 1000

        viewModel.onDatePicked(pickedDay)

        val after = viewModel.uiState.value.timestamp
        assertThat(PickerDates.toPickerMillis(after)).isEqualTo(pickedDay)
        assertThat(PickerDates.fromPickerMillis(PickerDates.toPickerMillis(before), after)).isEqualTo(before)
    }

    @Test
    fun `editing fills the form from the stored transaction`() = runTest {
        startEditing(stored())

        val state = viewModel.uiState.value
        assertThat(state.recordId).isEqualTo("tx1")
        assertThat(state.isEditMode).isTrue()
        assertThat(state.isLoading).isFalse()
        assertThat(state.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(state.amount).isEqualTo("12.50")
        assertThat(state.description).isEqualTo("Lunch")
        assertThat(state.selectedCategory).isEqualTo(food)
        assertThat(state.timestamp).isEqualTo(1_773_570_600_000L)
    }

    @Test
    fun `an edit changes only what is on the form`() = runTest {
        val original = stored()
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(original, capture(edited)) } returns Result.success(Unit)
        startEditing(original)

        viewModel.onAmountChanged("20")
        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.isSaved).isTrue()
        assertThat(edited.captured).isEqualTo(original.copy(amount = BigDecimal("20.00")))
        coVerify(exactly = 0) { addTransactionUseCase(any()) }
    }

    @Test
    fun `a transfer opened from the receiving wallet keeps its own source`() = runTest {
        val transfer = stored(type = TransactionType.TRANSFER, from = "w2", to = "w1", categoryId = SystemCategories.TRANSFER)
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(transfer, capture(edited)) } returns Result.success(Unit)

        startEditing(transfer, openedFrom = "w1")

        val state = viewModel.uiState.value
        assertThat(state.sourceWallet).isEqualTo(savings)
        assertThat(state.destinationWallet).isEqualTo(everyday)

        viewModel.onDescriptionChanged("Top up")
        viewModel.save()
        idle()

        assertThat(edited.captured.fromWalletId).isEqualTo("w2")
        assertThat(edited.captured.toWalletId).isEqualTo("w1")
        assertThat(edited.captured.destinationAmount).isEqualTo(BigDecimal("11.50"))
        assertThat(edited.captured.description).isEqualTo("Top up")
    }

    @Test
    fun `a debt keeps its flags and needs a description`() = runTest {
        val debt = stored(
            type = TransactionType.TRANSFER, from = "w1", to = "w2",
            categoryId = SystemCategories.TRANSFER, description = "Lent to Sam", isDebt = true
        )
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(debt, capture(edited)) } returns Result.success(Unit)
        startEditing(debt)
        assertThat(viewModel.uiState.value.descriptionRequired).isTrue()

        viewModel.onDescriptionChanged(" ")
        viewModel.save()
        assertThat(viewModel.uiState.value.descriptionError)
            .isEqualTo(UiText.Resource(R.string.error_description_required))

        viewModel.onDescriptionChanged("Lent to Sam for rent")
        viewModel.save()
        idle()

        assertThat(edited.captured.isDebt).isTrue()
        assertThat(edited.captured.relatedTransactionId).isEqualTo("related")
        assertThat(edited.captured.description).isEqualTo("Lent to Sam for rent")
    }

    @Test
    fun `a settlement stays a settlement and loses the text older versions put in front`() = runTest {
        val settlement = stored(
            type = TransactionType.TRANSFER, from = "w2", to = "w1",
            categoryId = SystemCategories.SETTLEMENT, description = "Debt Settlement: Lent to Sam"
        )
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(settlement, capture(edited)) } returns Result.success(Unit)
        startEditing(settlement)
        assertThat(viewModel.uiState.value.description).isEqualTo("Lent to Sam")

        viewModel.save()
        idle()

        assertThat(edited.captured.categoryId).isEqualTo(SystemCategories.SETTLEMENT)
        assertThat(edited.captured.description).isEqualTo("Lent to Sam")
    }

    @Test
    fun `a balance adjustment can be edited without choosing another category`() = runTest {
        val adjustment = stored(categoryId = SystemCategories.ADJUSTMENT_EXPENSE, description = "")
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(adjustment, capture(edited)) } returns Result.success(Unit)
        startEditing(adjustment)
        // The app's own categories are not in the list the user picks from
        assertThat(viewModel.uiState.value.selectedCategory).isNull()

        viewModel.onAmountChanged("30")
        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.categoryError).isNull()
        assertThat(edited.captured.categoryId).isEqualTo(SystemCategories.ADJUSTMENT_EXPENSE)
    }

    @Test
    fun `changing a debt into an expense stops it being a debt`() = runTest {
        val debt = stored(
            type = TransactionType.TRANSFER, from = "w1", to = "w2",
            categoryId = SystemCategories.TRANSFER, description = "Lent to Sam", isDebt = true
        )
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(debt, capture(edited)) } returns Result.success(Unit)
        startEditing(debt)

        viewModel.onTypeSelected(TransactionType.EXPENSE)
        idle()
        viewModel.onCategorySelected(food)
        viewModel.save()
        idle()

        assertThat(edited.captured.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(edited.captured.isDebt).isFalse()
        assertThat(edited.captured.toWalletId).isNull()
        assertThat(edited.captured.destinationAmount).isNull()
    }

    @Test
    fun `a transaction that no longer exists shows an error instead of the form`() = runTest {
        coEvery { getTransactionByIdUseCase("gone") } returns null

        viewModel.start("w1", "gone")
        idle()

        val state = viewModel.uiState.value
        assertThat(state.isLoading).isFalse()
        assertThat(state.loadError).isEqualTo(UiText.Resource(R.string.error_transaction_not_found))
    }

    @Test
    fun `a refused edit explains why`() = runTest {
        val original = stored()
        coEvery { updateTransactionUseCase(any(), any()) } returns
            Result.failure(DomainException(DomainError.DEBT_SETTLED_CANNOT_EDIT))
        startEditing(original)

        viewModel.save()
        idle()

        assertThat(viewModel.uiState.value.isSaved).isFalse()
        assertThat(viewModel.uiState.value.message).isEqualTo(UiText.Resource(R.string.error_debt_settled_edit))
    }

    @Test
    fun `an amount has as many decimals as the currency of the wallet`() = runTest {
        val yen = everyday.copy(id = "yen", currency = "JPY", currencySymbol = "¥", currencyDecimals = 0)
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(yen))
        viewModel.start("yen", null)
        idle()
        viewModel.onCategorySelected(food)

        viewModel.onAmountChanged("1250.5")
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError)
            .isEqualTo(UiText.Resource(R.string.error_amount_whole_only, listOf("1,250")))

        viewModel.onAmountChanged("1250")
        viewModel.save()
        idle()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("1250"))
    }

    @Test
    fun `an amount with more decimals than its currency has now stays as it is while nobody changes it`() = runTest {
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(any(), capture(edited)) } returns Result.success(Unit)
        startEditing(stored().copy(amount = BigDecimal("12.505")))
        assertThat(viewModel.uiState.value.amount).isEqualTo("12.505")

        viewModel.onAmountChanged("12.504")
        viewModel.save()
        assertThat(viewModel.uiState.value.amountError)
            .isEqualTo(UiText.Resource(R.string.error_amount_too_many_decimals, listOf("1,250.50")))

        viewModel.onAmountChanged("12.505")
        viewModel.onDescriptionChanged("Dinner")
        viewModel.save()
        idle()
        assertThat(edited.captured.amount).isEqualTo(BigDecimal("12.505"))
        assertThat(edited.captured.description).isEqualTo("Dinner")
    }
}
