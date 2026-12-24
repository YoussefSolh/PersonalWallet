package com.youssefsolh.personalwallet

import android.os.Build
import android.os.StrictMode
import android.os.StrictMode.ThreadPolicy
import androidx.annotation.RequiresApi
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import org.junit.rules.ExternalResource
import java.util.Collections

/**
 * Fails a test in which the app's own code waits for a file on the main thread. Nothing moves on the screen meanwhile,
 * and on an old or a full phone that can take a second. Room looks after the database in the same way by itself.
 *
 * Android tells about it from version 9 on. Before that, this does nothing.
 */
class MainThreadWatch : ExternalResource() {

    private val waits = Collections.synchronizedSet(linkedSetOf<String>())

    override fun before() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) startWatching()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun startWatching() = setPolicy(
        ThreadPolicy.Builder().detectDiskReads().detectDiskWrites()
            .penaltyListener({ it.run() }) { violation -> note(violation.stackTrace) }
            .build()
    )

    private fun note(stack: Array<StackTraceElement>) {
        // Whoever asks for the app's own folder makes Android look whether it is there. That takes no time
        if (stack.any { it.className == "android.app.ContextImpl" && it.methodName.startsWith("ensurePrivate") }) return
        // Android and the libraries do it as well, where the app has no say
        val own = stack.filter { it.className.startsWith(APP) }
        if (own.isNotEmpty() && own.none { it.className in ON_PURPOSE }) waits += own.take(3).joinToString(" < ")
    }

    override fun after() {
        setPolicy(ThreadPolicy.LAX)
        assertWithMessage("Waits for a file on the main thread").that(waits.toList()).isEmpty()
    }

    private fun setPolicy(policy: ThreadPolicy) =
        InstrumentationRegistry.getInstrumentation().runOnMainSync { StrictMode.setThreadPolicy(policy) }

    private companion object {
        const val APP = "com.youssefsolh.personalwallet."

        /** It leaves its mark before anything that could end the app, so nothing can go on until it is written. */
        val ON_PURPOSE = setOf("${APP}data.crash.StartWatch")
    }
}
