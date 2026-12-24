package com.youssefsolh.personalwallet.screenshot

import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.navigation.WalletAppScaffold
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCategoryContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddCurrencyContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AllTransactionsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.BudgetsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.CategoryListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.DashboardContent
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditPersonDebtContent
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringActions
import com.youssefsolh.personalwallet.presentation.ui.screen.EditRecurringContent
import com.youssefsolh.personalwallet.presentation.ui.screen.LoginActions
import com.youssefsolh.personalwallet.presentation.ui.screen.LoginContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ManageCurrenciesContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtActions
import com.youssefsolh.personalwallet.presentation.ui.screen.PersonDebtContent
import com.youssefsolh.personalwallet.presentation.ui.screen.PrivacyScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.RecurringListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.StartupFailedContent
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferActions
import com.youssefsolh.personalwallet.presentation.ui.screen.TransferContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WallpaperColorsRow
import com.youssefsolh.personalwallet.presentation.viewmodel.AddCategoryUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AuthUiState
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.math.BigDecimal
import java.util.Locale
import java.util.TimeZone

/**
 * Draws the main screens with fixed sample data, in the light and in the dark theme,
 * and compares each picture with its reference image in app/src/test/screenshots.
 *
 * The screens are drawn on the JVM by Robolectric, so no device is needed. What the
 * comparison does is chosen in app/build.gradle.kts: by default a new or changed
 * picture is written to app/build/outputs/roborazzi (as name_actual.png, with
 * name_compare.png showing the difference) and the test still passes; CI then fails
 * the build if that folder has any. To accept a change, replace the reference image
 * with the new picture: CI attaches them to the failed run as "screenshots".
 */
/** Every pixel counts. By default a hundredth of the image may differ, which is a whole line of text. */
internal val EXACT = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f))

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-normal-long-notround-any-xhdpi-keyshidden-nonav")
class ScreenshotTest {

    private val previousTimeZone = TimeZone.getDefault()
    private val previousLocale = Locale.getDefault()

    @Before
    fun fixRegionAndTimeZone() {
        // The same amounts and dates on every machine
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreRegionAndTimeZone() {
        TimeZone.setDefault(previousTimeZone)
        Locale.setDefault(previousLocale)
    }

    @Test
    fun dashboard() = capture("dashboard") {
        TabScreen(TopLevelTab.HOME) {
            DashboardContent(
                state = SampleData.dashboard,
                onOpenWallet = {},
                onAddWallet = {},
                onRetry = {}
            )
        }
    }

    @Test
    fun dashboardEmpty() = capture("dashboard_empty") {
        TabScreen(TopLevelTab.HOME) {
            DashboardContent(
                state = SampleData.dashboardEmpty,
                onOpenWallet = {},
                onAddWallet = {},
                onRetry = {}
            )
        }
    }

    @Test
    fun walletDetail() = capture("wallet_detail") {
        WalletDetailContent(
            state = SampleData.walletDetail,
            actions = WalletDetailActions(),
            onNavigateBack = {},
            onAddTransaction = {},
            onTransfer = {},
            onEditWallet = {},
            onEditTransaction = {}
        )
    }

    @Test
    fun addTransaction() = capture("add_transaction") {
        AddTransactionContent(
            state = SampleData.addTransaction,
            actions = AddTransactionActions(),
            onNavigateBack = {},
            onNavigateToAddCategory = {}
        )
    }

    @Test
    fun transfer() = capture("transfer") {
        TransferContent(
            state = SampleData.transfer,
            actions = TransferActions(),
            onNavigateBack = {}
        )
    }

    @Test
    fun reports() = capture("reports") {
        TabScreen(TopLevelTab.REPORTS) {
            ReportsContent(state = SampleData.reports, actions = ReportsActions())
        }
    }

    /** A year of months on a screen tall enough to show the whole report, down to the last category. */
    @Test
    @Config(qualifiers = "+h1500dp")
    fun reportsYear() = capture("reports_year") {
        TabScreen(TopLevelTab.REPORTS) {
            ReportsContent(state = SampleData.reportsYear, actions = ReportsActions())
        }
    }

    /** Tall enough to show the debts with people and those between wallets. */
    @Test
    @Config(qualifiers = "+h1300dp")
    fun debts() = capture("debts") {
        TabScreen(TopLevelTab.DEBTS) {
            DebtListContent(
                state = SampleData.debts,
                people = SampleData.personDebts,
                actions = DebtListActions(),
                onAddDebt = {},
                onOpenDebt = {}
            )
        }
    }

    @Test
    fun personDebt() = capture("person_debt") {
        PersonDebtContent(state = SampleData.personDebt, actions = PersonDebtActions(), onNavigateBack = {}, onEdit = {})
    }

    @Test
    fun editPersonDebt() = capture("edit_person_debt") {
        EditPersonDebtContent(
            state = SampleData.editPersonDebt,
            actions = EditPersonDebtActions(),
            onNavigateBack = {},
            onChooseCurrency = {}
        )
    }

    @Test
    fun login() = capture("login") {
        LoginContent(
            state = AuthUiState(error = UiText.Resource(R.string.error_network)),
            actions = LoginActions()
        )
    }

    @Test
    fun startupFailed() = capture("startup_failed") {
        StartupFailedContent(onRetry = {}, onStartEmpty = {})
    }

    /** Tall enough to show every setting. */
    @Test
    @Config(qualifiers = "+h1400dp")
    fun settings() = capture("settings") {
        TabScreen(TopLevelTab.SETTINGS) {
            SettingsContent(
                state = SampleData.settings,
                lockAvailable = true,
                actions = SettingsActions(),
                wallpaperColorsRow = { WallpaperColorsRow(enabled = false, onEnabledChange = {}) }
            )
        }
    }

    /** Tall enough to show every card. */
    @Test
    @Config(qualifiers = "+h1700dp")
    fun backup() = capture("backup") {
        BackupContent(state = SampleData.backup, actions = BackupActions(), onNavigateBack = {})
    }

    @Test
    fun budgets() = capture("budgets") {
        BudgetsContent(state = SampleData.budgets, actions = BudgetsActions(), onNavigateBack = {})
    }

    @Test
    fun recurring() = capture("recurring") {
        RecurringListContent(state = SampleData.recurring, onNavigateBack = {}, onAdd = {}, onEdit = {}, onRetry = {})
    }

    @Test
    fun editRecurring() = capture("edit_recurring") {
        EditRecurringContent(state = SampleData.editRecurring, actions = EditRecurringActions(), onNavigateBack = {})
    }

    @Test
    fun allTransactions() = capture("all_transactions") {
        AllTransactionsContent(
            state = SampleData.allTransactions,
            onNavigateBack = {},
            onOpenTransaction = { _, _ -> },
            onQueryChanged = {},
            onTypeSelected = {},
            onLoadMore = {},
            onRetry = {}
        )
    }

    /** Tall enough to show every section. */
    @Test
    @Config(qualifiers = "+h1300dp")
    fun privacy() = capture("privacy") {
        PrivacyScreen(onNavigateBack = {})
    }

    @Test
    fun categories() = capture("categories") {
        CategoryListContent(
            state = SampleData.categoryList,
            onNavigateBack = {},
            onAdd = {},
            onEdit = {},
            onDelete = {},
            onRetry = {},
            onMessageShown = {}
        )
    }

    @Test
    fun addCategory() = capture("add_category") {
        AddCategoryContent(
            state = AddCategoryUiState(name = "Hobbies", icon = "🎨", color = "#009688"),
            actions = AddCategoryActions(),
            onNavigateBack = {}
        )
    }

    @Test
    fun currencies() = capture("currencies") {
        ManageCurrenciesContent(
            state = SampleData.currencyList,
            onNavigateBack = {},
            onAdd = {},
            onEdit = {},
            onMakeDefault = {},
            onDelete = {},
            onAutoRatesChanged = {},
            onUpdateRates = {},
            onRetry = {},
            onMessageShown = {}
        )
    }

    /** After an update that left one rate for the user to decide on. */
    @Test
    fun currenciesWithRateToCheck() = capture("currencies_rate_to_check") {
        ManageCurrenciesContent(
            state = SampleData.currencyListWithRateToCheck,
            onNavigateBack = {},
            onAdd = {},
            onEdit = {},
            onMakeDefault = {},
            onDelete = {},
            onAutoRatesChanged = {},
            onUpdateRates = {},
            onRetry = {},
            onMessageShown = {}
        )
    }

    @Test
    fun addCurrency() = capture("add_currency") {
        AddCurrencyContent(state = SampleData.addCurrency, actions = AddCurrencyActions(), onNavigateBack = {})
    }

    /** One of the four tab screens, inside the app's frame with the bottom bar. */
    @Composable
    private fun TabScreen(tab: TopLevelTab, content: @Composable () -> Unit) {
        WalletAppScaffold(currentTab = tab, onTabSelected = {}) { modifier ->
            Box(modifier = modifier) { content() }
        }
    }

    /** Each state of the widget as the home screen draws it, over the colour of a wallpaper. */
    @Test
    fun widget() {
        val states = listOf(
            BalanceWidgetState.Balance(BigDecimal("16031.62"), MoneyUnit("$")),
            BalanceWidgetState.Balance(BigDecimal("1234567890"), MoneyUnit("L£", decimals = 0), withoutRate = listOf("KWD")),
            BalanceWidgetState.Locked,
            BalanceWidgetState.OpenApp
        )
        for ((suffix, night) in listOf("light" to "notnight", "dark" to "night")) {
            RuntimeEnvironment.setQualifiers("+$night")
            captureRoboImage(filePath = "$SCREENSHOT_DIR/widget_$suffix.png", roborazziOptions = EXACT) {
                Column(
                    modifier = Modifier
                        .background(Color(0xFF7A8FA6))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    states.forEach { state ->
                        AndroidView(
                            factory = { context ->
                                FrameLayout(context).apply { addView(BalanceWidgetViews.build(context, state).apply(context, this)) }
                            },
                            modifier = Modifier.size(width = 220.dp, height = 72.dp)
                        )
                    }
                }
            }
        }
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        val themes = listOf("light" to ThemeMode.LIGHT, "dark" to ThemeMode.DARK)
        for ((suffix, themeMode) in themes) {
            captureRoboImage(filePath = "$SCREENSHOT_DIR/${name}_$suffix.png", roborazziOptions = EXACT) {
                PersonalWalletTheme(themeMode = themeMode, dynamicColor = false) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        content()
                    }
                }
            }
        }
    }

    private companion object {
        /** Relative to the app module, which is where Gradle runs the tests. */
        const val SCREENSHOT_DIR = "src/test/screenshots"
    }
}
