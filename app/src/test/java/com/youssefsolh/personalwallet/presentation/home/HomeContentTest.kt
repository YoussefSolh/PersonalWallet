package com.youssefsolh.personalwallet.presentation.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.domain.model.Transaction
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.model.WalletKind
import com.youssefsolh.personalwallet.presentation.goals.GoalsRoute
import com.youssefsolh.personalwallet.presentation.importing.ImportRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddTransactionRoute
import com.youssefsolh.personalwallet.presentation.navigation.AddWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.CurrenciesRoute
import com.youssefsolh.personalwallet.presentation.navigation.EditWalletRoute
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.navigation.WalletDetailRoute
import com.youssefsolh.personalwallet.presentation.planning.BillRoute
import com.youssefsolh.personalwallet.screenshot.HomeSamples
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone

/** Where the parts of Home lead, and what a screen reader says for them. */
@RunWith(RobolectricTestRunner::class)
class HomeContentTest {

    @get:Rule
    val rule = createComposeRule()

    private val opened = mutableListOf<Any>()
    private val previousZone = TimeZone.getDefault()
    private val previousLocale = Locale.getDefault()

    @Before
    fun setRegion() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreRegion() {
        TimeZone.setDefault(previousZone)
        Locale.setDefault(previousLocale)
    }

    private fun show(state: HomeUiState, transactions: TransactionActions = TransactionActions(), onDismissNotice: () -> Unit = {}) =
        rule.setContent {
            HomeContent(
                state = state,
                actions = HomeActions(onOpen = { opened += it }, onOpenTab = { opened += it }, onDismissNotice = onDismissNotice),
                transactionActions = transactions
            )
        }

    private fun tap(matcher: SemanticsMatcher) {
        rule.onNode(hasScrollAction()).performScrollToNode(matcher)
        rule.onNode(matcher).performClick()
    }

    @Test
    fun `each line is one sentence and leads somewhere`() {
        show(HomeSamples.homeFull)

        tap(hasContentDescription("Weekly shop, Expense $84.30, Groceries, Everyday account, Today, with a photo"))
        rule.onNodeWithText("Edit").assertHasClickAction()
        assertThat(opened).isEmpty()
    }

    @Test
    fun `every part leads to where there is more about it`() {
        show(HomeSamples.homeFull)

        tap(hasText("Of this, $1,250.00 is put aside"))
        tap(hasText("Set exchange rate"))
        tap(hasText("Spent this month"))
        tap(hasContentDescription("Food & dining", substring = true) and hasContentDescription("left", substring = true))
        tap(hasContentDescription("Rent, -$1,200.00, Yesterday, not added yet"))
        tap(hasText("All transactions"))
        tap(hasContentDescription("Travel fund", substring = true))
        tap(hasText("Add wallet"))
        rule.onNodeWithContentDescription("Add").performClick()

        assertThat(opened).containsExactly(
            GoalsRoute,
            CurrenciesRoute,
            TopLevelTab.REPORTS,
            TransactionListRoute(
                type = TransactionType.EXPENSE.name,
                categoryId = "expense_food",
                start = HomeSamples.homeFull.budgets[1].start,
                end = HomeSamples.homeFull.budgets[1].end,
                budgetId = HomeSamples.homeFull.budgets[1].budget.id
            ),
            BillRoute("u1"),
            TopLevelTab.TRANSACTIONS,
            WalletDetailRoute("w3"),
            AddWalletRoute,
            // The form finds the wallet by itself
            AddTransactionRoute()
        ).inOrder()
    }

    @Test
    fun `the notice has a way to deal with it and a way to close it`() {
        var closed = 0
        show(HomeSamples.homeFull, onDismissNotice = { closed++ })

        tap(hasText("Have a look"))
        rule.onNodeWithContentDescription("Close this notice").performClick()

        assertThat(opened).containsExactly(BalanceCheckRoute)
        assertThat(closed).isEqualTo(1)
    }

    @Test
    fun `a transaction can be edited, repeated and deleted from its details`() {
        val edited = mutableListOf<Pair<String, String>>()
        val repeated = mutableListOf<String>()
        val deleted = mutableListOf<Transaction>()
        show(
            HomeSamples.home,
            TransactionActions(
                onEdit = { wallet, id -> edited += wallet to id },
                onRepeat = { repeated += it },
                onDelete = { deleted += it }
            )
        )

        for (button in listOf("Edit", "Repeat", "Delete")) {
            tap(hasContentDescription("Weekly shop", substring = true))
            rule.onNodeWithText(button).performClick()
            rule.waitForIdle()
        }

        assertThat(edited).containsExactly("w1" to "shop")
        assertThat(repeated).containsExactly("shop")
        assertThat(deleted.map { it.id }).containsExactly("shop")
    }

    @Test
    fun `someone new sees one next step`() {
        show(HomeSamples.homeWithoutWallet)

        rule.onNodeWithText("Total balance").assertDoesNotExist()
        rule.onNodeWithText("Add").assertDoesNotExist()
        rule.onNode(hasText("Add wallet")).performClick()
        assertThat(opened).containsExactly(AddWalletRoute)
    }

    @Test
    fun `with a first wallet the next step is the first expense`() {
        show(HomeSamples.homeNew)

        rule.onNodeWithText("Latest transactions").assertDoesNotExist()
        rule.onNodeWithText("Add expense").performClick()
        assertThat(opened).containsExactly(AddTransactionRoute())
    }

    /** Otherwise the first expense takes the total below zero. */
    @Test
    fun `someone new can say what is there already, or bring it along`() {
        show(HomeSamples.homeNew)

        rule.onNodeWithText("Enter how much you have now").performScrollTo().performClick()
        rule.onNodeWithText("Import transactions").performScrollTo().performClick()
        assertThat(opened).containsExactly(EditWalletRoute(HomeSamples.homeNew.wallets.single().id), ImportRoute).inOrder()
    }

    @Test
    fun `whoever has entered a balance is not asked for it`() {
        val wallet = HomeSamples.homeNew.wallets.single().copy(balance = BigDecimal("500"))
        show(HomeSamples.homeNew.copy(wallets = listOf(wallet)))

        rule.onNodeWithText("Add expense").assertExists()
        rule.onNodeWithText("Enter how much you have now").assertDoesNotExist()
    }

    @Test
    fun `after the last wallet was deleted there is still a way to add one`() {
        show(HomeSamples.home.copy(wallets = emptyList()))

        tap(hasText("Add wallet"))
        assertThat(opened).containsExactly(AddWalletRoute)
    }

    @Test
    fun `the parts are headings, so that a screen reader can go from one to the next`() {
        show(HomeSamples.homeFull)

        val list = rule.onNode(hasScrollAction())
        for (title in listOf("Budgets", "Coming up in the next 7 days", "Latest transactions", "Wallets")) {
            list.performScrollToNode(hasText(title) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        }
    }

    @Test
    fun `a savings goal without a rate is named without its emoji`() {
        val total = HomeSamples.home.total!!
        val goal = total.leftOut.firstOrNull() ?: HomeSamples.home.wallets.first()
        show(HomeSamples.home.copy(total = total.copy(leftOut = listOf(goal.copy(name = "🏖️ Holiday", currency = "LBP", kind = WalletKind.SAVINGS)))))
        rule.onNodeWithText("Holiday (LBP)", substring = true).assertExists()
        rule.onNodeWithText("🏖️", substring = true).assertDoesNotExist()
    }
}
