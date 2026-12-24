package com.youssefsolh.personalwallet

import android.app.Activity
import android.content.ContextWrapper
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ViewRootForTest
import androidx.test.espresso.IdlingRegistry
import org.junit.rules.ExternalResource

/** Only for a test: writes down what is on the screen when a test takes long. */
class Lookout : ExternalResource() {
    private lateinit var thread: Thread

    override fun before() {
        thread = Thread {
            try {
                Thread.sleep(40_000)
                repeat(3) {
                    look()
                    Thread.sleep(4_000)
                }
            } catch (e: InterruptedException) {
                // The test is over
            }
        }.apply { isDaemon = true; start() }
    }

    override fun after() = thread.interrupt()

    private fun look() {
        Log.e("LOOK", "================ ${android.os.SystemClock.uptimeMillis()}")
        IdlingRegistry.getInstance().resources.forEach { Log.e("LOOK", "resource ${it.name} idle=${runCatching { it.isIdleNow }}") }
        if (Build.VERSION.SDK_INT >= 29) WindowInspector.getGlobalWindowViews().forEach { root ->
            Log.e("LOOK", "window $root context=${activityOf(root)} attached=${root.isAttachedToWindow} parent=${root.parent} laidOut=${root.isLaidOut} requested=${root.isLayoutRequested} vis=${root.windowVisibility} shown=${root.isShown}")
            compose(root)
        }
    }

    private fun activityOf(view: View): String {
        var context = view.context
        while (context is ContextWrapper) {
            if (context is Activity) return "$context finishing=${context.isFinishing} destroyed=${context.isDestroyed} changing=${context.isChangingConfigurations}"
            context = context.baseContext
        }
        return "none"
    }

    private fun compose(view: View) {
        if (view is ViewRootForTest) {
            Log.e("LOOK", "  compose $view attached=${view.isAttachedToWindow} requested=${view.isLayoutRequested} pendingLayout=${view.hasPendingMeasureOrLayout} resumed=${view.isLifecycleInResumedState} nodes=${(view as RootForTest).semanticsOwner.unmergedRootSemanticsNode.children.size}")
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) compose(view.getChildAt(i))
    }
}
