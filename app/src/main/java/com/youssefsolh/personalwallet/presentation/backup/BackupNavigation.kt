package com.youssefsolh.personalwallet.presentation.backup

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockRoute
import com.youssefsolh.personalwallet.presentation.lockedcopy.BackupLockRow
import com.youssefsolh.personalwallet.presentation.lockedcopy.backupLockScreens
import com.youssefsolh.personalwallet.presentation.navigation.BackupRoute
import com.youssefsolh.personalwallet.presentation.navigation.from
import com.youssefsolh.personalwallet.presentation.start.RestoreScreen
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupScreen
import kotlinx.serialization.Serializable

/** Restoring a backup into an app that has data. On a new phone it is RestoreRoute, before Home. */
@Serializable
data object RestoreBackupRoute

fun NavGraphBuilder.backupScreens(navController: NavHostController) {
    composable<BackupRoute> { entry ->
        BackupScreen(
            onNavigateBack = { navController.from(entry) { popBackStack() } },
            onRestore = { navController.from(entry) { navigate(RestoreBackupRoute) } },
            lockRow = { BackupLockRow(onOpen = { navController.from(entry) { navigate(BackupLockRoute) } }) }
        )
    }

    composable<RestoreBackupRoute> { entry ->
        val goBack: () -> Unit = { navController.from(entry) { popBackStack() } }
        // The backup screen says that something was restored, and offers to undo it
        RestoreScreen(hasData = true, onNavigateBack = goBack, onRestored = goBack)
    }

    backupLockScreens(navController)
}
