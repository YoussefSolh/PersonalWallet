package com.youssefsolh.personalwallet.ui

import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import com.google.common.truth.Truth.assertThat
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/**
 * The start screen leaves when the app draws for the first time. These tests ask the condition the
 * way the library does: before each frame, and the frame is not drawn while the answer is "stay".
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartScreenTest {

    private enum class Stage { OPENING, READING, READY }

    private var stage by mutableStateOf(Stage.OPENING)
    private var now = 0L
    private val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    private val condition = StartScreenCondition { now }

    /** What there was to see when the start screen left. */
    private var firstDrawn: Stage? = null

    @Before
    fun stepFrames() {
        // Otherwise a frame that is not drawn asks for the next one at once, for ever
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(FRAME)
    }

    /**
     * A clock and a recomposer of its own. Those that Compose keeps for the whole process still hang on
     * the main thread of whichever test was the first to use them.
     */
    private val clock = BroadcastFrameClock()
    private var frame = 0L
    private val scope = CoroutineScope(Job() + clock + Handler(Looper.getMainLooper()).asCoroutineDispatcher())
    private val recomposer = Recomposer(scope.coroutineContext).also { scope.launch { it.runRecomposeAndApplyChanges() } }

    @After
    fun close() {
        controller.close()
        recomposer.cancel()
        scope.cancel()
    }

    /** Like the app: a spinner while the data is opened, then a screen with a spinner of its own. */
    private fun start() {
        val activity = controller.create().get()
        val content = activity.findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener {
            if (condition.shouldKeepOnScreen()) return@addOnPreDrawListener false
            if (firstDrawn == null) firstDrawn = stage
            true
        }
        activity.setContent(recomposer) {
            PersonalWalletTheme {
                if (stage == Stage.OPENING) {
                    LoadingState()
                } else {
                    Scaffold { padding ->
                        if (stage == Stage.READING) {
                            LoadingState(Modifier.padding(padding))
                        } else {
                            Text("Home", modifier = Modifier.padding(padding))
                        }
                    }
                }
            }
        }
        controller.start().resume().visible()
        frames()
    }

    private fun frames() = repeat(5) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idle()
        frame += FRAME.toNanos()
        clock.sendFrame(frame)
        shadowOf(Looper.getMainLooper()).idleFor(FRAME)
    }

    private fun goOn(next: Stage) {
        stage = next
        frames()
    }

    @Test
    fun `it stays until the first screen has something to show`() {
        start()
        assertThat(firstDrawn).isNull()

        goOn(Stage.READING)
        assertThat(firstDrawn).isNull()

        goOn(Stage.READY)
        assertThat(firstDrawn).isEqualTo(Stage.READY)
    }

    @Test
    fun `it does not stay longer than needed`() {
        stage = Stage.READY
        start()
        assertThat(firstDrawn).isEqualTo(Stage.READY)
    }

    @Test
    fun `it gives way to a spinner when a start takes very long`() {
        start()
        now = StartScreenCondition.LONGEST_MS
        frames()
        assertThat(firstDrawn).isEqualTo(Stage.OPENING)
    }

    @Test
    fun `it stays while the look is not known yet`() {
        val activity = controller.create().get()
        activity.setContent(recomposer) { PersonalWalletTheme(look = null) { Text("Home") } }
        controller.start().resume().visible()
        frames()
        assertThat(condition.shouldKeepOnScreen()).isTrue()
    }

    private companion object {
        val FRAME: Duration = Duration.ofMillis(16)
    }
}
