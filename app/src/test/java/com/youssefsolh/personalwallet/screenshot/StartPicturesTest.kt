package com.youssefsolh.personalwallet.screenshot

import androidx.compose.runtime.Composable
import com.youssefsolh.personalwallet.domain.util.CatalogCurrency
import com.youssefsolh.personalwallet.presentation.start.FirstStartContent
import com.youssefsolh.personalwallet.presentation.start.RestoreContent
import com.youssefsolh.personalwallet.presentation.ui.screen.BackupActions
import org.junit.Test

/** What an app without data shows. */
class StartPicturesTest : ScreenPictures() {

    @Test
    fun firstStart() = capture("first_start") { FirstStart() }

    @Test
    fun firstStartArabic() = captureArabic("first_start") { FirstStart() }

    @Test
    fun firstStartLargeText() = captureLargeText("first_start") { FirstStart() }

    @Composable
    private fun FirstStart() = FirstStartContent(
        currency = CatalogCurrency("EUR", "Euro", "€", 2),
        isStarting = false,
        error = null,
        onChangeCurrency = {},
        onStart = {},
        onHaveBackup = {}
    )

    /** Before a Google Drive is connected. */
    @Test
    fun restore() = capture("restore") {
        RestoreContent(state = SampleData.backupNotConnected, actions = BackupActions(), onNavigateBack = {})
    }

    @Test
    fun restoreConnected() = capture("restore_connected") { RestoreConnected() }

    @Test
    fun restoreConnectedArabic() = captureArabic("restore_connected") { RestoreConnected() }

    @Test
    fun restoreConnectedLargeText() = captureLargeText("restore_connected") { RestoreConnected() }

    @Composable
    private fun RestoreConnected() =
        RestoreContent(state = SampleData.backup.copy(undoableRestore = null), actions = BackupActions(), onNavigateBack = {})
}
