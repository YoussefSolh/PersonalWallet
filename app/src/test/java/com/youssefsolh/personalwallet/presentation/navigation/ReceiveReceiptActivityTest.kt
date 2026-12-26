package com.youssefsolh.personalwallet.presentation.navigation

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.text.SpannableString
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.domain.receipt.ReceiptReader
import com.youssefsolh.personalwallet.presentation.help.Feature
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Any app can start it, with anything in the request. */
@RunWith(RobolectricTestRunner::class)
class ReceiveReceiptActivityTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val realClock = OpenRequests.clock
    private var now = 1_000L

    @Before
    fun setClock() {
        OpenRequests.clock = { now }
        OpenRequests.take()
    }

    @After
    fun resetClock() {
        OpenRequests.take()
        OpenRequests.clock = realClock
    }

    private fun share(change: Intent.() -> Unit = {}): Intent {
        val request = Intent(Intent.ACTION_SEND).setClass(context, ReceiveReceiptActivity::class.java).setType("text/plain").apply(change)
        val activity = Robolectric.buildActivity(ReceiveReceiptActivity::class.java, request).create().get()
        assertThat(activity.isFinishing).isTrue()
        return shadowOf(activity).nextStartedActivity
    }

    private fun waiting(): String? = (OpenRequests.take() as ReceiptText?)?.text

    @Test
    fun `the text waits for the app, which is started like from the launcher`() {
        val started = share { putExtra(Intent.EXTRA_TEXT, SpannableString("TOTAL 12.50")) }
        assertThat(started.component).isEqualTo(ComponentName(context, MainActivity::class.java))
        assertThat(started.extras).isNull()
        assertThat(started.data).isNull()
        assertThat(started.clipData).isNull()
        assertThat(waiting()).isEqualTo("TOTAL 12.50")
        assertThat(waiting()).isNull()
    }

    @Test
    fun `a text that is too long is cut`() {
        share { putExtra(Intent.EXTRA_TEXT, "1".repeat(ReceiptReader.MAX_LENGTH * 3)) }
        assertThat(waiting()).hasLength(ReceiptReader.MAX_LENGTH)
    }

    @Test
    fun `anything else only opens the app`() {
        val requests = listOf<Intent.() -> Unit>(
            {},
            { putExtra(Intent.EXTRA_TEXT, " \n ") },
            { putExtra(Intent.EXTRA_TEXT, 5) },
            { putExtra(Intent.EXTRA_TEXT, arrayOf("TOTAL 12.50")) },
            { putExtra(Intent.EXTRA_TEXT, "TOTAL 12.50").setType("text/html") },
            { putExtra(Intent.EXTRA_TEXT, "TOTAL 12.50").setAction(Intent.ACTION_VIEW) },
            { putExtra("screen", "DEBT").putExtra("id", "d1") }
        )
        for (request in requests) {
            share(request)
            assertThat(OpenRequests.take()).isNull()
        }
    }

    @Test
    fun `who unlocks the app much later has something else in mind`() {
        share { putExtra(Intent.EXTRA_TEXT, "TOTAL 12.50") }
        now += OpenRequests.MAX_WAIT_MS + 1
        assertThat(waiting()).isNull()
    }

    @Test
    fun `it is the only way in for other apps besides the launcher icon`() {
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
        )
        val own = listOfNotNull(info.activities, info.services, info.receivers, info.providers).flatMap { it.toList() }
            .filter { it.exported && it.name.startsWith("com.youssefsolh.") }.map { it.name }
        // Without the feature this one is not there for anybody, so no other app offers it
        assertThat(own).containsExactlyElementsIn(listOfNotNull(MainActivity::class.java.name, ReceiveReceiptActivity::class.java.name.takeIf { Feature.RECEIPTS_ARE_READ }))
        val door = context.packageManager.getActivityInfo(ComponentName(context, ReceiveReceiptActivity::class.java), PackageManager.MATCH_DISABLED_COMPONENTS)
        assertThat(door.taskAffinity.orEmpty()).isEmpty()
    }
}
