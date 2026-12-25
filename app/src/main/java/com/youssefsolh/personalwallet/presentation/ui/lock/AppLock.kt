package com.youssefsolh.personalwallet.presentation.ui.lock

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.StateIcon
import com.youssefsolh.personalwallet.presentation.ui.common.inTheMiddle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Opens a screen outside the app that leads back here, such as a file picker or a page in the browser. The app does not
 * ask to be unlocked right after that. Returns false when the phone has nothing to open it with.
 */
fun leaving(open: () -> Unit): Boolean = try {
    open()
    AppLock.expectReturn()
    true
} catch (e: ActivityNotFoundException) {
    Log.w("AppLock", "No app for this", e)
    false
}

/**
 * App lock: fingerprint, face, or the device PIN/pattern/password.
 *
 * Leaving the app locks it again. Only when the app itself opened something else, such as
 * Google's question for permission, the share sheet or a file picker, there is time to come back:
 * [RELOCK_AFTER_MS], asked for with [expectReturn]. That is over once the app is in front again.
 */
object AppLock {
    private const val AUTHENTICATORS = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
    private val CLOSED_BY_USER = setOf(
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
        BiometricPrompt.ERROR_CANCELED
    )
    const val RELOCK_AFTER_MS = 30_000L

    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()
    private var leftAt = 0L
    private var returnExpected = false

    /** The time since the phone was started, so tests can set it. */
    internal var clock: () -> Long = SystemClock::elapsedRealtime

    fun isAvailable(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    fun markUnlocked() {
        _unlocked.value = true
    }

    fun onAppHidden() {
        leftAt = clock()
    }

    fun onAppShown() {
        if (leftAt != 0L && (!returnExpected || clock() - leftAt > RELOCK_AFTER_MS)) {
            _unlocked.value = false
        }
        leftAt = 0L
        returnExpected = false
    }

    /**
     * The app is in front, so whatever it had opened is closed again. A share sheet covers the app
     * without hiding it: closing one shows only here, not in [onAppShown].
     */
    fun onAppInFront() {
        returnExpected = false
    }

    /** The app opens a screen that leads back here. For one of another app there is [leaving]. */
    fun expectReturn() {
        returnExpected = true
    }

    /**
     * Shows the system's unlock prompt. [onError] gets the system's own explanation, already
     * in the device's language, and is not called when the user just closed the prompt.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = {}
    ) {
        // On older Android versions the PIN is asked for on a screen of its own
        expectReturn()
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    returnExpected = false
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    returnExpected = false
                    if (errorCode !in CLOSED_BY_USER) onError(errString.toString())
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}

@Composable
fun LockScreen(activity: FragmentActivity, modifier: Modifier = Modifier) {
    val promptTitle = stringResource(R.string.lock_prompt_title, stringResource(R.string.app_name))
    var available by remember { mutableStateOf(AppLock.isAvailable(activity)) }
    var error by remember { mutableStateOf<String?>(null) }
    val unlock = {
        error = null
        AppLock.authenticate(activity, promptTitle, onSuccess = AppLock::markUnlocked, onError = { error = it })
    }

    // Checked again on return, because the screen lock may just have been set up in the settings
    LifecycleResumeEffect(Unit) {
        available = AppLock.isAvailable(activity)
        onPauseOrDispose { }
    }
    LaunchedEffect(available) {
        if (available) unlock()
    }

    LockContent(
        available = available,
        error = error,
        onUnlock = unlock,
        onOpenSecuritySettings = {
            if (!leaving { activity.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }) {
                leaving { activity.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        },
        modifier = modifier
    )
}

/**
 * What stands in for the app while it is locked. When the device no longer has a screen
 * lock ([available] is false) there is nothing to unlock with, so it says how to fix that.
 */
@Composable
fun LockContent(
    available: Boolean,
    error: String?,
    onUnlock: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .inTheMiddle()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        StateIcon(Icons.Default.Lock)
        Text(
            text = stringResource(R.string.lock_title, stringResource(R.string.app_name)),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        if (!available) {
            Text(
                text = stringResource(R.string.lock_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onOpenSecuritySettings) { Text(stringResource(R.string.lock_open_settings)) }
        } else {
            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            Button(onClick = onUnlock) { Text(stringResource(R.string.lock_unlock)) }
        }
    }
}
