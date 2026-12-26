package com.youssefsolh.personalwallet.presentation.help

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.youssefsolh.personalwallet.MainActivity
import com.youssefsolh.personalwallet.data.crash.CrashNotes
import com.youssefsolh.personalwallet.data.crash.LastExits
import com.youssefsolh.personalwallet.data.crash.StartWatch
import com.youssefsolh.personalwallet.presentation.ui.window.CoveredNotice
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The report about a crash, for when the app does not get as far as its own screens. It opens
 * neither the database nor the settings, and takes nothing from Hilt, because any of these may be
 * what fails.
 */
class CrashReportActivity : AppCompatActivity() {

    private val coveredNotice = CoveredNotice(this)

    private val viewModel: CrashReportViewModel by viewModels {
        viewModelFactory {
            initializer {
                val notes = CrashNotes.of(applicationContext)
                CrashReportViewModel(notes, LastExits(applicationContext, notes))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        coveredNotice.onCreate()
        enableEdgeToEdge()
        val comesFirst = intent.getBooleanExtra(COMES_FIRST, false)
        setContent {
            PersonalWalletTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    CrashReportScreen(
                        viewModel = viewModel,
                        onClose = { if (comesFirst) openApp() else finish() },
                        comesFirst = comesFirst
                    )
                }
            }
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        coveredNotice.onTouch(event)
        return super.dispatchTouchEvent(event)
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        private const val COMES_FIRST = "comes_first"

        /**
         * Call this when the app is opened, before anything that could make it crash. When it
         * did not last after the two openings before, this shows the report instead, closes
         * [app] and returns true: there is nothing left to do then.
         */
        fun comesFirst(app: ComponentActivity): Boolean {
            val watch = StartWatch(app)
            if (watch.isStuck && hasReport(app)) {
                // Counts from the beginning again. So the way to the app is open, even if this screen fails too
                watch.onSettled()
                app.startActivity(Intent(app, CrashReportActivity::class.java).putExtra(COMES_FIRST, true))
                app.finish()
                return true
            }
            watch.onOpened()
            app.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onStop(owner: LifecycleOwner) = watch.onSettled()
            })
            app.lifecycleScope.launch {
                delay(StartWatch.SETTLED_AFTER_MS)
                watch.onSettled()
            }
            return false
        }

        private fun hasReport(context: Context): Boolean {
            val notes = CrashNotes.of(context)
            // The app has not lived long enough to ask why it ended
            runCatching { LastExits(context, notes).look() }
                .onFailure { Log.w("CrashReportActivity", "Asking why the app ended failed", it) }
            return !notes.isEmpty
        }
    }
}
