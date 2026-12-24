package com.youssefsolh.personalwallet.presentation.lockedcopy

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.navigation.from
import kotlinx.serialization.Serializable

/** The password that backups are locked with: setting, trying and changing it. */
@Serializable
data object BackupLockRoute

fun NavGraphBuilder.backupLockScreens(navController: NavHostController) {
    composable<BackupLockRoute> { entry ->
        BackupLockScreen(onNavigateBack = { navController.from(entry) { popBackStack() } })
    }
}
