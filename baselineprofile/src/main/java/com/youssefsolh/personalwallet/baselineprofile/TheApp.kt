package com.youssefsolh.personalwallet.baselineprofile

import android.graphics.Point
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import java.util.regex.Pattern

/*
 * How the tests here use the app: like a person, by what is on the screen. The phone has to be set to English.
 */

const val APP = BuildConfig.APP

/** Where its code lies. That stays, whatever the application id is. */
private const val CODE = "com.youssefsolh.personalwallet"
private const val TIMEOUT_MS = 10_000L

/** The first time it takes a while: the app gets the data of ten years, and keeps it from then on. */
fun fillTheApp() {
    val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    device.wakeUp()
    device.executeShellCommand("wm dismiss-keyguard")
    // Notifications would come over the app
    device.executeShellCommand("pm grant $APP android.permission.POST_NOTIFICATIONS")
    device.executeShellCommand("am start -W -n $APP/$CODE.measured.MeasureActivity")
    check(device.wait(Until.hasObject(By.text("done")), 5 * 60_000L)) { "The app could not be filled" }
    device.executeShellCommand("am force-stop $APP")
}

/** Home with everything on it. */
fun MacrobenchmarkScope.openHome() {
    startActivityAndWait()
    waitFor("Total balance")
}

/** Home again, scrolled to where it was left. The gear at the top is only there. */
fun MacrobenchmarkScope.waitForHome() = waitFor("Settings")

/** The tab with all transactions, with those of the last days on it. */
fun MacrobenchmarkScope.openTransactions() {
    tap("Transactions")
    // The magnifying glass is only there
    waitFor("Search")
    waitFor("Today")
}

/** Until something on the screen has [words] in its text, or in what a screen reader says for it. */
fun MacrobenchmarkScope.waitFor(words: String) {
    find(words) { it.named(Pattern.compile(".*${Pattern.quote(words)}.*", Pattern.DOTALL)) }
}

/** By its whole name: its text, or what a screen reader says for it. */
fun MacrobenchmarkScope.tap(name: String) = find(name) { it.named(Pattern.compile(Pattern.quote(name))) }.click()

/** The first one of a kind, a category for example, whose name depends on what was used most. */
fun MacrobenchmarkScope.tapFirstChoice() = find("a choice") { it.findObject(By.clazz("android.widget.RadioButton")) }.click()

/** The only field for text on the screen, or the first one. */
fun MacrobenchmarkScope.type(text: String) {
    find("a field for $text") { it.findObject(By.clazz("android.widget.EditText")) }.text = text
}

private fun UiDevice.named(pattern: Pattern): UiObject2? = findObject(By.text(pattern)) ?: findObject(By.desc(pattern))

/** What is further down is only there after scrolling. */
private fun MacrobenchmarkScope.find(name: String, search: (UiDevice) -> UiObject2?): UiObject2 {
    repeat(3) {
        device.wait(search, TIMEOUT_MS)?.let { return it }
        scrollDown()
    }
    error("Could not find $name")
}

/** Pushes the list up by most of the screen, as with a thumb in a hurry. */
fun MacrobenchmarkScope.scrollDown(times: Int = 1) = repeat(times) {
    val middle = device.displayWidth / 2
    device.swipe(arrayOf(Point(middle, device.displayHeight * 3 / 4), Point(middle, device.displayHeight / 5)), SWIPE_STEPS)
    device.waitForIdle()
}

/** Ten milliseconds each. */
private const val SWIPE_STEPS = 12
