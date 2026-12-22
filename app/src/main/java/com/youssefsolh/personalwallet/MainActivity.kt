package com.youssefsolh.personalwallet

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import android.view.WindowManager
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.ui.lock.LockScreen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.youssefsolh.personalwallet.data.local.DatabaseRecovery
import com.youssefsolh.personalwallet.data.local.ThemeMode
import com.youssefsolh.personalwallet.data.local.UserPreferences
import com.youssefsolh.personalwallet.presentation.viewmodel.StartupState
import com.youssefsolh.personalwallet.presentation.viewmodel.StartupViewModel
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.youssefsolh.personalwallet.presentation.navigation.WalletNavigation
import com.youssefsolh.personalwallet.ui.theme.PersonalWalletTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    @Inject
    lateinit var userPreferences: UserPreferences

    private val startupViewModel: StartupViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeMode by userPreferences.themeMode.collectAsState(initial = ThemeMode.SYSTEM)

            val startupState by startupViewModel.state.collectAsState()
            val lockEnabled by userPreferences.appLockEnabled.collectAsState(initial = null)
            val unlocked by AppLock.unlocked.collectAsState()

            // Keep wallet contents out of screenshots and the recent-apps preview while locking is on
            LaunchedEffect(lockEnabled) {
                if (lockEnabled == true) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
            var recoveryNotice by remember { mutableStateOf<String?>(null) }

            PersonalWalletTheme(themeMode = themeMode) {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    if (lockEnabled == null) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(innerPadding),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }
                    } else if (lockEnabled == true && !unlocked) {
                        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                            LockScreen(this@MainActivity)
                        }
                    } else when (val state = startupState) {
                        is StartupState.Loading -> Box(
                            modifier = Modifier.fillMaxSize().padding(innerPadding),
                            contentAlignment = Alignment.Center
                        ) { CircularProgressIndicator() }

                        is StartupState.Failed -> Column(
                            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Personal Wallet couldn't open its data", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(state.message, style = MaterialTheme.typography.bodyMedium)
                        }

                        is StartupState.Ready -> {
                            // Read after the database has been opened, so a recovery from this launch is included
                            LaunchedEffect(Unit) { recoveryNotice = DatabaseRecovery.pendingNotice(this@MainActivity) }
                            WalletNavigation(
                                modifier = Modifier.padding(innerPadding),
                                startDestination = state.startDestination
                            )
                        }
                    }
                }

                if (recoveryNotice != null && (lockEnabled != true || unlocked)) {
                    AlertDialog(
                        onDismissRequest = {},
                        title = { Text("Wallet data couldn't be unlocked") },
                        text = {
                            Text(
                                "Your saved wallet data could not be decrypted on this device, " +
                                    "so the app started with an empty wallet. The old data was kept, " +
                                    "not deleted. If you have a Google Drive backup, restore it from Settings."
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                DatabaseRecovery.acknowledgeNotice(this@MainActivity)
                                recoveryNotice = null
                            }) { Text("OK") }
                        }
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onAppShown()
    }

    override fun onStop() {
        super.onStop()
        AppLock.onAppHidden()
    }
}