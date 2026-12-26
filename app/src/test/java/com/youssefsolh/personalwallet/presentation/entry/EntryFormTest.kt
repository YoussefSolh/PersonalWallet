package com.youssefsolh.personalwallet.presentation.entry

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.model.PastEntry
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.util.EntryHabits
import com.youssefsolh.personalwallet.domain.util.LocalDays
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionScreen
import com.youssefsolh.personalwallet.presentation.viewmodel.AddTransactionViewModel
import com.youssefsolh.personalwallet.testutil.FakeDebitCards
import com.youssefsolh.personalwallet.testutil.noSharing
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.math.BigDecimal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Using the form the way a person does, on a phone of ordinary size unless a test says otherwise. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class EntryFormTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = System.currentTimeMillis()
    private val coffee = PastEntry(
        TransactionType.EXPENSE, "Coffee", "expense_coffee", "cash", BigDecimal("3.50"), timestamp = now, createdAt = now
    )
    private val lunch = Transaction(
        id = "tx1", amount = BigDecimal("12.50"), type = TransactionType.EXPENSE, description = "Lunch", categoryId = "expense_food",
        fromWalletId = "cash", toWalletId = null, timestamp = 1_000L
    )
    private val add: AddTransactionUseCase = mockk { coEvery { this@mockk(any()) } returns Result.success(Unit) }

    private var found = emptyList<PastEntry>()
    private val wallets = MutableStateFlow(
        listOf("cash", "bank").map { Wallet(id = it, name = it, balance = BigDecimal.TEN, currencySymbol = "$") }
    )

    private val viewModel = AddTransactionViewModel(
        addTransactionUseCase = add,
        getCategoriesUseCase = mockk {
            coEvery { this@mockk(any()) } answers {
                flowOf(DefaultCategories.getDefaultCategories().filter { it.type == firstArg<TransactionType>() })
            }
        },
        getAllWalletsUseCase = mockk { coEvery { this@mockk() } returns wallets },
        getTransactionByIdUseCase = mockk { coEvery { this@mockk(any()) } returns lunch },
        updateTransactionUseCase = mockk { coEvery { this@mockk(any(), any()) } returns Result.success(Unit) },
        getCategoryByIdUseCase = mockk {
            coEvery { evenIfDeleted(any()) } answers { DefaultCategories.getDefaultCategories().find { it.id == firstArg<String>() } }
        },
        getEntryHabitsUseCase = mockk { coEvery { this@mockk(any()) } returns EntryHabits(listOf(coffee), now) },
        findDescriptionsUseCase = mockk { coEvery { this@mockk(any(), any(), any()) } answers { found } },
        currencyRepository = mockk { every { getAllCurrencies() } returns flowOf(emptyList()) },
        savedEntries = SavedEntries(),
        sharedExpense = noSharing(),
        instalmentsUseCase = mockk(),
        debitCardRepository = FakeDebitCards()
    )

    private var closed = 0
    private var wantedCategory: Pair<TransactionType, String>? = null
    private var wantsWallet = false
    private var newCategory by mutableStateOf<String?>(null)

    private fun text(@StringRes id: Int): String = context.getString(id)
    private fun button(@StringRes id: Int) = rule.onNode((hasText(text(id)) or hasContentDescription(text(id))) and hasClickAction())
    private fun field(@StringRes label: Int) = rule.onNode(hasText(text(label)) and hasSetTextAction())
    private val amount get() = field(R.string.transaction_amount_label)

    private fun open(transactionId: String? = null, restoration: StateRestorationTester? = null, fontScale: Float = 1f) {
        val content = @Composable {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                AddTransactionScreen(
                    onNavigateBack = { closed++ },
                    onNavigateToAddCategory = { type, name -> wantedCategory = type to name },
                    onNavigateToAddWallet = { wantsWallet = true },
                    transactionId = transactionId,
                    newCategoryId = newCategory,
                    onNewCategoryUsed = { newCategory = null },
                    viewModel = viewModel,
                    // They have tests of their own, and need Hilt here
                    photos = {}
                )
            }
        }
        if (restoration != null) restoration.setContent(content) else rule.setContent(content)
        rule.waitForIdle()
    }

    private fun savedOne(): Transaction {
        val saved = mutableListOf<Transaction>()
        coVerify(exactly = 1) { add(capture(saved)) }
        return saved.single()
    }

    @Test
    fun `an amount, one tap on a category and the Done key are all it takes`() {
        open()
        amount.assertIsFocused().performTextInput("4.20")
        button(R.string.category_expense_groceries).performClick().assertIsSelected()
        amount.performImeAction()
        rule.waitForIdle()

        val saved = savedOne()
        assertThat(saved.amount).isEqualTo(BigDecimal("4.20"))
        assertThat(saved.categoryId).isEqualTo("expense_groceries")
        assertThat(saved.fromWalletId).isEqualTo("cash")
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun `Done without an amount says what is missing and stays`() {
        open()
        amount.performImeAction()
        rule.onNodeWithText(text(R.string.error_amount_required)).assertIsDisplayed()
        assertThat(closed).isEqualTo(0)
        coVerify(exactly = 0) { add(any()) }
    }

    private val sentence get() = rule.onNode(hasText(text(R.string.sentence_label)) and hasSetTextAction())

    /** It is read on another thread. */
    private fun fillIn(@StringRes button: Int = R.string.sentence_fill_in, until: () -> Boolean = { viewModel.uiState.value.filledIn != null }) {
        button(button).performClick()
        rule.waitUntil(timeoutMillis = 10_000) {
            // What comes back from the other thread waits for this one
            rule.waitForIdle()
            until()
        }
        rule.waitForIdle()
    }

    @Test
    fun `a sentence fills in the form, and only Save saves it`() {
        open()
        button(R.string.sentence_open).performClick()
        // As speech arrives: a few words at a time
        sentence.assertIsFocused().performTextInput("taxi ")
        sentence.performTextInput("12.40 yesterday ")
        sentence.performTextInput("bank #work")
        fillIn()

        sentence.assertDoesNotExist()
        rule.onNodeWithText(text(R.string.sentence_understood)).assertIsDisplayed()
        coVerify(exactly = 0) { add(any()) }
        button(R.string.action_save).performClick()
        rule.waitForIdle()

        val saved = savedOne()
        assertThat(listOf(saved.description, saved.amount, saved.fromWalletId, saved.tags))
            .containsExactly("taxi", BigDecimal("12.40"), "bank", listOf("work")).inOrder()
        assertThat(LocalDays.number(saved.timestamp)).isEqualTo(LocalDays.number(now) - 1)
    }

    @Test
    fun `what a sentence leaves open is typed next`() {
        open()
        button(R.string.sentence_open).performClick()
        sentence.performTextInput("taxi 10 or 12")
        fillIn()
        rule.onNodeWithText(text(R.string.sentence_amount_missing)).assertExists()
        amount.assertIsFocused().performTextInput("12")
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.sentence_amount_missing)).assertDoesNotExist()
        // Something was entered since, which going back would lose
        button(R.string.action_undo).assertDoesNotExist()
    }

    @Test
    fun `undo brings back the form and the sentence`() {
        open()
        button(R.string.sentence_open).performClick()
        sentence.performTextInput("taxi 12.40 yesterday bank")
        fillIn()
        button(R.string.action_undo).performClick()
        rule.waitForIdle()
        rule.onNode(hasText("taxi 12.40 yesterday bank") and hasSetTextAction()).assertIsDisplayed()
        val state = viewModel.uiState.value
        assertThat(listOf(state.amount, state.description, state.sourceWalletId, state.filledIn)).containsExactly("", "", "cash", null).inOrder()
    }

    @Test
    fun `a transfer is not made an expense without a word`() {
        open()
        button(R.string.sentence_open).performClick()
        sentence.performTextInput("transferred 50 to bank")
        fillIn(until = { viewModel.uiState.value.sentenceNote != null })
        assertThat(viewModel.uiState.value.amount).isEmpty()
        fillIn(R.string.sentence_fill_in_anyway)
        assertThat(viewModel.uiState.value.amount).isEqualTo("50.00")
    }

    @Test
    @Config(qualifiers = "ru")
    fun `a Russian sentence fills in the form`() {
        open()
        button(R.string.sentence_open).performClick()
        sentence.performTextInput("вчера купил 2 билета за 640 рублей")
        fillIn()
        assertThat(viewModel.uiState.value.description).isEqualTo("2 билета")
        // The wallet is in dollars, and roubles must not pass for them
        assertThat(viewModel.uiState.value.amount).isEmpty()
        button(R.string.action_undo).performClick()
        rule.waitForIdle()
        sentence.performTextReplacement("такси 640 вчера")
        fillIn()
        assertThat(viewModel.uiState.value.run { amount to description }).isEqualTo("640.00" to "такси")
    }

    @Test
    @Config(qualifiers = "de")
    fun `there is no sentence in a language without words for it`() {
        open()
        button(R.string.sentence_open).assertDoesNotExist()
    }

    @Test
    fun `a suggestion and Save are two taps`() {
        open()
        rule.onNode(hasText("Coffee") and hasText("$3.50") and hasClickAction()).performClick()
        button(R.string.action_save).performClick()
        rule.waitForIdle()
        val saved = savedOne()
        assertThat(listOf(saved.description, saved.amount, saved.categoryId))
            .containsExactly("Coffee", BigDecimal("3.50"), "expense_coffee").inOrder()
    }

    @Test
    fun `only a transfer has a place for a fee, and it is saved with it`() {
        coEvery { add(any(), any()) } returns Result.success(Unit)
        open()
        amount.performTextInput("80")
        button(R.string.fee_add).assertDoesNotExist()

        viewModel.onTypeSelected(TransactionType.TRANSFER)
        button(R.string.fee_add).performScrollTo().performClick()
        field(R.string.fee_label).assertIsFocused().performTextInput("1.50")
        button(R.string.action_save).performClick()
        rule.waitForIdle()
        coVerify(exactly = 1) { add(match { it.type == TransactionType.TRANSFER }, BigDecimal("1.50")) }
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun `the page with all categories leads back to the form with the chosen one`() {
        val screen = StateRestorationTester(rule)
        open(restoration = screen)
        amount.performTextInput("7")
        button(R.string.entry_more_categories).performClick()

        rule.onNodeWithText(text(R.string.category_most_used)).assertIsDisplayed()
        // Taxes is one of those behind "All categories", but searching looks everywhere
        field(R.string.category_search).performTextInput("tax")
        screen.emulateSavedInstanceStateRestore()
        button(R.string.category_expense_taxes).performClick()

        button(R.string.category_expense_taxes).assertIsSelected()
        amount.assert(hasText("7"))
        assertThat(viewModel.uiState.value.categoryId).isEqualTo("expense_taxes")
    }

    @Test
    fun `a category that is missing can be made, with the name that was searched for`() {
        open()
        button(R.string.entry_more_categories).performClick()
        field(R.string.category_search).performTextInput("Climbing ")
        rule.onNodeWithText(text(R.string.category_search_nothing)).assertIsDisplayed()
        rule.onNode(hasText(text(R.string.transaction_category_add)) and hasClickAction()).performClick()
        assertThat(wantedCategory).isEqualTo(TransactionType.EXPENSE to "Climbing")

        // Back on the form, and the new one is chosen
        newCategory = "c-climbing"
        rule.waitForIdle()
        assertThat(viewModel.uiState.value.categoryId).isEqualTo("c-climbing")
        assertThat(newCategory).isNull()
        amount.assertIsDisplayed()
    }

    @Test
    fun `the type is changed in the title`() {
        open()
        rule.onNode(hasContentDescription(text(R.string.transaction_type_label)) and hasText(text(R.string.type_expense))).performClick()
        rule.onNode(hasText(text(R.string.type_income)) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertThat(viewModel.uiState.value.type).isEqualTo(TransactionType.INCOME)
        button(R.string.category_income_salary).assertIsDisplayed()
    }

    @Test
    fun `a transfer with only one wallet leads to a second one, which is then chosen`() {
        val both = wallets.value
        wallets.value = both.take(1)
        open()
        amount.performTextInput("20")
        rule.onNode(hasContentDescription(text(R.string.transaction_type_label)) and hasText(text(R.string.type_expense))).performClick()
        rule.onNode(hasText(text(R.string.type_transfer)) and hasClickAction()).performClick()
        rule.onNodeWithText(text(R.string.transaction_no_other_wallets)).assertIsDisplayed()
        rule.onNodeWithText(text(R.string.transaction_destination_label)).assertDoesNotExist()
        button(R.string.add_wallet_title).performClick()
        assertThat(wantsWallet).isTrue()

        wallets.value = both
        rule.waitForIdle()
        rule.onNodeWithText(text(R.string.transaction_no_other_wallets)).assertDoesNotExist()
        button(R.string.action_save).performClick()
        rule.waitForIdle()
        assertThat(savedOne().toWalletId).isEqualTo("bank")
    }

    @Test
    fun `editing starts without the keyboard and can turn into a new entry`() {
        open(transactionId = "tx1")
        rule.onNodeWithText(text(R.string.edit_transaction_title)).assertIsDisplayed()
        amount.assertIsNotFocused()
        button(R.string.action_repeat).performScrollTo().performClick()
        rule.onNodeWithText(text(R.string.entry_repeated)).assertIsDisplayed()
        button(R.string.action_save).performClick()
        rule.waitForIdle()
        assertThat(savedOne().description).isEqualTo("Lunch")
    }

    /** What is left of a small phone above its keyboard: the amount, the categories and Save are all there. */
    @Test
    @Config(qualifiers = "w360dp-h340dp")
    fun `nothing that is needed hides behind the keyboard of a small phone`() {
        open()
        amount.performTextInput("4")
        rule.waitForIdle()
        amount.assertIsDisplayed()
        button(R.string.action_save).assertIsDisplayed()
        for (name in listOf(R.string.category_expense_coffee, R.string.category_expense_groceries, R.string.category_expense_bills, R.string.entry_more_categories)) {
            button(name).assertIsDisplayed()
        }
    }

    /** What the keyboard leaves of a phone held sideways: the search field and what it finds are both there. */
    @Test
    @Config(qualifiers = "w640dp-h160dp-land")
    fun `a category can be found on a phone held sideways`() {
        var chosen: String? = null
        rule.setContent {
            CategoryPage(
                DefaultCategories.getDefaultCategories().filter { it.type == TransactionType.EXPENSE }, selectedId = null, use = emptyMap(),
                onSelected = { chosen = it.id }, onAddCategory = {}, onClose = {}
            )
        }
        val name = text(R.string.category_expense_groceries)
        rule.onNode(hasSetTextAction()).performTextInput(name.take(5))
        rule.onNode(hasSetTextAction()).assertIsDisplayed()
        button(R.string.category_expense_groceries).assertIsDisplayed().performClick()
        assertThat(chosen).isEqualTo("expense_groceries")
    }

    /** Above the keyboard there is room for the field or for what was found, but not for both. */
    @Test
    @Config(qualifiers = "w640dp-h160dp-land")
    fun `what was found for a description does not push the field out of sight`() {
        found = listOf(coffee.copy(description = "Lunch at work"))
        open()
        val description = field(R.string.transaction_description_optional_label)
        description.performScrollTo().performTextInput("Lun")
        rule.waitForIdle()
        rule.onNodeWithText("Lunch at work", substring = true).assertExists()

        // Nothing of it is cut off, neither by the bar above it nor by the keyboard
        assertThat(description.getBoundsInRoot()).isEqualTo(description.getUnclippedBoundsInRoot())
    }

    @Test
    fun `everything can be reached and tapped with text at twice its size`() {
        open(fontScale = 2f)
        amount.assertIsDisplayed()
        button(R.string.action_save).assertIsDisplayed()
        val buttons = listOf(R.string.wallet_title_fallback, R.string.transaction_date_label, R.string.category_expense_groceries, R.string.entry_more_categories)
        for (name in buttons) button(name).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(32.dp).assertWidthIsAtLeast(48.dp)
        field(R.string.transaction_description_optional_label).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `a screen reader is told what the parts are`() {
        open()
        val states = SemanticsMatcher("has a role and a state") {
            it.config.getOrNull(SemanticsProperties.Role) == Role.DropdownList && it.config.contains(SemanticsProperties.StateDescription)
        }
        for ((label, value) in listOf(
            R.string.transaction_type_label to text(R.string.type_expense),
            R.string.wallet_title_fallback to "cash",
            R.string.transaction_date_label to text(R.string.day_today)
        )) {
            val node = rule.onNode(hasContentDescription(text(label)) and states).fetchSemanticsNode()
            assertThat(node.config[SemanticsProperties.StateDescription]).isEqualTo(value)
        }
        button(R.string.category_expense_groceries)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @Test
    fun `a receipt for two categories, with the page of all categories in between`() {
        open()
        amount.performTextInput("55")
        button(R.string.split_action).assertDoesNotExist()
        button(R.string.category_expense_groceries).performClick()
        button(R.string.split_action).performScrollTo().performClick()
        rule.waitForIdle()
        // Before a category is chosen, a screen reader hears which part it is
        for (label in listOf(R.string.split_amount_of, R.string.split_note_of)) {
            for (part in listOf(text(R.string.category_expense_groceries), context.getString(R.string.split_part, "2"))) {
                rule.onNode(hasContentDescription(context.getString(label, part)) and hasSetTextAction()).assertExists()
            }
        }
        // The amount of the whole, and of each part
        val amounts = rule.onAllNodes(hasText(text(R.string.transaction_amount_label)) and hasSetTextAction())
        amounts[1].performScrollTo().performTextInput("40")
        rule.onNode(hasContentDescription(text(R.string.split_choose), substring = true) and hasClickAction()).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasText(text(R.string.category_expense_coffee), substring = true) and hasClickAction())[0].performClick()
        rule.waitForIdle()
        button(R.string.action_save).performClick()
        rule.waitForIdle()

        val saved = savedOne()
        assertThat(saved.parts.map { it.categoryId to it.amount.toPlainString() })
            .containsExactly("expense_groceries" to "40.00", "expense_coffee" to "15.00").inOrder()
        assertThat(closed).isEqualTo(1)
    }
}
