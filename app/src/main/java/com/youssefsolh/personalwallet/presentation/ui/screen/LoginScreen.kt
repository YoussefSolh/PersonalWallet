package com.youssefsolh.personalwallet.presentation.ui.screen

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.youssefsolh.personalwallet.R
import com.youssefsolh.personalwallet.presentation.ui.common.InlineError
import com.youssefsolh.personalwallet.presentation.ui.common.MoveDataDialog
import com.youssefsolh.personalwallet.presentation.ui.common.ProgressRow
import com.youssefsolh.personalwallet.presentation.ui.common.asString
import com.youssefsolh.personalwallet.presentation.ui.common.formatDateTime
import com.youssefsolh.personalwallet.presentation.ui.lock.AppLock
import com.youssefsolh.personalwallet.presentation.viewmodel.AuthUiState
import com.youssefsolh.personalwallet.presentation.viewmodel.AuthViewModel
import com.youssefsolh.personalwallet.presentation.viewmodel.SignInStep

/** What the sign-in screen can ask for. */
class LoginActions(
    val onSignInWithGoogle: () -> Unit = {},
    val onContinueAsGuest: () -> Unit = {},
    val onMoveAnswered: (move: Boolean) -> Unit = {},
    val onRestore: () -> Unit = {},
    val onDeclineRestore: () -> Unit = {}
)

@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnLoginSuccess by rememberUpdatedState(onLoginSuccess)

    val googleSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        try {
            GoogleSignIn.getSignedInAccountFromIntent(result.data).getResult(ApiException::class.java)
            viewModel.onGoogleSignInSucceeded()
        } catch (e: ApiException) {
            Log.w(TAG, "Google sign-in failed with status ${e.statusCode}", e)
            viewModel.onGoogleSignInFailed(e.statusCode)
        }
    }

    LaunchedEffect(state.step) {
        if (state.step == SignInStep.Done) currentOnLoginSuccess()
    }

    val actions = remember(viewModel, googleSignInLauncher) {
        LoginActions(
            onSignInWithGoogle = {
                try {
                    AppLock.expectReturn()
                    googleSignInLauncher.launch(viewModel.googleSignInIntent())
                } catch (e: Exception) {
                    // No Google Play services on this device, for example
                    Log.w(TAG, "Google sign-in could not be opened", e)
                    viewModel.onGoogleSignInFailed(null)
                }
            },
            onContinueAsGuest = viewModel::signInAsGuest,
            onMoveAnswered = viewModel::onMoveAnswered,
            onRestore = viewModel::restoreOfferedBackup,
            onDeclineRestore = viewModel::declineRestore
        )
    }
    LoginContent(state = state, actions = actions)
}

/** The sign-in screen, drawn from state alone so it can be previewed and screenshot-tested. */
@Composable
fun LoginContent(state: AuthUiState, actions: LoginActions) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AccountBalanceWallet,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.login_message),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            state.error?.let { error ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text(
                        text = error.asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            when (state.step) {
                SignInStep.SignedOut -> SignInButtons(actions)
                SignInStep.LookingForBackups -> ProgressRow(stringResource(R.string.login_looking_for_backups))
                else -> ProgressRow(stringResource(R.string.login_signing_in))
            }
        }
    }

    when (val step = state.step) {
        is SignInStep.AskToMove -> MoveDataDialog(
            walletCount = step.walletCount,
            email = step.email,
            error = step.error,
            onMove = { actions.onMoveAnswered(true) },
            onKeepSeparate = { actions.onMoveAnswered(false) }
        )

        is SignInStep.AskToRestore -> RestoreOfferDialog(
            step = step,
            onRestore = actions.onRestore,
            onDecline = actions.onDeclineRestore
        )

        SignInStep.Restoring -> AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.restore_title)) },
            text = { ProgressRow(stringResource(R.string.restore_progress)) },
            confirmButton = {}
        )

        else -> Unit
    }
}

@Composable
private fun SignInButtons(actions: LoginActions) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = actions.onSignInWithGoogle,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.login_google)) }
        OutlinedButton(
            onClick = actions.onContinueAsGuest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) { Text(stringResource(R.string.login_guest)) }
        Text(
            text = stringResource(R.string.login_guest_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** Offers the newest backup, and says so when restoring would replace wallets on this device. */
@Composable
private fun RestoreOfferDialog(step: SignInStep.AskToRestore, onRestore: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        // Has to be answered: a stray tap outside must not decide it
        onDismissRequest = {},
        title = { Text(stringResource(R.string.restore_offer_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.restore_offer_message, formatDateTime(step.backup.timestamp)))
                if (step.walletsReplaced > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.restore_offer_replaces,
                            step.walletsReplaced,
                            step.walletsReplaced
                        )
                    )
                }
                step.error?.let { InlineError(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = onRestore) {
                Text(stringResource(if (step.error != null) R.string.action_retry else R.string.restore_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline) {
                Text(
                    stringResource(
                        if (step.walletsReplaced > 0) R.string.restore_offer_keep else R.string.restore_offer_decline
                    )
                )
            }
        }
    )
}

private const val TAG = "LoginScreen"
