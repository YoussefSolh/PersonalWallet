package com.youssefsolh.personalwallet.screenshot

import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.takahirom.roborazzi.captureRoboImage
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.domain.model.MoneyUnit
import com.youssefsolh.personalwallet.domain.model.TransactionType
import com.youssefsolh.personalwallet.domain.util.MoneyFormatter
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.ui.common.AddButton
import com.youssefsolh.personalwallet.presentation.ui.common.AmountField
import com.youssefsolh.personalwallet.presentation.ui.common.EmptyState
import com.youssefsolh.personalwallet.presentation.ui.common.PickerField
import com.youssefsolh.personalwallet.presentation.ui.common.TypeSelector
import com.youssefsolh.personalwallet.presentation.ui.common.UiText
import com.youssefsolh.personalwallet.presentation.ui.lock.LockContent
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionActions
import com.youssefsolh.personalwallet.presentation.ui.screen.AddTransactionContent
import com.youssefsolh.personalwallet.presentation.ui.screen.DashboardContent
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailActions
import com.youssefsolh.personalwallet.presentation.ui.screen.WalletDetailContent
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import com.youssefsolh.personalwallet.ui.theme.moneyColors
import com.youssefsolh.personalwallet.widget.BalanceWidgetState
import com.youssefsolh.personalwallet.widget.BalanceWidgetViews
import com.youssefsolh.personalwallet.widget.paint
import org.junit.Test
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.math.BigDecimal
import java.util.Locale
import androidx.core.splashscreen.R.drawable as SplashDrawables

/** The app's look as a whole: its parts next to each other, and what the system draws of it. */
class LookPicturesTest : ScreenPictures() {

    // --- What the system draws

    /** The mark as Android draws it: icon, themed icon, notification, inside the app, and in the list of widgets. */
    @Test
    @Config(qualifiers = "+h420dp")
    fun mark() {
        captureRoboImage(filePath = "$FOLDER/look_mark.png", roborazziOptions = EXACT) {
            Column(
                modifier = Modifier.fillMaxSize().background(Color(0xFFE3E5E9)).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Drawable(R.mipmap.ic_launcher, Modifier.size(96.dp))
                    Drawable(R.mipmap.ic_launcher, Modifier.size(48.dp))
                    // The way a launcher colours a themed icon: its front layer in one colour, enlarged like the others
                    Surface(shape = CircleShape, color = Color(0xFFCFE8DB), modifier = Modifier.size(96.dp)) {
                        Icon(
                            painterResource(R.drawable.ic_launcher_monochrome),
                            contentDescription = null,
                            tint = Color(0xFF0C3427),
                            modifier = Modifier.fillMaxSize().scale(1.5f)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Drawable(R.drawable.app_mark, Modifier.size(96.dp))
                    Icon(painterResource(R.drawable.ic_notification), contentDescription = null, tint = Color(0xFF1B1D20))
                    Surface(shape = CircleShape, color = Color(RuntimeEnvironment.getApplication().getColor(R.color.brand))) {
                        Icon(
                            painterResource(R.drawable.ic_notification),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.padding(6.dp).size(18.dp)
                        )
                    }
                }
                Drawable(R.drawable.widget_preview, Modifier.size(width = 180.dp, height = 72.dp))
            }
        }
    }

    /** What Android draws before the app runs. Before Android 12 this very picture, from then on one like it. */
    @Test
    fun startScreen() {
        captureRoboImage(filePath = "$FOLDER/look_start_screen.png", roborazziOptions = EXACT) {
            AndroidView(
                factory = { context ->
                    val themed = ContextThemeWrapper(context, R.style.Theme_PersonalWallet_Start)
                    View(themed).apply { background = themed.getDrawable(SplashDrawables.compat_splash_screen_no_icon_background) }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    private val balance = BalanceWidgetState.Balance(BigDecimal("16031.62"), MoneyUnit("$"))
    private val longBalance = BalanceWidgetState.Balance(BigDecimal("1234567890.12"), MoneyUnit("LBP"))

    /** From the smallest size to a large one, over a light, a dark and a green wallpaper. */
    @Test
    @Config(qualifiers = "+h970dp")
    fun widgetSizes() = captureWidget("widget_sizes")

    @Test
    @Config(qualifiers = "+h970dp")
    fun widgetSizesArabic() {
        RuntimeEnvironment.setQualifiers("+ar-ldrtl")
        Locale.setDefault(Locale.forLanguageTag("ar"))
        captureWidget("widget_sizes_ar")
    }

    @Test
    @Config(qualifiers = "+h970dp")
    fun widgetSizesLargeText() {
        RuntimeEnvironment.setFontScale(2f)
        captureWidget("widget_sizes_large")
    }

    private fun captureWidget(name: String) {
        captureRoboImage(filePath = "$FOLDER/$name.png", roborazziOptions = EXACT) {
            Column {
                Wallpaper(Color(0xFFF4EFE6)) {
                    for (state in listOf(balance, BalanceWidgetState.Locked)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Widget(state, DpSize(110.dp, 48.dp))
                            Widget(state, DpSize(140.dp, 48.dp), withAdd = true)
                        }
                    }
                    Widget(longBalance, DpSize(110.dp, 48.dp))
                    Widget(balance, DpSize(200.dp, 48.dp), withAdd = true)
                }
                Wallpaper(Color(0xFF14161B)) {
                    Widget(balance, DpSize(230.dp, 72.dp), withAdd = true)
                    Widget(longBalance, DpSize(230.dp, 72.dp), withAdd = true)
                    Widget(BalanceWidgetState.Locked, DpSize(230.dp, 72.dp), withAdd = true)
                    Widget(BalanceWidgetState.OpenApp, DpSize(230.dp, 72.dp))
                }
                Wallpaper(Color(0xFF1E7F5C)) {
                    Widget(balance, DpSize(328.dp, 200.dp), withAdd = true)
                }
            }
        }
    }

    /** In the colours of Android's own example of a wallpaper, and back in the app's: nothing may be left of them. */
    @Test
    @Config(qualifiers = "+h420dp")
    fun widgetWallpaperColors() {
        captureRoboImage(filePath = "$FOLDER/widget_wallpaper.png", roborazziOptions = EXACT) {
            Wallpaper(Color(0xFF7A8FA6)) {
                Widget(balance, DpSize(230.dp, 72.dp), withAdd = true) { paint(fromWallpaper = true) }
                Widget(BalanceWidgetState.Locked, DpSize(230.dp, 72.dp), withAdd = true) { paint(fromWallpaper = true) }
                Widget(balance, DpSize(230.dp, 72.dp), withAdd = true) { paint(fromWallpaper = true).paint(fromWallpaper = false) }
            }
        }
    }

    @Composable
    private fun Wallpaper(color: Color, content: @Composable () -> Unit) {
        Column(
            modifier = Modifier.background(color).fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) { content() }
    }

    @Composable
    private fun Widget(
        state: BalanceWidgetState,
        size: DpSize,
        withAdd: Boolean = false,
        change: RemoteViews.() -> Unit = {}
    ) {
        AndroidView(
            factory = { context ->
                val views = BalanceWidgetViews.build(context, state).apply(change)
                if (withAdd) views.setViewVisibility(R.id.widget_add, View.VISIBLE)
                FrameLayout(context).apply { addView(views.apply(context, this)) }
            },
            modifier = Modifier.size(size)
        )
    }

    @Composable
    private fun Drawable(@DrawableRes id: Int, modifier: Modifier) {
        AndroidView(factory = { context -> ImageView(context).apply { setImageResource(id) } }, modifier = modifier)
    }

    // --- Parts of screens

    /** Every shared part once: they should look like one family. */
    @Test
    @Config(qualifiers = "+h1250dp")
    fun parts() = capture("look_parts") { Parts() }

    /** Amounts under each other in the digits of every script the app speaks. The points have to line up. */
    @Test
    @Config(qualifiers = "+h620dp")
    fun digits() = capture("look_digits") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val amounts = listOf("1111.11", "987654.32", "45.00", "8080.80")
            listOf("en-US", "ar-EG", "hi-IN-u-nu-deva", "bn-BD").forEach { tag ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        amounts.forEach { amount ->
                            Text(
                                text = MoneyFormatter.format(BigDecimal(amount), MoneyUnit(symbol = ""), Locale.forLanguageTag(tag)),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Right,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Screens and circumstances the other tests don't cover

    @Test
    fun lock() = capture("lock") {
        LockContent(available = true, error = null, onUnlock = {}, onOpenSecuritySettings = {})
    }

    /** With Android's own example of a wallpaper. */
    @Test
    fun wallpaperColors() {
        for ((suffix, mode) in listOf("light" to ThemeMode.LIGHT, "dark" to ThemeMode.DARK)) {
            captureRoboImage(filePath = "$FOLDER/look_wallpaper_$suffix.png", roborazziOptions = EXACT) {
                PersonalWalletTheme(themeMode = mode, dynamicColor = true) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Home() }
                }
            }
        }
    }

    @Test
    fun homeLargeText() = captureLargeText("dashboard") { Home() }

    @Test
    fun walletLargeText() = captureLargeText("wallet_detail") {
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
    fun formLargeText() = captureLargeText("add_transaction") {
        AddTransactionContent(
            state = SampleData.addTransaction,
            actions = AddTransactionActions(),
            onNavigateBack = {},
            onNavigateToAddCategory = {}
        )
    }

    @Composable
    private fun Home() = TabScreen(TopLevelTab.HOME) {
        DashboardContent(state = SampleData.dashboard, onOpenWallet = {}, onAddWallet = {}, onRetry = {})
    }

    @Composable
    private fun Parts() {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Total balance", style = MaterialTheme.typography.titleSmall)
                    Text("$16,031.62", style = MaterialTheme.typography.headlineLarge)
                }
            }
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("A card", style = MaterialTheme.typography.titleMedium)
                    Text("Running text on a card, and a second line of it below", style = MaterialTheme.typography.bodyMedium)
                    AmountLine("Money in", "+$3,200.00", MaterialTheme.moneyColors.income)
                    AmountLine("Money out", "−$84.30", MaterialTheme.moneyColors.expense)
                    AmountLine("Between wallets", "−$500.00", MaterialTheme.moneyColors.transfer)
                    LinearProgressIndicator(progress = { 0.6f }, modifier = Modifier.fillMaxWidth(), drawStopIndicator = {})
                }
            }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                )
            ) {
                Text("Something that wants attention", modifier = Modifier.padding(16.dp))
            }
            TypeSelector(selected = TransactionType.EXPENSE, onSelected = {})
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = true, onClick = {}, label = { Text("Chosen") })
                FilterChip(selected = false, onClick = {}, label = { Text("Not chosen") })
                Switch(checked = true, onCheckedChange = {})
                Switch(checked = false, onCheckedChange = {})
            }
            AmountField(value = "84.30", onValueChange = {}, label = "Amount", unit = MoneyUnit("$"))
            PickerField(
                label = "Date",
                value = "Mar 15, 2026",
                placeholder = "",
                onClick = {},
                trailingIcon = Icons.Default.CalendarToday
            )
            PickerField(label = "Category", value = null, placeholder = "Choose", onClick = {}, error = UiText.Plain("Choose a category."))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = {}) { Text("Main") }
                FilledTonalButton(onClick = {}) { Text("Quieter") }
                OutlinedButton(onClick = {}) { Text("Other") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                AddButton(label = "Add", onClick = {})
                TextButton(onClick = {}) { Text("Only text") }
            }
            EmptyState(
                icon = Icons.Default.AccountBalanceWallet,
                title = "Nothing here yet",
                message = "What to do next is written here."
            )
        }
    }

    @Composable
    private fun AmountLine(label: String, amount: String, color: Color) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(amount, style = MaterialTheme.typography.titleMedium, color = color)
        }
    }

    private companion object {
        const val FOLDER = "src/test/screenshots"
    }
}
