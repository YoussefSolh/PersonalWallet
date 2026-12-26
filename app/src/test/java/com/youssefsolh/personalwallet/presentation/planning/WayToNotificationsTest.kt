package com.youssefsolh.personalwallet.presentation.planning

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** A button for notifications leads somewhere, whatever the user has answered before. */
@RunWith(RobolectricTestRunner::class)
class WayToNotificationsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val app: Application = ApplicationProvider.getApplicationContext()
    private var answers = 0

    /** What Android says about asking again, before and after its question. */
    private fun open(before: Boolean, after: Boolean, answer: Boolean) {
        shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(answer)
        fun offerToAskAgain(offers: Boolean) =
            shadowOf(app.packageManager).setShouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS, offers)
        offerToAskAgain(before)
        // Asked only when they are not allowed already
        if (answer) shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(false)
        val registry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) {
                offerToAskAgain(after)
                shadowOf(app.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(answer)
                dispatchResult(requestCode, answer)
            }
        }
        val owner = object : ActivityResultRegistryOwner { override val activityResultRegistry = registry }
        rule.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                val way = rememberWayToNotifications { answers++ }
                Button(onClick = way) { Text("Allow") }
            }
        }
        rule.onNodeWithText("Allow").performClick()
        rule.waitForIdle()
        assertThat(answers).isEqualTo(1)
    }

    private fun opened(): String? = shadowOf(rule.activity).nextStartedActivity?.action

    @Test
    fun `where Android does not ask any more the settings open`() {
        open(before = false, after = false, answer = false)
        assertThat(opened()).isEqualTo(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
    }

    @Test
    fun `whoever has just said no is not sent anywhere`() {
        open(before = false, after = true, answer = false)
        assertThat(opened()).isNull()
    }

    @Test
    fun `nor is somebody who says no for the second time`() {
        open(before = true, after = false, answer = false)
        assertThat(opened()).isNull()
    }

    @Test
    fun `after a yes there is nothing more to do`() {
        open(before = false, after = false, answer = true)
        assertThat(opened()).isNull()
    }
}
