package com.youssefsolh.personalwallet.testutil

/**
 * Tries [check] until it passes, for what happens on another thread. MockK can wait as well, but it waits for a call
 * that is still to come: when the call was quicker, it sits out all of its time.
 */
fun eventually(timeoutMillis: Long = 5_000, check: () -> Unit) {
    val end = System.nanoTime() + timeoutMillis * 1_000_000
    while (true) {
        try {
            return check()
        } catch (e: AssertionError) {
            if (System.nanoTime() > end) throw e
        }
        Thread.sleep(5)
    }
}
