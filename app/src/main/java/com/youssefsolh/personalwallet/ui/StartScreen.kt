package com.youssefsolh.personalwallet.ui

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.splashscreen.SplashScreen

/** How many things on the screen are not ready yet. Only touched on the main thread. */
private var notReady = 0

/**
 * Keeps the system's start screen up while this is on the screen. LoadingState uses it: at the start
 * of the app the start screen stays instead of giving way to a spinner. Once the start screen is gone
 * this has no effect.
 */
@Composable
fun HoldStartScreen() {
    val view = LocalView.current
    DisposableEffect(view) {
        notReady++
        onDispose {
            notReady--
            // While the start screen is up nothing is drawn, and Compose puts off laying out what is
            // new until it is. What comes next may have a HoldStartScreen of its own, but parts of it
            // are only built during layout: ask for that now, so that the next check knows
            view.requestLayout()
        }
    }
}

/**
 * The start screen stays as long as there is something that is not ready, but not for ever: a start
 * that takes long, for example because an update rearranges the data, shows that it is going on.
 */
class StartScreenCondition(private val clock: () -> Long = SystemClock::uptimeMillis) : SplashScreen.KeepOnScreenCondition {

    private val startedAt = clock()

    override fun shouldKeepOnScreen(): Boolean = notReady > 0 && clock() - startedAt < LONGEST_MS

    internal companion object {
        const val LONGEST_MS = 3_000L
    }
}
