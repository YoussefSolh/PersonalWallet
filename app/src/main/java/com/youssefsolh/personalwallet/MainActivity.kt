package com.youssefsolh.personalwallet

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.youssefsolh.personalwallet.data.local.DatabaseRecovery
import com.youssefsolh.personalwallet.data.local.HiddenAmountsStore
import com.youssefsolh.personalwallet.data.local.LookSettings
import com.youssefsolh.personalwallet.data.local.RecoveryNotice
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.data.reminders.ReminderPlanner
import com.youssefsolh.personalwallet.presentation.amounts.SpokenAmounts
import com.youssefsolh.personalwallet.presentation.help.CrashReportActivity
import com.youssefsolh.personalwallet.presentation.navigation.WalletApp
import com.youssefsolh.personalwallet.presentation.ui.common.AppLanguage
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.common.areAmountsHidden
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.ui.lock.LockScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.RecoveryNoticeDialog
import com.youssefsolh.personalwallet.presentation.ui.screen.StartupFailedContent
import com.youssefsolh.personalwallet.presentation.viewmodel.StartupState
import com.youssefsolh.personalwallet.presentation.viewmodel.StartupViewModel
import com.youssefsolh.personalwallet.ui.StartScreenCondition
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var userPreferences: UserPreferences

    @Inject
    lateinit var lookSettings: LookSettings

    @Inject
    lateinit var hiddenAmounts: HiddenAmountsStore

    @Inject
    lateinit var balanceWidgetUpdater: BalanceWidgetUpdater

    @Inject
    lateinit var pictureInbox: PictureInbox

    @Inject
    lateinit var reminderPlanner: ReminderPlanner

    private val startupViewModel: StartupViewModel by viewModels()

    /** Null until the settings have been read. */
    private var lockEnabled by mutableStateOf<Boolean?>(null)

    /** Whether [areAmountsHidden] is what the user has chosen. Before that no amount may be on the screen. */
    private var knowsHiddenAmounts by mutableStateOf(false)

    private var nextCoveredNotice = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        val startScreen = installSplashScreen()
        // The app has no deep links, so every start is one from the launcher icon. Whatever else came
        // with the request is dropped here, before the navigation or a view model can look at it
        intent = Intent.makeMainActivity(componentName)
        super.onCreate(savedInstanceState)
        // When the app crashed right after the last two starts, its report comes before everything else
        if (CrashReportActivity.comesFirst(this)) return
        // Asked for here and not first by the screen: the database opens while the screen is being built
        val startup = startupViewModel.state
        if (savedInstanceState == null) clearPictureInbox()
        startScreen.setKeepOnScreenCondition(StartScreenCondition())
        blockScreenshots(true)
        lifecycleScope.launch {
            userPreferences.appLockEnabled.collect { isOn ->
                // The window first, then what is in it: a dialog takes over how the window is when it opens
                blockScreenshots(isOn)
                lockEnabled = isOn
            }
        }
        lifecycleScope.launch {
            hiddenAmounts.areHidden.collect { areHidden ->
                areAmountsHidden = areHidden
                knowsHiddenAmounts = true
            }
        }
        // Taps that went through a window of another app do not count. From Android 14 on this also
        // keeps the content from services that are not declared as accessibility tools
        window.decorView.filterTouchesWhenObscured = true
        AppLanguage.completeChoice(this)
        enableEdgeToEdge()
        setContent {
            val look by lookSettings.look.collectAsState()

            val startupState by startup.collectAsState()
            val unlocked by AppLock.unlocked.collectAsState()

            // Remembers which screen was open, and what was typed there, while the lock screen is shown
            val appStateHolder = rememberSaveableStateHolder()
            var recoveryNotice by remember { mutableStateOf<RecoveryNotice?>(null) }

            PersonalWalletTheme(look) {
                SpokenAmounts()
                // The app draws edge to edge. Screens with a top bar handle the system bars
                // themselves; the plain ones below keep clear of them with safeDrawingPadding.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when {
                        lockEnabled == null || !knowsHiddenAmounts -> LoadingState(Modifier.safeDrawingPadding())

                        lockEnabled == true && !unlocked -> LockScreen(
                            activity = this@MainActivity,
                            modifier = Modifier.safeDrawingPadding()
                        )

                        else -> when (val state = startupState) {
                            StartupState.Loading -> LoadingState(Modifier.safeDrawingPadding())

                            StartupState.Failed -> StartupFailedContent(
                                onRetry = startupViewModel::open,
                                onStartEmpty = startupViewModel::startEmpty,
                                modifier = Modifier.safeDrawingPadding()
                            )

                            is StartupState.Ready -> {
                                // Read after the database has been opened, so a recovery from this launch is included
                                LaunchedEffect(Unit) {
                                    recoveryNotice = withContext(Dispatchers.IO) { DatabaseRecovery.pendingNotice(this@MainActivity) }
                                }
                                appStateHolder.SaveableStateProvider("app") {
                                    WalletApp(needsSetUp = state.needsSetUp, isFirstShow = startupViewModel::takeFirstShow)
                                }
                            }
                        }
                    }
                }

                val notice = recoveryNotice
                if (notice != null && (lockEnabled != true || unlocked)) {
                    RecoveryNoticeDialog(notice, onDismiss = {
                        DatabaseRecovery.acknowledgeNotice(this@MainActivity)
                        recoveryNotice = null
                    })
                }
            }
        }
    }

    /** Started afresh, so nothing is awaited from the camera any more. What it left is not encrypted. */
    private fun clearPictureInbox() {
        val start = System.currentTimeMillis()
        lifecycleScope.launch(Dispatchers.IO) { pictureInbox.clear(writtenBefore = start) }
    }

    /**
     * Keeps wallet contents out of screenshots and the recent-apps preview while app lock is on,
     * and from the start until it is known to be off.
     */
    private fun blockScreenshots(block: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (block) window.addFlags(flag) else window.clearFlags(flag)
    }

    /** Whoever uses a screen filter would think that the app hangs, because their taps do not count. */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val isCovered = event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0
        val now = SystemClock.elapsedRealtime()
        // Not at every tap: on older Android versions the notice itself lies over the app for a moment
        if (isCovered && event.actionMasked == MotionEvent.ACTION_DOWN && now >= nextCoveredNotice) {
            nextCoveredNotice = now + COVERED_NOTICE_PAUSE_MS
            Toast.makeText(this, R.string.screen_covered, Toast.LENGTH_LONG).show()
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onStart() {
        super.onStart()
        AppLock.onAppShown()
        startupViewModel.onAppShown()
        reminderPlanner.onAppShown()
    }

    override fun onResume() {
        super.onResume()
        AppLock.onAppInFront()
        reminderPlanner.onAppInFront()
    }

    override fun onStop() {
        super.onStop()
        // Not when the activity is only being rebuilt, for a rotation or another language
        if (!isChangingConfigurations) AppLock.onAppHidden()
        balanceWidgetUpdater.updateSoon()
    }

    private companion object {
        const val COVERED_NOTICE_PAUSE_MS = 10_000L
    }
}
