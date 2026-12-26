package com.youssefsolh.personalwallet.presentation.entry

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.domain.model.Category
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.Wallet
import com.youssefsolh.personalwallet.domain.usecase.AddTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.DeleteTransactionUseCase
import com.youssefsolh.personalwallet.domain.usecase.SavedEntry
import com.youssefsolh.personalwallet.domain.usecase.UndoSavedEntryUseCase
import com.youssefsolh.personalwallet.domain.usecase.WalletBalanceUpdater
import com.youssefsolh.personalwallet.presentation.ui.common.LocalFrameMessages
import com.youssefsolh.personalwallet.presentation.ui.common.SnackbarMessageEffect
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.common.formatMoney
import com.youssefsolh.personalwallet.presentation.viewmodel.ChoreSignal
import com.youssefsolh.personalwallet.testutil.InMemoryWalletStore
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.math.BigDecimal

/** The message about what the form has saved, which appears once the form is gone. */
@RunWith(RobolectricTestRunner::class)
class SavedEntryMessageTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store = InMemoryWalletStore()
    private val updater = WalletBalanceUpdater(store.walletRepository, store.currencyRepository)
    private val delete = DeleteTransactionUseCase(store.transactionRepository, updater, store.runner)
    private val savedEntries = SavedEntries()
    private val chores = ChoreSignal()
    private val viewModel =
        SavedEntryViewModel(savedEntries, UndoSavedEntryUseCase(store.transactionRepository, delete, updater, store.runner), chores)

    private val cash = Wallet(id = "cash", name = "Cash", balance = BigDecimal("10.00"), currencySymbol = "$")
    private val coffee = Transaction(
        id = "t", amount = BigDecimal("3.50"), type = TransactionType.EXPENSE, description = "Coffee", categoryId = "c",
        fromWalletId = "cash", toWalletId = null
    )
    private val category = Category("c", "Snacks", "x", "#FFFFFF", TransactionType.EXPENSE, isCustom = true)

    private var ofTheScreen by mutableStateOf<UiText?>(null)

    @Before
    fun setup() {
        store.addCurrency("USD", "1", isDefault = true)
        store.addWallet("cash", "10.00")
    }

    private fun save() = runBlocking {
        AddTransactionUseCase(store.transactionRepository, updater, store.runner, store.debitCards)(coffee).getOrThrow()
        savedEntries.announce(savedEntryText(coffee, category, cash, null), SavedEntry(store.transactions.getValue("t")))
    }

    private fun showFrame() = rule.setContent {
        val frame = remember { SnackbarHostState() }
        val screen = remember { SnackbarHostState() }
        CompositionLocalProvider(LocalFrameMessages provides frame) {
            SavedEntryMessage(viewModel, frame, isAboveBar = true)
            SnackbarMessageEffect(ofTheScreen, screen, onConsumed = { ofTheScreen = null })
            SnackbarHost(screen)
        }
    }

    private fun message(what: String) = context.getString(R.string.entry_saved, what, formatMoney(coffee.amount, MoneyUnit("$")), "Cash")

    @Test
    fun `it says what was saved, and undo sets the balance back`() {
        showFrame()
        save()
        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal("6.50"))
        rule.onNodeWithText(message("Coffee")).assertIsDisplayed()

        rule.onNodeWithText(context.getString(R.string.action_undo)).performClick()
        rule.waitForIdle()

        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal("10.00"))
        assertThat(savedEntries.notice.value).isNull()
        // Reports and budgets that are on the screen read their numbers again
        assertThat(chores.finished.value).isEqualTo(1)
    }

    @Test
    fun `when undoing fails it says so`() {
        showFrame()
        save()
        store.failNextWalletUpdate = true
        rule.onNodeWithText(context.getString(R.string.action_undo)).performClick()
        rule.onNodeWithText(context.getString(R.string.entry_undo_failed)).assertIsDisplayed()
        assertThat(store.balanceOf("cash")).isEqualTo(BigDecimal("6.50"))
    }

    /** A bill that was skipped, a budget that was deleted: whatever knows how to take itself back. */
    @Test
    fun `other things can be undone from the same place`() {
        var isUndone = false
        showFrame()
        savedEntries.announce(UiText.Plain("Deleted: Food"), Undo { isUndone = true; true })
        rule.onNodeWithText("Deleted: Food").assertIsDisplayed()
        rule.onNodeWithText(context.getString(R.string.action_undo)).performClick()
        rule.waitForIdle()
        assertThat(isUndone).isTrue()
        assertThat(savedEntries.notice.value).isNull()
        assertThat(chores.finished.value).isEqualTo(1)

        savedEntries.announce(UiText.Plain("Deleted: Fuel"), Undo { false })
        rule.onNodeWithText(context.getString(R.string.action_undo)).performClick()
        rule.onNodeWithText(context.getString(R.string.undo_failed)).assertIsDisplayed()
        assertThat(chores.finished.value).isEqualTo(1)
    }

    @Test
    fun `there is time to undo, and more of it when the screen is read out`() {
        rule.mainClock.autoAdvance = false
        showFrame()
        fun isShownAfter(millis: Long): Boolean {
            rule.mainClock.advanceTimeBy(millis)
            return savedEntries.notice.value != null
        }
        save()
        assertThat(isShownAfter(9_000)).isTrue()
        assertThat(isShownAfter(3_000)).isFalse()

        shadowOf(context.getSystemService(AccessibilityManager::class.java)).setTouchExplorationEnabled(true)
        savedEntries.announce(UiText.Plain("Deleted: Food"), Undo { true })
        assertThat(isShownAfter(110_000)).isTrue()
        assertThat(isShownAfter(15_000)).isFalse()
    }

    @Test
    fun `a message of the screen takes its place`() {
        showFrame()
        save()
        rule.onNodeWithText(message("Coffee")).assertIsDisplayed()
        ofTheScreen = UiText.Plain("Transaction deleted")
        rule.onNodeWithText("Transaction deleted").assertIsDisplayed()
        rule.waitForIdle()
        rule.onNodeWithText(message("Coffee")).assertDoesNotExist()
        assertThat(savedEntries.notice.value).isNull()
    }

    @Test
    fun `after all data was deleted there is nothing to undo any more`() {
        showFrame()
        save()
        rule.onNodeWithText(message("Coffee")).assertIsDisplayed()
        viewModel.forget()
        rule.waitForIdle()
        rule.onNodeWithText(message("Coffee")).assertDoesNotExist()
        rule.onNodeWithText(context.getString(R.string.action_undo)).assertDoesNotExist()
    }

    @Test
    fun `without a description it names the category or the transfer, and a long one is cut`() {
        fun text(transaction: Transaction, to: Wallet? = null) = savedEntryText(transaction, category, cash, to).asString(context, drawnIcons = true)
        assertThat(text(coffee.copy(description = ""))).isEqualTo(message("Snacks"))
        assertThat(text(coffee.copy(description = "", categoryId = "expense_other")))
            .isEqualTo(message(context.getString(R.string.category_expense_other)))
        assertThat(text(coffee.copy(description = "", type = TransactionType.TRANSFER), to = cash.copy(name = "Bank")))
            .isEqualTo(message(context.getString(R.string.transaction_transfer_to, "Bank")))
        assertThat(text(coffee.copy(description = "word ".repeat(20)))).isEqualTo(message("word word word word word word word word…"))
        // The emoji at the cut is two characters long
        assertThat(text(coffee.copy(description = "a".repeat(39) + "🚲 and more"))).isEqualTo(message("a".repeat(39) + "…"))
    }
}
