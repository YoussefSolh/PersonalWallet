package com.youssefsolh.personalwallet.screenshot

import android.content.ComponentName
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.InternalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziActivity
import com.youssefsolh.personalwallet.presentation.guide.*
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import java.time.Duration

@OptIn(InternalRoborazziApi::class)
class TempTest : ScreenPictures() {
    private fun View.roots(): List<RootForTest> =
        listOfNotNull(this as? RootForTest) + ((this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).roots() } }.orEmpty())

    @Test
    fun dump() {
        val app: android.app.Application = ApplicationProvider.getApplicationContext()
        shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, RoborazziActivity::class.java))
        val out = StringBuilder()
        ActivityScenario.launch<RoborazziActivity>(RoborazziActivity.createIntent(app)).use { scenario ->
            scenario.onActivity {
                it.setContent {
                    com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme(dynamicColor = false) {
                        Box(Modifier.fillMaxSize()) {
                            GuideOverlay(GuideBubble("Hello", "Step", GuideAction.FILL), Rect(100f, 100f, 300f, 200f), GuideBubbleActions())
                        }
                    }
                }
            }
            repeat(4) { round ->
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
                scenario.onActivity { activity ->
                    out.append("\nROUND $round")
                    activity.window.decorView.roots().forEach { root ->
                        root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false).forEach {
                            out.append("\n  ${it.id} placed=${it.layoutInfo.isPlaced} size=${it.size} at=${it.positionInRoot} in=${it.boundsInRoot} ${it.config.map { e -> e.key.name + "=" + e.value }.joinToString().take(90)}")
                        }
                    }
                }
            }
        }
        java.io.File("build/outputs/roborazzi").mkdirs()
        error("DUMP" + out)
    }
}
