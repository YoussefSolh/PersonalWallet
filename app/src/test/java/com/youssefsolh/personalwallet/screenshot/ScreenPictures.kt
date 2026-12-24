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
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Locale
import java.util.TimeZone

/**
 * For the pictures of one part of the app: extend this, and call [capture] with a name that no
 * other test uses. How the comparison works is explained in [ScreenshotTest].
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp-normal-long-notround-any-xhdpi-keyshidden-nonav")
abstract class ScreenPictures {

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

    /** In the light and in the dark theme. */
    protected fun capture(name: String, content: @Composable () -> Unit) {
        draw("${name}_light", ThemeMode.LIGHT, content)
        draw("${name}_dark", ThemeMode.DARK, content)
    }

    /** In Arabic, from right to left. */
    protected fun captureArabic(name: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers("+ar-ldrtl")
        Locale.setDefault(Locale.forLanguageTag("ar"))
        draw("${name}_ar", ThemeMode.LIGHT, content)
    }

    /** With text at twice its size, the largest Android offers. */
    protected fun captureLargeText(name: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setFontScale(2f)
        draw("${name}_large", ThemeMode.LIGHT, content)
    }

    /** One of the tab screens, inside the app's frame with the bottom bar. */
    @Composable
    protected fun TabScreen(tab: TopLevelTab, content: @Composable () -> Unit) {
        WalletAppScaffold(currentTab = tab, onTabSelected = {}) { modifier ->
            Box(modifier = modifier) { content() }
        }
    }

    protected fun draw(name: String, themeMode: ThemeMode, content: @Composable () -> Unit) {
        captureRoboImage(filePath = "src/test/screenshots/$name.png", roborazziOptions = EXACT) {
            PersonalWalletTheme(themeMode = themeMode, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    content()
                }
            }
        }
    }
}
