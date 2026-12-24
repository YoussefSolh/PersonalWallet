package com.youssefsolh.personalwallet.baselineprofile

import android.graphics.Point
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/*
 * How the tests here use the app: like a person, by what is on the screen. The phone has to be set to English.
 */

const val APP = "com.youssefsolh.personalwallet"
private const val TIMEOUT_MS = 30_000L

/** The first time it takes a while: the app gets the data of ten years, and keeps it from then on. */
fun fillTheApp() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    device.wakeUp()
    device.executeShellCommand("wm dismiss-keyguard")
    // Notifications would come over the app
    device.executeShellCommand("pm grant $APP android.permission.POST_NOTIFICATIONS")
    device.executeShellCommand("am start -W -n $APP/.measured.MeasureActivity")
    check(device.wait(Until.hasObject(By.text("done")), 5 * 60_000L)) { "The app could not be filled" }
    device.executeShellCommand("am force-stop $APP")
}

/** Home with everything on it. */
fun MacrobenchmarkScope.openHome() {
    startActivityAndWait()
    waitFor(By.text("Total balance"))
}

fun MacrobenchmarkScope.waitFor(what: BySelector): UiObject2 =
    checkNotNull(device.wait(Until.findObject(what), TIMEOUT_MS)) { "$what did not appear" }

/** By its text, or by what a screen reader says for it. */
fun MacrobenchmarkScope.tap(name: String) {
    val exactly = Pattern.compile(Pattern.quote(name))
    val found = device.wait({ it.findObject(By.text(exactly)) ?: it.findObject(By.desc(exactly)) }, TIMEOUT_MS)
    checkNotNull(found) { "$name did not appear" }.click()
}

/** Pushes the list up by most of the screen, as with a thumb in a hurry. */
fun MacrobenchmarkScope.scrollDown(times: Int = 1) = repeat(times) {
    val middle = device.displayWidth / 2
    device.swipe(arrayOf(Point(middle, device.displayHeight * 3 / 4), Point(middle, device.displayHeight / 5)), SWIPE_STEPS)
    device.waitForIdle()
}

/** Ten milliseconds each. */
private const val SWIPE_STEPS = 12
