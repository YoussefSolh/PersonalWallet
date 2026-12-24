package com.youssefsolh.personalwallet

import android.app.Activity
import android.os.SystemClock
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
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
