package com.youssefsolh.personalwallet.testutil

import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.robolectric.Shadows.shadowOf

/**
 * Like [runBlocking], but the main thread goes on working while it waits. The settings write one change after the other, and
 * a change that was asked for on the main thread is finished there. If the test before has left one, or the app has just begun
 * one, a test that holds the main thread would wait for ever.
 */
fun <T> whileMainGoesOn(timeoutMillis: Long = 60_000, block: suspend CoroutineScope.() -> T): T {
    val work = CoroutineScope(Dispatchers.IO).async(block = block)
    val end = System.nanoTime() + timeoutMillis * 1_000_000
    while (!work.isCompleted) {
        check(System.nanoTime() < end) { "Not finished after $timeoutMillis ms" }
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(1)
    }
    return runBlocking { work.await() }
}
