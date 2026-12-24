package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.importing.ImportSamples
import com.youssefsolh.personalwallet.domain.importing.ImportSurroundings
import com.youssefsolh.personalwallet.domain.importing.ImportPlanner
import com.youssefsolh.personalwallet.domain.importing.ImportChoices
import com.youssefsolh.personalwallet.domain.importing.OpenedFile
import com.youssefsolh.personalwallet.domain.model.DefaultCategories
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.domain.util.CurrencyCatalog
import com.youssefsolh.personalwallet.domain.util.Periods
import com.youssefsolh.personalwallet.presentation.entry.CategoryPage
import com.youssefsolh.personalwallet.presentation.goals.GoalActions
import com.youssefsolh.personalwallet.presentation.goals.GoalContent
import com.youssefsolh.personalwallet.presentation.goals.GoalFormActions
import com.youssefsolh.personalwallet.presentation.goals.GoalFormContent
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyActions
import com.youssefsolh.personalwallet.presentation.goals.GoalMoneyContent
import com.youssefsolh.personalwallet.presentation.goals.GoalNavigation
import com.youssefsolh.personalwallet.presentation.goals.GoalsContent
import com.youssefsolh.personalwallet.presentation.goals.GoalsSummary
import com.youssefsolh.personalwallet.presentation.help.HelpContent
import com.youssefsolh.personalwallet.presentation.help.HelpTopic
import com.youssefsolh.personalwallet.presentation.help.WhatsNewContent
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckActions
import com.youssefsolh.personalwallet.presentation.home.BalanceCheckContent
import com.youssefsolh.personalwallet.presentation.home.HomeActions
import com.youssefsolh.personalwallet.presentation.home.HomeContent
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.TransactionActions
import com.youssefsolh.personalwallet.presentation.home.TransactionsContent
import com.youssefsolh.personalwallet.presentation.importing.ColumnsUiState
import com.youssefsolh.personalwallet.presentation.importing.ImportActions
import com.youssefsolh.personalwallet.presentation.importing.ImportContent
import com.youssefsolh.personalwallet.presentation.importing.ImportStep
import com.youssefsolh.personalwallet.presentation.importing.ImportUiState
import com.youssefsolh.personalwallet.presentation.importing.PreviewUiState
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.planning.BillActions
import com.youssefsolh.personalwallet.presentation.planning.BillContent
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetActions
import com.youssefsolh.personalwallet.presentation.planning.EditBudgetContent
import com.youssefsolh.personalwallet.presentation.planning.MonthStartDialog
import com.youssefsolh.personalwallet.presentation.planning.PlanningContent
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsActions
import com.youssefsolh.personalwallet.presentation.planning.ReminderSettingsContent
import com.youssefsolh.personalwallet.presentation.start.FirstStartContent
import com.youssefsolh.personalwallet.presentation.start.RestoreContent
import com.youssefsolh.personalwallet.presentation.ui.common.CurrencyPickerContent
import com.youssefsolh.personalwallet.presentation.ui.lock.LockContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddWalletContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.CategoryListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PrivacyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferActions
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCategoryUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AddWalletUiState
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import java.util.Locale
import java.util.TimeZone

/** Every screen at every size, only to look at while working. */
class SizeTourTest : ScreenPictures() {

    private val sizes = listOf(
        "a_land" to "+w640dp-h360dp-land-mdpi",
        "b_split" to "+w320dp-h480dp-port-mdpi",
        "c_unfolded" to "+w674dp-h842dp-port-mdpi",
        "d_tablet" to "+w1280dp-h800dp-land-mdpi"
    )
    private val keys = "e_keys" to "+w640dp-h160dp-land-mdpi"

    private fun tour(name: String, content: @Composable () -> Unit) = draw(name, sizes, content)
    private fun form(name: String, content: @Composable () -> Unit) = draw(name, sizes + keys, content)

    private fun draw(name: String, sizes: List<Pair<String, String>>, content: @Composable () -> Unit) {
        for ((size, qualifiers) in sizes) {
            RuntimeEnvironment.setQualifiers(qualifiers)
            captureRoboImage(filePath = "src/test/screenshots/tour_${name}_$size.png", roborazziOptions = EXACT) {
                PersonalWalletTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
                }
            }
        }
    }

    @Test
    fun home() = tour("home") {
        TabScreen(TopLevelTab.HOME) { HomeContent(HomeSamples.homeFull, HomeActions(), TransactionActions()) }
    }

    @Test
    fun transactions() = tour("transactions") {
        TabScreen(TopLevelTab.TRANSACTIONS) {
            TransactionsContent(HomeSamples.transactionsTab, SearchActions(), TransactionActions(), onAdd = {}, onNavigateBack = null)
        }
    }

    @Test
    fun reports() = tour("reports") { TabScreen(TopLevelTab.REPORTS) { ReportsContent(SampleData.reports, ReportsActions()) } }

    @Test
    fun planning() = tour("planning") {
        TabScreen(TopLevelTab.PLANNING) {
            PlanningContent(PlanningSampleData.planning, onOpen = {}, goals = {
                GoalsSummary(GoalSampleData.overview, onOpenGoal = {}, onOpenGoals = {})
            })
        }
    }

    @Test
    fun settings() = tour("settings") { SettingsContent(SampleData.settings, lockAvailable = true, actions = SettingsActions()) }

    @Test
    fun entry() = form("entry") {
        AddTransactionContent(EntrySampleData.typing, AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {})
    }

    @Test
    fun entryTransfer() = form("entry_transfer") {
        AddTransactionContent(EntrySampleData.transfer, AddTransactionActions(), onNavigateBack = {}, onNavigateToAddCategory = {})
    }

    @Test
    fun transfer() = form("transfer") { TransferContent(SampleData.transfer, TransferActions(), onNavigateBack = {}, onAddWallet = {}) }

    @Test
    fun wallet() = form("wallet") {
        AddWalletContent(
            AddWalletUiState(name = "Pocket", balance = "120", currencyCode = "USD", currencies = listOf(SampleData.usd)),
            {}, {}, {}, {}, {}, {}, {}, {}, {}
        )
    }

    @Test
    fun category() = form("category") {
        AddCategoryContent(AddCategoryUiState(name = "Hobbies", icon = "🎨", color = "#009688"), AddCategoryActions(), onNavigateBack = {})
    }

    @Test
    fun currency() = form("currency") { AddCurrencyContent(SampleData.addCurrency, AddCurrencyActions(), onNavigateBack = {}) }

    @Test
    fun debtForm() = form("debt_form") {
        EditPersonDebtContent(SampleData.editPersonDebt, EditPersonDebtActions(), onNavigateBack = {}, onChooseCurrency = {})
    }

    @Test
    fun recurringForm() = form("recurring_form") {
        EditRecurringContent(PlanningSampleData.editRecurring, EditRecurringActions(), onNavigateBack = {})
    }

    @Test
    fun budgetForm() = form("budget_form") { EditBudgetContent(PlanningSampleData.newBudget, EditBudgetActions(), onNavigateBack = {}) }

    @Test
    fun bill() = form("bill") { BillContent(PlanningSampleData.bill, BillActions(), onNavigateBack = {}) }

    @Test
    fun goalForm() = form("goal_form") { GoalFormContent(GoalSampleData.form, GoalFormActions(), {}, {}) }

    @Test
    fun goalMoney() = form("goal_money") { GoalMoneyContent(GoalSampleData.putAside, GoalMoneyActions(), onNavigateBack = {}, onAddWallet = {}) }

    @Test
    fun goals() = tour("goals") { GoalsContent(GoalSampleData.list, {}, {}, {}, {}) }

    @Test
    fun goal() = tour("goal") { GoalContent(GoalSampleData.detail, GoalActions(), GoalNavigation()) }

    @Test
    fun categories() = tour("categories") { CategoryListContent(EntrySampleData.categoryList, {}, {}, {}, {}, {}, {}) }

    @Test
    fun categoryPage() = tour("category_page") {
        CategoryPage(EntrySampleData.expense, "expense_transport", EntrySampleData.categoryUse, {}, {}, {})
    }

    @Test
    fun currencies() = tour("currencies") {
        ManageCurrenciesContent(SampleData.currencyListWithRateToCheck, {}, {}, {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun currencyPicker() = tour("currency_picker") {
        val all = CurrencyCatalog.all(Locale.US)
        CurrencyPickerContent(all, "EUR", {}, {}, inApp = listOf(CatalogCurrency("USD", "US Dollar", "$", 2)), nearby = listOf("EUR"), onAddOwn = {})
    }

    @Test
    fun budgets() = tour("budgets") { BudgetsContent(PlanningSampleData.budgets, BudgetsActions(), onNavigateBack = {}) }

    @Test
    fun recurring() = tour("recurring") { RecurringListContent(PlanningSampleData.recurring, RecurringListActions(), onNavigateBack = {}) }

    @Test
    fun debts() = tour("debts") { DebtListContent(SampleData.debts, SampleData.personDebts, DebtListActions(), {}, {}, {}) }

    @Test
    fun debt() = tour("debt") { PersonDebtContent(SampleData.personDebt, PersonDebtActions(), {}, {}) }

    @Test
    fun walletDetail() = tour("wallet_detail") {
        WalletDetailContent(HomeSamples.walletDetail, WalletDetailActions(), SearchActions(), TransactionActions(), {}, {}, {}, {})
    }

    @Test
    fun backup() = tour("backup") { BackupContent(SampleData.backup, BackupActions(), onNavigateBack = {}) }

    @Test
    fun restore() = tour("restore") { RestoreContent(SampleData.backupNotConnected, BackupActions(), onNavigateBack = {}) }

    @Test
    fun privacy() = tour("privacy") { PrivacyScreen(onNavigateBack = {}) }

    @Test
    fun help() = tour("help") { HelpContent(setOf(HelpTopic.LOCK), {}, {}) }

    @Test
    fun whatsNew() = tour("whats_new") { WhatsNewContent(onNavigateBack = {}) }

    @Test
    fun reminders() = tour("reminders") {
        ReminderSettingsContent(PlanningSampleData.reminders, ReminderSettingsActions(), onNavigateBack = {})
    }

    @Test
    fun balanceCheck() = tour("balance_check") {
        BalanceCheckContent(HomeSamples.balanceCheck, BalanceCheckActions(), onNavigateBack = {})
    }

    @Test
    fun importing() {
        tour("import_start") { ImportContent(ImportUiState(), ImportActions()) }
        val currencies = listOf(SampleData.usd, SampleData.eur)
        val text = "Date,Description,Amount\n13/12/2026,Tea,-5.00\n14/12/2026,Pay,100.00\n"
        val file = OpenedFile.open(text.toByteArray(), null, currencies, ImportSamples.NOW, ImportSamples.utc, Locale.US)
        val reading = file.findReading()
        val columns = ImportUiState(
            step = ImportStep.COLUMNS, fileName = "statement.csv", currencies = currencies, columns = ColumnsUiState(reading, file.sample(reading))
        )
        tour("import_columns") { ImportContent(columns, ImportActions()) }
        val categories = DefaultCategories.getDefaultCategories()
        val content = file.read(reading)
        val planner = ImportPlanner(
            content, reading, ImportSurroundings(SampleData.wallets, categories, currencies, emptyList()), ImportSamples.builtInNames,
            "statement.csv", ImportSamples.NOW, ImportSamples.utc, Locale.US
        )
        val preview = ImportUiState(
            step = ImportStep.PREVIEW, fileName = "statement.csv", currencies = currencies,
            preview = PreviewUiState(planner.plan(ImportChoices()), reading.app, categories, content.unreadable, content.unreadableCount)
        )
        tour("import_preview") { ImportContent(preview, ImportActions()) }
    }

    @Test
    fun firstStart() = tour("first_start") {
        FirstStartContent(CatalogCurrency("EUR", "Euro", "€", 2), isStarting = false, error = null, onChangeCurrency = {}, onStart = {}, onHaveBackup = {})
    }

    @Test
    fun lock() = tour("lock") { LockContent(available = true, error = null, onUnlock = {}, onOpenSecuritySettings = {}) }

    @Test
    fun monthStart() = tour("month_start") {
        MonthStartDialog(stored = 31, monthWith = { Periods(it, TimeZone.getTimeZone("UTC")).month(SampleData.NOW) }, onChosen = {}, onDismiss = {})
    }
}
