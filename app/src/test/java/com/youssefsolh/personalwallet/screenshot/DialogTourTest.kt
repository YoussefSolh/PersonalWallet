package com.youssefsolh.personalwallet.screenshot

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.youssefsolh.personalwallet.domain.model.ThemeMode
import com.youssefsolh.personalwallet.presentation.home.DateRangeDialog
import com.youssefsolh.personalwallet.presentation.home.FilterSheet
import com.youssefsolh.personalwallet.presentation.home.ListFilters
import com.youssefsolh.personalwallet.presentation.home.SearchActions
import com.youssefsolh.personalwallet.presentation.home.SearchControls
import com.youssefsolh.personalwallet.presentation.home.TransactionDetailsContent
import com.youssefsolh.personalwallet.presentation.home.WholeBottomSheet
import com.youssefsolh.personalwallet.presentation.ui.common.CategoryDialog
import com.youssefsolh.personalwallet.presentation.ui.common.DayPickerDialog
import com.youssefsolh.personalwallet.presentation.ui.common.DiscardDialog
import com.youssefsolh.personalwallet.presentation.ui.screen.StartupFailedContent
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

private const val LAND = "w640dp-h360dp-normal-long-notround-land-mdpi-keyshidden-nonav"
private const val SPLIT = "w320dp-h480dp-normal-long-notround-port-mdpi-keyshidden-nonav"
private const val TABLET = "w1280dp-h800dp-xlarge-notlong-notround-land-mdpi-keyshidden-nonav"

@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DialogTourTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun region() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.US)
    }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            PersonalWalletTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage(filePath = "src/test/screenshots/tour_dialog_$name.png", roborazziOptions = EXACT)
    }

    @Composable private fun Day() = DayPickerDialog(SampleData.NOW, {}, {})
    @Composable private fun Range() = DateRangeDialog(SampleData.NOW - 20L * 86_400_000, SampleData.NOW, { _, _ -> }, {})
    @Composable private fun Ask() = DiscardDialog({}, {})
    @Composable private fun Categories() = CategoryDialog(HomeSamples.categories, null, {}, {}, onAddCategory = {})
    @Composable private fun Details() = WholeBottomSheet({}) {
        TransactionDetailsContent(HomeSamples.listed("shop"), {}, {}, {}, {})
    }
    @Composable private fun Filters() = FilterSheet(
        HomeSamples.transactionsTab.copy(filters = ListFilters()),
        SearchControls(isSearchOpen = false, takesFocus = false, isFilterOpen = true, onSearchOpen = {}, onFilterOpen = {}),
        SearchActions(), offersWallets = true
    )

    @Test @Config(qualifiers = LAND) fun dayLand() = shoot("day_a") { Day() }
    @Test @Config(qualifiers = SPLIT) fun daySplit() = shoot("day_b") { Day() }
    @Test @Config(qualifiers = TABLET) fun dayTablet() = shoot("day_c") { Day() }
    @Test @Config(qualifiers = LAND) fun rangeLand() = shoot("range_a") { Range() }
    @Test @Config(qualifiers = SPLIT) fun rangeSplit() = shoot("range_b") { Range() }
    @Test @Config(qualifiers = TABLET) fun rangeTablet() = shoot("range_c") { Range() }
    @Test @Config(qualifiers = LAND) fun askLand() = shoot("ask_a") { Ask() }
    @Test @Config(qualifiers = SPLIT) fun askSplit() = shoot("ask_b") { Ask() }
    @Test @Config(qualifiers = TABLET) fun askTablet() = shoot("ask_c") { Ask() }
    @Test @Config(qualifiers = LAND) fun categoriesLand() = shoot("categories_a") { Categories() }
    @Test @Config(qualifiers = SPLIT) fun categoriesSplit() = shoot("categories_b") { Categories() }
    @Test @Config(qualifiers = TABLET) fun categoriesTablet() = shoot("categories_c") { Categories() }
    @Test @Config(qualifiers = LAND) fun detailsLand() = shoot("details_a") { Details() }
    @Test @Config(qualifiers = SPLIT) fun detailsSplit() = shoot("details_b") { Details() }
    @Test @Config(qualifiers = TABLET) fun detailsTablet() = shoot("details_c") { Details() }
    @Test @Config(qualifiers = LAND) fun filtersLand() = shoot("filters_a") { Filters() }
    @Test @Config(qualifiers = SPLIT) fun filtersSplit() = shoot("filters_b") { Filters() }
    @Test @Config(qualifiers = TABLET) fun filtersTablet() = shoot("filters_c") { Filters() }
}
