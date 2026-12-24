package com.youssefsolh.personalwallet

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.youssefsolh.personalwallet.data.local.DatabaseRecovery
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.data.photos.PictureInbox
import com.youssefsolh.personalwallet.presentation.navigation.WalletApp
import com.youssefsolh.personalwallet.presentation.ui.common.LoadingState
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.ui.lock.LockScreen
import com.youssefsolh.personalwallet.presentation.viewmodel.StartupState
import com.youssefsolh.personalwallet.presentation.viewmodel.StartupViewModel
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import com.youssefsolh.personalwallet.widget.BalanceWidgetUpdater
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var userPreferences: UserPreferences

    @Inject
    lateinit var balanceWidgetUpdater: BalanceWidgetUpdater

    @Inject
    lateinit var pictureInbox: PictureInbox

    private val startupViewModel: StartupViewModel by viewModels()

    /** Null until the settings have been read. */
    private var lockEnabled by mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The app has no deep links, so every start is one from the launcher icon. Whatever else came
        // with the request is dropped here, before the navigation or a view model can look at it
        intent = Intent.makeMainActivity(componentName)
        super.onCreate(savedInstanceState)
        // Started afresh, so nothing is awaited from the camera any more. What it left is not encrypted
        if (savedInstanceState == null) pictureInbox.clear()
        blockScreenshots(true)
        lifecycleScope.launch {
            userPreferences.appLockEnabled.collect { isOn ->
                // The window first, then what is in it: a dialog takes over how the window is when it opens
                blockScreenshots(isOn)
                lockEnabled = isOn
            }
        }
        // Taps that went through a window of another app do not count. From Android 14 on this also
        // keeps the content from services that are not declared as accessibility tools
        window.decorView.filterTouchesWhenObscured = true
        enableEdgeToEdge()
        setContent {
            val themeMode by userPreferences.themeMode.collectAsState(initial = ThemeMode.SYSTEM)

            val startupState by startupViewModel.state.collectAsState()
            val unlocked by AppLock.unlocked.collectAsState()

            // Remembers which screen was open, and what was typed there, while the lock screen is shown
            val appStateHolder = rememberSaveableStateHolder()
            var showRecoveryNotice by remember { mutableStateOf(false) }

            PersonalWalletTheme(themeMode = themeMode) {
                // The app draws edge to edge. Screens with a top bar handle the system bars
                // themselves; the plain ones below keep clear of them with safeDrawingPadding.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    when {
                        lockEnabled == null -> LoadingState(Modifier.safeDrawingPadding())

                        lockEnabled == true && !unlocked -> LockScreen(
                            activity = this@MainActivity,
                            modifier = Modifier.safeDrawingPadding()
                        )

                        else -> when (val state = startupState) {
                            StartupState.Loading -> LoadingState(Modifier.safeDrawingPadding())

                            StartupState.Failed -> StartupFailed(Modifier.safeDrawingPadding())

                            is StartupState.Ready -> {
                                // Read after the database has been opened, so a recovery from this launch is included
                                LaunchedEffect(Unit) {
                                    showRecoveryNotice = DatabaseRecovery.pendingNotice(this@MainActivity) != null
                                }
                                appStateHolder.SaveableStateProvider("app") {
                                    WalletApp(startSignedIn = state.signedIn, isFirstShow = startupViewModel::takeFirstShow)
                                }
                            }
                        }
                    }
                }

                if (showRecoveryNotice && (lockEnabled != true || unlocked)) {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text(stringResource(R.string.recovery_title)) },
                        text = { Text(stringResource(R.string.recovery_message)) },
                        confirmButton = {
                            TextButton(onClick = {
                                DatabaseRecovery.acknowledgeNotice(this@MainActivity)
                                showRecoveryNotice = false
                            }) { Text(stringResource(R.string.action_ok)) }
                        }
                    )
                }
            }
        }
    }

    /**
     * Keeps wallet contents out of screenshots and the recent-apps preview while app lock is on,
     * and from the start until it is known to be off.
     */
    private fun blockScreenshots(block: Boolean) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        if (block) window.addFlags(flag) else window.clearFlags(flag)
    }

    override fun onStart() {
        super.onStart()
        AppLock.onAppShown()
        startupViewModel.onAppShown()
    }

    override fun onResume() {
        super.onResume()
        AppLock.onAppInFront()
    }

    override fun onStop() {
        super.onStop()
        // Not when the activity is only being rebuilt, for a rotation or another language
        if (!isChangingConfigurations) AppLock.onAppHidden()
        balanceWidgetUpdater.updateSoon()
    }
}

/** Shown when the database could not be opened. The technical reason goes to the log, not the screen. */
@Composable
private fun StartupFailed(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.startup_failed_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = stringResource(R.string.startup_failed_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
