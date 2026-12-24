package com.youssefsolh.personalwallet

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule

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
