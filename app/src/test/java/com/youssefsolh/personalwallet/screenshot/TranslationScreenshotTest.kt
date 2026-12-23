package com.youssefsolh.personalwallet.screenshot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.navigation.WalletAppScaffold
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListActions
import com.youssefsolh.personalwallet.presentation.ui.screen.DebtListContent
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.ReportsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsActions
import com.youssefsolh.personalwallet.presentation.ui.screen.SettingsContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/**
 * Two screens with a lot of text in every language, to see that nothing is cut off, and
 * more of them in Arabic, where everything runs from right to left. See [ScreenshotTest]
 * for how the pictures are compared and accepted.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-normal-long-notround-any-xhdpi-keyshidden-nonav")
class TranslationScreenshotTest(private val language: AppLanguage) {

    private val previousTimeZone = TimeZone.getDefault()
    private val previousLocale = Locale.getDefault()

    @Before
    fun useLanguage() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val direction = if (language == AppLanguage.ARABIC) "ldrtl" else "ldltr"
        RuntimeEnvironment.setQualifiers("+${language.tag}-$direction")
        Locale.setDefault(Locale.forLanguageTag(language.tag))
    }

    @After
    fun restore() {
        TimeZone.setDefault(previousTimeZone)
        Locale.setDefault(previousLocale)
    }

    @Test
    fun reports() = capture("reports") {
        TabScreen(TopLevelTab.REPORTS) {
            ReportsContent(state = SampleData.reports, actions = ReportsActions())
        }
    }

    @Test
    fun settings() = capture("settings") {
        TabScreen(TopLevelTab.SETTINGS) {
            SettingsContent(
                state = SampleData.settings,
                lockAvailable = true,
                actions = SettingsActions(),
                language = language
            )
        }
    }

    @Test
    fun walletDetail() = captureRightToLeft("wallet_detail") {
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
    fun addTransaction() = captureRightToLeft("add_transaction") {
        AddTransactionContent(
            state = SampleData.addTransaction,
            actions = AddTransactionActions(),
            onNavigateBack = {},
            onNavigateToAddCategory = {}
        )
    }

    @Test
    fun debts() = captureRightToLeft("debts") {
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

    @Composable
    private fun TabScreen(tab: TopLevelTab, content: @Composable () -> Unit) {
        WalletAppScaffold(currentTab = tab, onTabSelected = {}) { modifier ->
            Box(modifier = modifier) { content() }
        }
    }

    private fun captureRightToLeft(name: String, content: @Composable () -> Unit) {
        if (language == AppLanguage.ARABIC) capture(name, content)
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        captureRoboImage(filePath = "src/test/screenshots/${name}_${language.tag}.png", roborazziOptions = EXACT) {
            PersonalWalletTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    content()
                }
            }
        }
    }

    companion object {
        /** English is what [ScreenshotTest] draws. */
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun languages(): List<Array<Any>> = AppLanguage.entries.filter { it != AppLanguage.ENGLISH }.map { arrayOf(it) }
    }
}
