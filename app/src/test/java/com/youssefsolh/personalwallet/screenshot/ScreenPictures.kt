package com.youssefsolh.personalwallet.screenshot

import android.app.Application
import android.content.ComponentName
import android.os.Looper
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziActivity
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenIfMultipleWindows
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.presentation.navigation.TopLevelTab
import com.youssefsolh.personalwallet.presentation.navigation.WalletAppScaffold
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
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

    /**
     * Compose has one queue for all tests of a process. When a test changes a state at its very end, the news of it still
     * waits there, and would block the queue: no later picture had its cursor, or anything else that begins with an effect.
     */
    @After
    fun finishWhatWaits() = shadowOf(Looper.getMainLooper()).idle()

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
        drawAtRest("src/test/screenshots/$name.png") {
            PersonalWalletTheme(themeMode = themeMode, dynamicColor = false) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    content()
                }
            }
        }
    }
}

/**
 * Draws [content] into the picture at [path] once it has come to rest. Right after the start a form
 * is still about to take the focus or to scroll, and how far that has got is different each time.
 * Whatever is drawn also has to be usable with a screen reader and with any finger.
 */
@OptIn(InternalRoborazziApi::class)
internal fun drawAtRest(path: String, content: @Composable () -> Unit) {
    val app: Application = ApplicationProvider.getApplicationContext()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, RoborazziActivity::class.java))
    ActivityScenario.launch<RoborazziActivity>(RoborazziActivity.createIntent(app)).use { scenario ->
        scenario.onActivity { it.setContent { content() } }
        shadowOf(Looper.getMainLooper()).idleFor(TIME_TO_REST)
        scenario.onActivity { activity ->
            captureScreenIfMultipleWindows(File(path), EXACT) {
                val composition = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
                composition.getChildAt(0).captureRoboImage(path, EXACT)
            }
            assertUsableByEveryone(File(path).name)
        }
    }
}

/** Longer than anything moves, and in the middle of a second in which the cursor of a field is visible. */
private val TIME_TO_REST = Duration.ofMillis(1200)
