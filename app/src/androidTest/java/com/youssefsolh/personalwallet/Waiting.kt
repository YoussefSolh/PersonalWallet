package com.youssefsolh.personalwallet

import android.app.Activity
import android.os.SystemClock
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage

/**
 * Waits until something on the screen matches, and also for the app itself: while it starts or changes its language there
 * is no screen at all. waitUntilAtLeastOneExists gives up after two seconds of that, and a slow emulator needs more.
 */
fun ComposeTestRule.waitFor(matcher: SemanticsMatcher, timeoutMillis: Long) =
    waitUntil(timeoutMillis) { isOnScreen(matcher) }

fun ComposeTestRule.waitUntilGone(matcher: SemanticsMatcher, timeoutMillis: Long) =
    waitUntil(timeoutMillis) { !isOnScreen(matcher) }

private fun ComposeTestRule.isOnScreen(matcher: SemanticsMatcher): Boolean =
    onAllNodes(matcher).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

/**
 * Waits until the keyboard has come and stands still, as whoever types with it does. A slow emulator shows it long after
 * a field has asked for it. If it comes between finding a button and tapping on it, the button is behind it by then, and
 * the tap goes nowhere. An emulator with a keyboard of its own shows none, so this goes on without one after a while.
 */
fun waitForKeyboard(activity: Activity, atMostMillis: Long = 5_000) {
    val start = SystemClock.uptimeMillis()
    var height = 0
    var since = start
    while (SystemClock.uptimeMillis() - start < atMostMillis) {
        val now = keyboardHeight(activity)
        if (now != height) since = SystemClock.uptimeMillis()
        height = now
        if (height > 0 && SystemClock.uptimeMillis() - since > STANDS_STILL_MILLIS) return
        SystemClock.sleep(50)
    }
}

/** It first comes with a line of suggestions, and without it a moment later when the field is for a number. */
private const val STANDS_STILL_MILLIS = 700

private fun keyboardHeight(activity: Activity): Int {
    var height = 0
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        height = ViewCompat.getRootWindowInsets(activity.window.decorView)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
    }
    return height
}

/**
 * Makes a [change] after which Android builds the screen anew, such as another language, and waits for the new screen.
 *
 * Nothing may be asked of the Compose rule in the meantime. It waits for the next frame of the screen it knows, and when
 * that is taken away before, it waits for ever. On Android 16 and 17 this happened in most runs.
 */
fun rebuildScreen(timeoutMillis: Long, change: () -> Unit) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val before = shownActivity()
    instrumentation.runOnMainSync(change)
    val deadline = SystemClock.uptimeMillis() + timeoutMillis
    while (shownActivity().let { it == null || it === before }) {
        check(SystemClock.uptimeMillis() < deadline) { "The screen was not built anew" }
        SystemClock.sleep(50)
    }
    instrumentation.waitForIdleSync()
}

private fun shownActivity(): Activity? {
    var activity: Activity? = null
    InstrumentationRegistry.getInstrumentation().runOnMainSync {
        activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).firstOrNull()
    }
    return activity
}
