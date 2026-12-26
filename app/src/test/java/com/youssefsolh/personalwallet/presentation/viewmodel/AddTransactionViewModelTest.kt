package com.youssefsolh.personalwallet.presentation.viewmodel

import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.error.DomainError
import com.youssefsolh.personalwallet.domain.error.DomainException
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.Currency
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.SystemCategories
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionPart
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.domain.model.hasSoundParts
import com.youssefsolh.personalwallet.domain.repository.CurrencyRepository
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.FindDescriptionsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetAllWalletsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoriesUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetCategoryByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetEntryHabitsUseCase
import com.youssefsolh.personalwallet.domain.usecase.GetTransactionByIdUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.usecase.UpdateTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.PickerDates
import com.youssefsolh.personalwallet.presentation.entry.SavedEntries
import com.youssefsolh.personalwallet.presentation.entry.SentenceWording
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.uiText
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.LocaleRule
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.math.BigDecimal
import java.util.TimeZone
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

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
    private val getCategoryByIdUseCase: GetCategoryByIdUseCase = mockk()
    private val getEntryHabitsUseCase: GetEntryHabitsUseCase = mockk()
    private val findDescriptionsUseCase: FindDescriptionsUseCase = mockk()
    private val currencyRepository: CurrencyRepository = mockk {
        every { getAllCurrencies() } returns flowOf(
            listOf(
                Currency(code = "USD", name = "US Dollar", symbol = "$", isDefault = true),
                Currency(code = "EUR", name = "Euro", symbol = "€", exchangeRateToDefault = BigDecimal("0.92"))
            )
        )
    }
    private val savedEntries = SavedEntries()

    private val everyday = Wallet(id = "w1", name = "Everyday", balance = BigDecimal("500.00"), currency = "USD", currencySymbol = "$")
    private val savings = Wallet(id = "w2", name = "Savings", balance = BigDecimal("900.00"), currency = "EUR", currencySymbol = "€")
    private val holiday = Wallet(id = "goal", name = "Holiday", balance = BigDecimal("40.00"), currency = "USD", currencySymbol = "$", kind = WalletKind.SAVINGS)
    private val food = Category(id = "food", name = "Food", icon = "🍔", color = "#FF0000", type = TransactionType.EXPENSE)
    private val leisure = Category(id = "leisure", name = "Leisure", icon = "🎲", color = "#FF00FF", type = TransactionType.EXPENSE)
    private val salary = Category(id = "salary", name = "Salary", icon = "💼", color = "#00FF00", type = TransactionType.INCOME)

    private val saved = slot<Transaction>()
    private val opened = System.currentTimeMillis()
    private val previousTimeZone = TimeZone.getDefault()

    @Before
    fun setup() {
        // Picking a date keeps the time of day, which daylight saving would make ambiguous
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Dispatchers.setMain(testDispatcher)
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(everyday, savings))
        coEvery { getCategoriesUseCase(TransactionType.EXPENSE) } returns flowOf(listOf(food, leisure))
        coEvery { getCategoriesUseCase(TransactionType.INCOME) } returns flowOf(listOf(salary))
        coEvery { addTransactionUseCase(capture(saved)) } returns Result.success(Unit)
        coEvery { getTransactionByIdUseCase(any()) } returns null
        coEvery { getTransactionByIdUseCase.feeOf(any()) } returns null
        coEvery { getCategoryByIdUseCase.evenIfDeleted(any()) } answers {
            (listOf(food, leisure, salary) + SystemCategories.all()).find { it.id == firstArg<String>() }
        }
        usually()
        viewModel = form()
    }

    private fun form() = AddTransactionViewModel(
        addTransactionUseCase,
        getCategoriesUseCase,
        getAllWalletsUseCase,
        getTransactionByIdUseCase,
        updateTransactionUseCase,
        getCategoryByIdUseCase,
        getEntryHabitsUseCase,
        findDescriptionsUseCase,
        currencyRepository,
        savedEntries,
        mockk(),
        FakeDebitCards(),
        noSharing()
    )

    /** What was written down before, the latest first. */
    private fun usually(vararg entries: PastEntry) {
        coEvery { getEntryHabitsUseCase(any()) } returns EntryHabits(entries.toList(), now = 100L)
        coEvery { findDescriptionsUseCase(any(), any(), any()) } answers {
            entries.filter { it.type == firstArg<TransactionType>() && it.description.startsWith(secondArg<String>(), ignoreCase = true) }
        }
    }

    private fun past(
        description: String,
        amount: String = "3.50",
        category: String = "food",
        wallet: String = "w1",
        type: TransactionType = TransactionType.EXPENSE,
        at: Long = 1
    ) = PastEntry(type, description, category, wallet, BigDecimal(amount), timestamp = at, createdAt = at)

    private val state get() = viewModel.uiState.value

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        TimeZone.setDefault(previousTimeZone)
    }

    private fun idle() = testDispatcher.scheduler.advanceUntilIdle()

    private fun startNew() {
        viewModel.start(walletId = "w1")
        idle()
    }

    private fun startEditing(transaction: Transaction) {
        coEvery { getTransactionByIdUseCase(transaction.id) } returns transaction
        viewModel.start(transactionId = transaction.id)
        idle()
    }

    private fun startRepeating(transaction: Transaction) {
        coEvery { getTransactionByIdUseCase(transaction.id) } returns transaction
        viewModel.start(repeatId = transaction.id)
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
        // An expense that names another transaction would be the fee of a transfer
        relatedTransactionId = "related".takeIf { type == TransactionType.TRANSFER },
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
        assertThat(state.categories).containsExactly(food, leisure)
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
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(everyday, savings, holiday))
        startNew()
        viewModel.onTypeSelected(TransactionType.TRANSFER)
        viewModel.onAmountChanged("40")

        viewModel.save()
        assertThat(viewModel.uiState.value.destinationError)
            .isEqualTo(UiText.Resource(R.string.error_destination_required))

        viewModel.onDestinationSelected(savings)
        assertThat(viewModel.uiState.value.destinationError).isNull()
        viewModel.save()
        idle()

        assertThat(saved.captured.type).isEqualTo(TransactionType.TRANSFER)
        assertThat(saved.captured.categoryId).isEqualTo(SystemCategories.TRANSFER)
        assertThat(saved.captured.fromWalletId).isEqualTo("w1")
        assertThat(saved.captured.toWalletId).isEqualTo("w2")
        assertThat(saved.captured.destinationAmount).isEqualTo(BigDecimal("36.80"))
    }

    @Test
    fun `problems are reported at their field and nothing is saved`() = runTest {
        startNew()
        viewModel.onAmountChanged("0")

        viewModel.save()
        idle()

        val state = viewModel.uiState.value
        assertThat(state.amountError).isEqualTo(UiText.Resource(R.string.error_amount_not_positive))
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
        coEvery { updateTransactionUseCase(transfer, capture(edited), received = BigDecimal("11.50")) } returns Result.success(Unit)

        startEditing(transfer)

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
        coEvery { updateTransactionUseCase(debt, capture(edited), received = BigDecimal("11.50")) } returns Result.success(Unit)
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
        coEvery { updateTransactionUseCase(settlement, capture(edited), received = BigDecimal("11.50")) } returns Result.success(Unit)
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
        // The app's own categories can't be picked, but this one is shown as long as it is chosen
        assertThat(state.categories.map { it.id }).doesNotContain(SystemCategories.ADJUSTMENT_EXPENSE)
        assertThat(state.selectedCategory?.id).isEqualTo(SystemCategories.ADJUSTMENT_EXPENSE)
        assertThat(state.quickCategories.last().id).isEqualTo(SystemCategories.ADJUSTMENT_EXPENSE)
        assertThat(state.canBeRepeated).isFalse()

        viewModel.onAmountChanged("30")
        viewModel.save()
        idle()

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
        viewModel.start(transactionId = "gone")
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

    // Where a new entry begins

    @Test
    fun `opened from anywhere, the form is for an expense of the wallet used last`() = runTest {
        usually(past("Coffee", wallet = "w2", at = 9), past("Coffee", wallet = "w1", at = 5))
        viewModel.start()
        idle()
        assertThat(state.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(state.sourceWallet).isEqualTo(savings)
        assertThat(state.recordId).isNotEmpty()
        assertThat(viewModel.hasChanges.first()).isFalse()

        // A photo is something to lose, even when nothing has been typed
        viewModel.onHasPhotosChanged(true)
        assertThat(viewModel.hasChanges.first()).isTrue()
        viewModel.onHasPhotosChanged(false)
        assertThat(viewModel.hasChanges.first()).isFalse()
    }

    @Test
    fun `when the wallet used last is gone, it is the first one`() = runTest {
        usually(past("Coffee", wallet = "gone"))
        viewModel.start(type = TransactionType.INCOME)
        idle()
        assertThat(state.sourceWallet).isEqualTo(everyday)
        assertThat(state.type).isEqualTo(TransactionType.INCOME)
        assertThat(state.categories).containsExactly(salary)
    }

    @Test
    fun `without a wallet the form asks for one first, and goes on once there is one`() = runTest {
        val wallets = MutableStateFlow(emptyList<Wallet>())
        coEvery { getAllWalletsUseCase() } returns wallets
        viewModel.start()
        assertThat(state.needsWallet).isFalse()
        idle()
        assertThat(state.needsWallet).isTrue()

        wallets.value = listOf(everyday)
        idle()
        assertThat(state.needsWallet).isFalse()
        assertThat(state.sourceWallet).isEqualTo(everyday)
    }

    @Test
    fun `money only gets into savings, and out of them, by a transfer`() = runTest {
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(holiday, everyday))
        viewModel.start()
        idle()
        assertThat(state.sourceWallets).containsExactly(everyday)
        assertThat(state.sourceWallet).isEqualTo(everyday)

        viewModel.onTypeSelected(TransactionType.TRANSFER)
        assertThat(state.sourceWallets).containsExactly(holiday, everyday)
        viewModel.onWalletSelected(holiday)
        assertThat(state.sourceWallet).isEqualTo(holiday)

        viewModel.onTypeSelected(TransactionType.EXPENSE)
        assertThat(state.sourceWallet).isEqualTo(everyday)
    }

    @Test
    fun `with two wallets a transfer goes to the other one, and choosing that one as the source turns it around`() = runTest {
        startNew()
        viewModel.onTypeSelected(TransactionType.TRANSFER)
        assertThat(state.destinationWallet).isEqualTo(savings)

        viewModel.onWalletSelected(savings)
        assertThat(state.destinationWallet).isEqualTo(everyday)
        viewModel.onAmountChanged("5")
        viewModel.save()
        idle()
        assertThat(saved.captured.fromWalletId).isEqualTo("w2")
        assertThat(saved.captured.toWalletId).isEqualTo("w1")
    }

    @Test
    fun `without a category an entry goes under Other`() = runTest {
        startNew()
        viewModel.onAmountChanged("5")
        viewModel.save()
        idle()
        assertThat(state.isSaved).isTrue()
        assertThat(saved.captured.categoryId).isEqualTo("expense_other")
    }

    @Test
    fun `without a category income goes under Other income`() = runTest {
        viewModel.start(type = TransactionType.INCOME)
        idle()
        viewModel.onAmountChanged("5")
        viewModel.save()
        idle()
        assertThat(saved.captured.categoryId).isEqualTo("income_other")
    }

    @Test
    fun `the chosen category is always among the buttons`() = runTest {
        val many = List(8) { food.copy(id = "c$it", name = "Category $it") }
        coEvery { getCategoriesUseCase(TransactionType.EXPENSE) } returns flowOf(many)
        startNew()
        assertThat(state.quickCategories.map { it.id }).containsExactly("c0", "c1", "c2", "c3", "c4", "c5").inOrder()
        viewModel.onCategorySelected(many[7])
        assertThat(state.quickCategories.map { it.id }).containsExactly("c0", "c1", "c2", "c3", "c4", "c7").inOrder()
    }

    // Suggestions

    private fun suggestion(description: String) = state.suggestions.first { it.entry.description == description }

    @Test
    fun `one tap on a suggestion fills in everything, and a tap on another one replaces it`() = runTest {
        usually(past("Coffee", amount = "3.50", wallet = "w2"), past("Lunch", amount = "12", category = "deleted", wallet = "w1", at = 2))
        viewModel.start()
        idle()
        assertThat(state.suggestions.map { it.entry.description }).containsExactly("Lunch", "Coffee")

        viewModel.onSuggestionChosen(suggestion("Coffee"))
        assertThat(listOf(state.description, state.amount, state.categoryId, state.sourceWalletId))
            .containsExactly("Coffee", "3.50", "food", "w2").inOrder()

        // Still there, in case it was the wrong one. Its category is gone, and nothing is left of the first one
        viewModel.onSuggestionChosen(suggestion("Lunch"))
        assertThat(listOf(state.description, state.amount, state.categoryId, state.sourceWalletId))
            .containsExactly("Lunch", "12.00", null, "w1").inOrder()

        viewModel.save()
        idle()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("12.00"))
    }

    @Test
    fun `suggestions go away as soon as something is typed`() = runTest {
        usually(past("Coffee"))
        startNew()
        assertThat(state.suggestions).hasSize(1)
        viewModel.onAmountChanged("1")
        assertThat(state.suggestions).isEmpty()
        viewModel.onAmountChanged("")
        assertThat(state.suggestions).hasSize(1)
        viewModel.onDescriptionChanged("B")
        assertThat(state.suggestions).isEmpty()
    }

    @Test
    fun `a form opened from a wallet stays with it`() = runTest {
        usually(past("Coffee", wallet = "w2", at = 9), past("Tea", wallet = "w1"))
        startNew()
        assertThat(state.suggestions.map { it.entry.description }).containsExactly("Tea")
        viewModel.onSuggestionChosen(suggestion("Tea"))
        assertThat(state.sourceWallet).isEqualTo(everyday)
    }

    @Test
    fun `transfers have no suggestions`() = runTest {
        usually(past("Coffee"))
        startNew()
        viewModel.onTypeSelected(TransactionType.TRANSFER)
        assertThat(state.suggestions).isEmpty()
    }

    private fun type(description: String) {
        viewModel.onDescriptionChanged(description)
        idle()
    }

    @Test
    fun `an earlier description completes the one being typed, and fills in what is still open`() = runTest {
        usually(past("Coffee", amount = "3.50", wallet = "w2"))
        viewModel.start()
        idle()
        type("cof")
        viewModel.onMatchChosen(state.matches.single())
        idle()

        assertThat(listOf(state.description, state.amount, state.categoryId, state.sourceWalletId))
            .containsExactly("Coffee", "3.50", "food", "w2").inOrder()
        assertThat(state.matches).isEmpty()
    }

    @Test
    fun `an earlier description leaves alone what the user has entered`() = runTest {
        usually(past("Coffee", amount = "3.50", wallet = "w1"))
        viewModel.start()
        idle()
        viewModel.onAmountChanged("4.20")
        viewModel.onCategorySelected(leisure)
        viewModel.onWalletSelected(savings)
        type("cof")
        viewModel.onMatchChosen(state.matches.single())

        assertThat(listOf(state.description, state.amount, state.categoryId, state.sourceWalletId))
            .containsExactly("Coffee", "4.20", "leisure", "w2").inOrder()
    }

    @Test
    fun `an amount is not taken over into another currency`() = runTest {
        // Used in dollars, but the form was opened from the wallet in euros
        usually(past("Coffee", amount = "3.50", wallet = "w1"))
        viewModel.start(walletId = "w2")
        idle()
        type("cof")
        viewModel.onMatchChosen(state.matches.single())
        assertThat(state.description).isEqualTo("Coffee")
        assertThat(state.amount).isEmpty()
        assertThat(state.sourceWallet).isEqualTo(savings)
    }

    @Test
    fun `completing the description of a stored entry changes nothing else`() = runTest {
        usually(past("Lunch at work", amount = "9.00", category = "leisure", wallet = "w2"))
        startEditing(stored())
        assertThat(state.suggestions).isEmpty()
        type("Lunch")
        viewModel.onMatchChosen(state.matches.single())
        assertThat(listOf(state.description, state.amount, state.categoryId, state.sourceWalletId))
            .containsExactly("Lunch at work", "12.50", "food", "w1").inOrder()
    }

    @Test
    fun `when earlier entries can't be read the form works without them`() = runTest {
        coEvery { getEntryHabitsUseCase(any()) } throws IllegalStateException("disk")
        coEvery { findDescriptionsUseCase(any(), any(), any()) } throws IllegalStateException("disk")
        viewModel.start()
        idle()
        type("cof")
        assertThat(state.matches).isEmpty()
        assertThat(state.loadError).isNull()
        assertThat(state.sourceWallet).isEqualTo(everyday)
        assertThat(state.quickCategories).containsExactly(food, leisure)
    }

    // Repeating

    @Test
    fun `repeating starts with a copy dated today, under an id of its own`() = runTest {
        startRepeating(stored(description = "Lunch"))
        assertThat(state.isEditMode).isFalse()
        assertThat(listOf(state.description, state.amount, state.categoryId, state.sourceWalletId))
            .containsExactly("Lunch", "12.50", "food", "w1").inOrder()
        assertThat(state.timestamp).isAtLeast(opened)

        viewModel.save()
        idle()
        assertThat(saved.captured.id).isNotEqualTo("tx1")
        assertThat(saved.captured.id).isEqualTo(state.recordId)
        assertThat(saved.captured.timestamp).isAtLeast(opened)
        assertThat(saved.captured.relatedTransactionId).isNull()
        coVerify(exactly = 0) { updateTransactionUseCase(any(), any()) }
    }

    @Test
    fun `a repeated transfer asks where to when that wallet is gone or was a goal that is finished`() = runTest {
        val finished = holiday.copy(id = "done", balance = BigDecimal("0.00"), kind = WalletKind.FINISHED_GOAL)
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(everyday, savings, holiday, finished))
        for (gone in listOf("deleted", "done")) {
            viewModel = form()
            startRepeating(stored(type = TransactionType.TRANSFER, to = gone, categoryId = SystemCategories.TRANSFER))
            assertThat(state.otherWallets).containsExactly(savings, holiday).inOrder()
            assertThat(state.destinationWallet).isNull()
            viewModel.save()
            idle()
            assertThat(state.destinationError).isEqualTo(UiText.Resource(R.string.error_destination_required))
        }
        coVerify(exactly = 0) { addTransactionUseCase(any()) }
    }

    @Test
    fun `an edited transfer stays with the wallet it went to, whatever became of it`() = runTest {
        val finished = holiday.copy(id = "done", balance = BigDecimal("0.00"), kind = WalletKind.FINISHED_GOAL)
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(everyday, savings, finished))
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(any(), capture(edited)) } returns Result.success(Unit)
        startEditing(stored(type = TransactionType.TRANSFER, to = "done", categoryId = SystemCategories.TRANSFER))
        assertThat(state.destinationWallet).isEqualTo(finished)
        viewModel.onDescriptionChanged("For the holiday")
        viewModel.save()
        idle()
        assertThat(edited.captured.toWalletId).isEqualTo("done")
    }

    @Test
    fun `a repeated transfer is converted anew and is not a debt`() = runTest {
        startRepeating(
            stored(type = TransactionType.TRANSFER, from = "w2", to = "w1", categoryId = SystemCategories.TRANSFER, isDebt = true)
        )
        assertThat(state.sourceWallet).isEqualTo(savings)
        assertThat(state.destinationWallet).isEqualTo(everyday)

        viewModel.save()
        idle()
        assertThat(saved.captured.type).isEqualTo(TransactionType.TRANSFER)
        assertThat(saved.captured.destinationAmount).isEqualTo(BigDecimal("13.59"))
        assertThat(saved.captured.isDebt).isFalse()
    }

    @Test
    fun `a copy is not filed under a category that was deleted, nor in a wallet that is gone`() = runTest {
        coEvery { getCategoryByIdUseCase.evenIfDeleted("old") } returns food.copy(id = "old", isDeleted = true)
        startRepeating(stored(categoryId = "old", from = "gone"))
        assertThat(state.categoryId).isNull()
        assertThat(state.sourceWallet).isEqualTo(everyday)
    }

    @Test
    fun `repeating from the edit form takes over what is on the form and leaves the stored entry alone`() = runTest {
        val before = System.currentTimeMillis()
        startEditing(stored())
        assertThat(state.canBeRepeated).isTrue()
        viewModel.onAmountChanged("14")

        viewModel.repeat()
        idle()
        assertThat(state.isEditMode).isFalse()
        assertThat(state.recordId).isNotEqualTo("tx1")
        assertThat(state.message).isEqualTo(UiText.Resource(R.string.entry_repeated))
        assertThat(state.suggestions).isEmpty()

        viewModel.save()
        idle()
        assertThat(saved.captured.amount).isEqualTo(BigDecimal("14.00"))
        assertThat(saved.captured.description).isEqualTo("Lunch")
        assertThat(saved.captured.timestamp).isAtLeast(before)
        coVerify(exactly = 0) { updateTransactionUseCase(any(), any()) }
    }

    // After saving

    @Test
    fun `what was saved is announced with what it takes to undo it`() = runTest {
        startNew()
        viewModel.onAmountChanged("3.5")
        viewModel.onCategorySelected(food)
        viewModel.save()
        idle()

        val notice = savedEntries.notice.value!!
        assertThat(notice.entry).isEqualTo(SavedEntry(saved.captured))
        assertThat(notice.text)
            .isEqualTo(uiText(R.string.entry_saved, UiText.Plain("Food"), UiText.Money(BigDecimal("3.50"), MoneyUnit("$")), UiText.Plain("Everyday")))
    }

    @Test
    fun `after an edit the earlier version is kept for undoing it`() = runTest {
        val original = stored()
        val afterwards = original.copy(amount = BigDecimal("20.00"), updatedAt = 77)
        startEditing(original)
        coEvery { updateTransactionUseCase(original, any()) } answers {
            coEvery { getTransactionByIdUseCase("tx1") } returns afterwards
            Result.success(Unit)
        }
        viewModel.onAmountChanged("20")
        viewModel.save()
        idle()
        assertThat(savedEntries.notice.value!!.entry).isEqualTo(SavedEntry(afterwards, previous = original))
    }

    @Test
    fun `an amount that was not touched is saved as it is stored`() = runTest {
        // From a time when the currency had more decimals than the form offers
        val original = stored().copy(amount = BigDecimal("12.505"))
        val edited = slot<Transaction>()
        coEvery { updateTransactionUseCase(original, capture(edited)) } returns Result.success(Unit)
        startEditing(original)
        viewModel.onDescriptionChanged("Dinner")
        viewModel.save()
        idle()
        assertThat(edited.captured.amount).isEqualTo(BigDecimal("12.505"))
    }

    // In several categories

    private val receipt get() = stored(description = "Market").copy(
        parts = listOf(TransactionPart("food", BigDecimal("10.00")), TransactionPart("leisure", BigDecimal("2.50"), "Cards"))
    )

    @Test
    fun `a new transaction in two categories is saved with both`() {
        startNew()
        viewModel.onAmountChanged("55")
        viewModel.onCategorySelected(food)
        viewModel.split.onSplit()
        viewModel.split.onAmountChanged(0, "40")
        viewModel.save()
        idle()
        // The second one has no category yet
        assertThat(state.isSaved).isFalse()
        assertThat(state.parts[1].categoryError).isNotNull()

        viewModel.split.onCategorySelected(1, leisure)
        viewModel.split.onNoteChanged(1, " Cards ")
        viewModel.save()
        idle()

        assertThat(state.isSaved).isTrue()
        assertThat(saved.captured.categoryId).isEqualTo("food")
        assertThat(saved.captured.hasSoundParts).isTrue()
        assertThat(saved.captured.parts.map { Triple(it.categoryId, it.amount.toPlainString(), it.description) })
            .containsExactly(Triple("food", "40.00", ""), Triple("leisure", "15.00", "Cards")).inOrder()
    }

    @Test
    fun `editing shows the parts, and another amount has to be assigned`() {
        val changed = slot<Transaction>()
        coEvery { updateTransactionUseCase(any(), capture(changed)) } returns Result.success(Unit)
        startEditing(receipt)
        assertThat(state.parts.map { Triple(it.categoryId, it.amount, it.note) })
            .containsExactly(Triple("food", "10.00", ""), Triple("leisure", "2.50", "Cards")).inOrder()

        viewModel.onAmountChanged("13")
        viewModel.save()
        idle()
        assertThat(state.splitError).isNotNull()
        assertThat(state.isSaved).isFalse()

        viewModel.split.onAmountChanged(0, "10.5")
        viewModel.save()
        idle()
        assertThat(changed.captured.parts.map { it.amount.toPlainString() }).containsExactly("10.50", "2.50").inOrder()
    }

    @Test
    fun `a split transaction can go into one category, or become a transfer`() {
        val changed = slot<Transaction>()
        coEvery { updateTransactionUseCase(any(), capture(changed)) } returns Result.success(Unit)
        startEditing(receipt)
        viewModel.split.onRemove(0)
        viewModel.save()
        idle()
        assertThat(changed.captured.parts).isEmpty()
        assertThat(changed.captured.categoryId).isEqualTo("leisure")
    }

    @Test
    fun `a transfer has no parts`() {
        val changed = slot<Transaction>()
        coEvery { updateTransactionUseCase(any(), capture(changed), any(), any()) } returns Result.success(Unit)
        startEditing(receipt)
        viewModel.onTypeSelected(TransactionType.TRANSFER)
        viewModel.onDestinationSelected(savings)
        viewModel.save()
        idle()
        assertThat(changed.captured.type).isEqualTo(TransactionType.TRANSFER)
        assertThat(changed.captured.hasSoundParts).isTrue()
        assertThat(changed.captured.parts).isEmpty()
    }

    @Test
    fun `a copy keeps the parts, without categories that are gone`() {
        coEvery { getCategoryByIdUseCase.evenIfDeleted("leisure") } returns leisure.copy(isDeleted = true)
        startRepeating(receipt)
        assertThat(state.parts.map { it.categoryId }).containsExactly("food", null).inOrder()
        assertThat(state.parts.map { it.amount }).containsExactly("10.00", "2.50").inOrder()
    }

    @Test
    fun `a category made for one part goes there`() {
        startNew()
        viewModel.split.onSplit()
        viewModel.split.onNewCategory(1)
        viewModel.onCategoryCreated("leisure")
        assertThat(state.parts.map { it.categoryId }).containsExactly(null, "leisure").inOrder()
        assertThat(state.categoryId).isNull()

        viewModel.split.onNewCategory(null)
        viewModel.split.onUseOneCategory()
        viewModel.onCategoryCreated("food")
        assertThat(state.categoryId).isEqualTo("food")
    }

    // A sentence, together with what else happens on the form

    /** Writes [text], does something with the form below it, and fills in. It is read on another thread. */
    private fun fillIn(text: String, meanwhile: () -> Unit = {}) {
        viewModel.sentence.onOpen()
        viewModel.sentence.onChanged(text)
        meanwhile()
        viewModel.sentence.onFillIn(SentenceWording("en"))
        val end = System.currentTimeMillis() + 10_000
        while (viewModel.uiState.value.run { filledIn == null && sentenceNote == null } && System.currentTimeMillis() < end) {
            testDispatcher.scheduler.runCurrent()
            Thread.sleep(5)
        }
        testDispatcher.scheduler.advanceUntilIdle()
    }

    private fun open(type: TransactionType? = null) {
        viewModel.start(type = type)
        testDispatcher.scheduler.advanceUntilIdle()
    }

    private fun save() {
        viewModel.save()
        testDispatcher.scheduler.advanceUntilIdle()
    }

    private val notes get() = viewModel.uiState.value.run { filledIn!!.notesFor(this) }

    @Test
    fun `what a tapped suggestion had filled in goes when the sentence gives no amount`() = runTest(testDispatcher) {
        for ((sentence, note) in listOf("taxi 10 or 12" to uiText(R.string.sentence_amount_missing), "taxi 12 chf" to uiText(R.string.sentence_other_currency, "CHF"))) {
            usually(past("Groceries", amount = "84.10"))
            viewModel = form()
            open()
            viewModel.onSuggestionChosen(viewModel.uiState.value.suggestions.first())
            assertThat(viewModel.uiState.value.amount).isEqualTo("84.10")
            fillIn(sentence)
            assertThat(viewModel.uiState.value.amount).isEmpty()
            assertThat(viewModel.uiState.value.categoryId).isNull()
            assertThat(notes).containsExactly(note)
            save()
            assertThat(saved.isCaptured).isFalse()
        }
    }

    @Test
    fun `an amount the user has typed stays, and the form says so`() = runTest(testDispatcher) {
        open()
        fillIn("dinner 20 or 30") { viewModel.onAmountChanged("45") }
        assertThat(viewModel.uiState.value.amount).isEqualTo("45")
        assertThat(notes).containsExactly(uiText(R.string.sentence_amount_kept))
        viewModel.onAmountChanged("20")
        assertThat(notes).isEmpty()
    }

    @Test
    fun `a form for income never gets a category of expenses`() = runTest(testDispatcher) {
        open(TransactionType.INCOME)
        fillIn("food 20")
        assertThat(viewModel.uiState.value.type).isEqualTo(TransactionType.INCOME)
        assertThat(viewModel.uiState.value.categoryId).isNull()
        save()
        assertThat(saved.captured.type).isEqualTo(TransactionType.INCOME)
        assertThat(saved.captured.categoryId).isEqualTo("income_other")
    }

    @Test
    fun `income in several categories does not keep those of an expense`() = runTest(testDispatcher) {
        open()
        fillIn("salary 500") {
            viewModel.onCategorySelected(food)
            viewModel.split.onSplit()
            viewModel.split.onCategorySelected(1, leisure)
            viewModel.split.onAmountChanged(0, "100")
        }
        val state = viewModel.uiState.value
        assertThat(state.type).isEqualTo(TransactionType.INCOME)
        assertThat(state.parts.map { it.categoryId }).containsExactly(null, null)
        save()
        assertThat(saved.isCaptured).isFalse()
    }

    @Test
    fun `an expense never comes from a savings goal`() = runTest(testDispatcher) {
        coEvery { getAllWalletsUseCase() } returns flowOf(listOf(everyday, savings, holiday))
        viewModel = form()
        open()
        fillIn("taxi 12") {
            viewModel.onTypeSelected(TransactionType.TRANSFER)
            viewModel.onWalletSelected(holiday)
        }
        assertThat(viewModel.uiState.value.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(viewModel.uiState.value.sourceWalletId).isEqualTo("w1")
        save()
        assertThat(saved.captured.fromWalletId).isEqualTo("w1")
    }

    @Test
    fun `a day to come is named until the date is set`() = runTest(testDispatcher) {
        open()
        fillIn("tea 5 tomorrow")
        assertThat(viewModel.uiState.value.byHand.date).isFalse()
        assertThat(notes).containsExactly(uiText(R.string.sentence_in_future))
        viewModel.onDatePicked(PickerDates.toPickerMillis(opened))
        assertThat(notes).isEmpty()
    }

    @Test
    fun `an earlier entry gives the category, but only one of the same type`() = runTest(testDispatcher) {
        usually(past("Taxi", category = "leisure"))
        viewModel = form()
        open()
        fillIn("taxi 12")
        assertThat(viewModel.uiState.value.categoryId).isEqualTo("leisure")
    }

    @Test
    fun `while the form is being saved, undo does nothing`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Unit>()
        coEvery { addTransactionUseCase(capture(saved)) } coAnswers {
            gate.await()
            Result.success(Unit)
        }
        open()
        fillIn("taxi 12")
        viewModel.save()
        testDispatcher.scheduler.runCurrent()
        assertThat(viewModel.uiState.value.isSaving).isTrue()
        viewModel.sentence.onUndo()
        assertThat(viewModel.uiState.value.isSaving).isTrue()
        assertThat(viewModel.uiState.value.amount).isEqualTo("12.00")
        gate.complete(Unit)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        viewModel.sentence.onUndo()
        assertThat(viewModel.uiState.value.isSaved).isTrue()
        coVerify(exactly = 1) { addTransactionUseCase(any()) }
    }

    @Test
    fun `pay that may be income asks for a look at the type`() = runTest(testDispatcher) {
        open()
        fillIn("salary acme 3000")
        assertThat(viewModel.uiState.value.type).isEqualTo(TransactionType.EXPENSE)
        assertThat(notes).containsExactly(uiText(R.string.sentence_type_unsure))
        viewModel.onTypeSelected(TransactionType.INCOME)
        assertThat(notes).isEmpty()
    }
}
